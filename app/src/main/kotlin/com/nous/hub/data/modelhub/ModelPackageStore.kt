package com.nous.hub.data.modelhub

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One file that must be downloaded from a pinned repository revision. */
@Serializable
data class DownloadFileSpec(
  val path: String,
  val url: String,
  val bytes: Long,
  val sha256: String? = null,
)

/** Complete, pinned download plan handed to the WorkManager worker. */
@Serializable
data class DownloadSpec(
  val repoId: String,
  val engine: String,
  val format: String,
  val revision: String? = null,
  val files: List<DownloadFileSpec>,
) {
  val totalBytes: Long get() = files.sumOf { it.bytes.coerceAtLeast(0L) }
}

/** A verified file inside an installed package. */
@Serializable
data class InstalledPackageFile(
  val path: String,
  val bytes: Long,
  val sha256: String,
)

/** Installation marker written only after every file of [DownloadSpec] verified. */
@Serializable
data class InstalledPackageManifest(
  val repoId: String,
  val engine: String,
  val format: String,
  val revision: String? = null,
  val installedAtMs: Long,
  val totalBytes: Long,
  val files: List<InstalledPackageFile>,
)

enum class PackageVerification { INSTALLED, MISSING, INCOMPLETE }

/**
 * App-private store for Hugging Face model packages.
 *
 * Layout: `filesDir/models/<owner>/<name>/<relative repo path>`. Relative paths are preserved
 * because ONNX external tensor data is resolved next to its graph.
 *
 * A directory is exposed by [installedDirectory] only when the completion marker
 * `.nous-package.json` exists **and** every file it lists is present with the recorded size.
 * Partial downloads live under `.staging/` and are never visible as an installed model.
 */
class ModelPackageStore(rootDirectory: File) {
  val root: File = rootDirectory

  private val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
  }

  /** Verified directories for this process, invalidated on remove/commit. */
  private val verified = java.util.concurrent.ConcurrentHashMap<String, File>()

  fun packageDirectory(repoId: String): File =
    safeChild(root, segments(repoId).joinToString("/"))
      ?: throw IllegalArgumentException("Unsafe repository id: $repoId")

  fun stagingDirectory(repoId: String): File =
    safeChild(root, ".staging/" + segments(repoId).joinToString("/"))
      ?: throw IllegalArgumentException("Unsafe repository id: $repoId")

  /** Returns the model root only when a complete, size-verified package is installed. */
  fun installedDirectory(repoId: String): File? {
    verified[repoId]?.let { cached -> if (verifyDirectory(cached, readManifest(repoId)) == PackageVerification.INSTALLED) return cached }
    verified.remove(repoId)
    val directory = packageDirectory(repoId)
    val manifest = readManifest(repoId) ?: return null
    if (verifyDirectory(directory, manifest) != PackageVerification.INSTALLED) return null
    verified[repoId] = directory
    return directory
  }

  fun readManifest(repoId: String): InstalledPackageManifest? {
    val marker = File(packageDirectory(repoId), INSTALL_MARKER)
    if (!marker.isFile) return null
    return runCatching { json.decodeFromString<InstalledPackageManifest>(marker.readText(Charsets.UTF_8)) }.getOrNull()
  }

  fun verify(repoId: String): PackageVerification {
    val manifest = readManifest(repoId) ?: return PackageVerification.MISSING
    return verifyDirectory(packageDirectory(repoId), manifest)
  }

  /** Total bytes already staged for a repo (resume accounting), including partial `.part` files. */
  fun stagedBytes(repoId: String, spec: DownloadSpec): Long {
    val staging = stagingDirectory(repoId)
    return spec.files.sumOf { file ->
      val staged = safeChild(staging, file.path) ?: return@sumOf 0L
      val part = File(staged.absolutePath + PART_SUFFIX)
      when {
        staged.isFile -> staged.length()
        part.isFile -> part.length()
        else -> 0L
      }
    }
  }

  /** Free space on the volume that holds the staging area. */
  fun usableSpaceBytes(): Long = runCatching { root.usableSpace }.getOrDefault(0L)

  /**
   * Commits one fully downloaded staging tree.
   *
   * Every file is checked for exact size and (when the Hub published it) SHA-256 before the
   * marker is written. The previous installation, if any, is replaced only after that check.
   */
  fun commit(repoId: String, spec: DownloadSpec): InstalledPackageManifest {
    val staging = stagingDirectory(repoId)
    val installed = mutableListOf<InstalledPackageFile>()
    for (file in spec.files) {
      val staged = safeChild(staging, file.path)
        ?: throw IOException("Refusing an unsafe model path: ${file.path}")
      if (!staged.isFile) throw IOException("Missing downloaded file ${file.path}.")
      val actualBytes = staged.length()
      if (file.bytes >= 0L && actualBytes != file.bytes) {
        staged.delete()
        throw IOException("Size mismatch for ${file.path}: expected ${file.bytes}, got $actualBytes.")
      }
      val digest = sha256(staged)
      if (file.sha256 != null && !digest.equals(file.sha256, ignoreCase = true)) {
        // Drop the bad file so a retry downloads it again instead of failing forever.
        staged.delete()
        throw IOException("SHA-256 mismatch for ${file.path}; the file was discarded.")
      }
      installed += InstalledPackageFile(file.path, staged.length(), digest)
    }

    val manifest = InstalledPackageManifest(
      repoId = repoId,
      engine = spec.engine,
      format = spec.format,
      revision = spec.revision,
      installedAtMs = System.currentTimeMillis(),
      totalBytes = installed.sumOf(InstalledPackageFile::bytes),
      files = installed,
    )
    File(staging, INSTALL_MARKER).writeText(json.encodeToString(InstalledPackageManifest.serializer(), manifest), Charsets.UTF_8)

    val target = packageDirectory(repoId)
    target.parentFile?.mkdirs()
    val previous = File(target.parentFile, target.name + PREVIOUS_SUFFIX)
    previous.deleteRecursively()
    if (target.exists() && !target.renameTo(previous)) {
      throw IOException("The previous package at ${target.absolutePath} could not be moved aside.")
    }
    if (!staging.renameTo(target)) {
      // Restore the old installation instead of leaving the user with nothing.
      if (previous.exists()) previous.renameTo(target)
      throw IOException("The verified package could not be moved into ${target.absolutePath}.")
    }
    previous.deleteRecursively()
    staging.parentFile?.delete() // prune `.staging/<owner>` when empty
    verified[repoId] = target
    return manifest
  }

  /** Deletes an installed package, or a partial staging tree. */
  fun remove(repoId: String) {
    verified.remove(repoId)
    packageDirectory(repoId).deleteRecursively()
    stagingDirectory(repoId).deleteRecursively()
  }

  /** Removes only an aborted staging tree, keeping any previous installation intact. */
  fun discardStaging(repoId: String) {
    stagingDirectory(repoId).deleteRecursively()
  }

  private fun verifyDirectory(directory: File, manifest: InstalledPackageManifest?): PackageVerification {
    if (manifest == null) return PackageVerification.MISSING
    if (manifest.files.isEmpty()) return PackageVerification.INCOMPLETE
    for (file in manifest.files) {
      val child = safeChild(directory, file.path) ?: return PackageVerification.INCOMPLETE
      if (!child.isFile || child.length() != file.bytes) return PackageVerification.INCOMPLETE
    }
    return PackageVerification.INSTALLED
  }

  companion object {
    const val INSTALL_MARKER = ".nous-package.json"
    const val PART_SUFFIX = ".part"
    private const val PREVIOUS_SUFFIX = ".previous"

    private val SEGMENT_PATTERN = Regex("[A-Za-z0-9._-]{1,128}")

    /** Splits a repository id into safe path segments; throws on traversal attempts. */
    fun segments(repoId: String): List<String> {
      val parts = repoId.trim().split('/').filter(String::isNotBlank)
      require(parts.isNotEmpty()) { "A repository id is required." }
      require(parts.size <= 3) { "Unexpected repository id shape: $repoId" }
      for (part in parts) {
        require(SEGMENT_PATTERN.matches(part) && part != "." && part != "..") {
          "Unsafe repository id segment: $part"
        }
      }
      return parts
    }

    /**
     * Resolves a repository-relative path below [base] without allowing escape.
     * Returns null for absolute paths, `..`, backslashes or empty segments.
     */
    fun safeChild(base: File, relativePath: String): File? {
      if (relativePath.isBlank() || relativePath.startsWith("/") || relativePath.startsWith("\\")) return null
      if (relativePath.contains('\\') || relativePath.contains("..")) return null
      val segments = relativePath.split('/')
      if (segments.any { it.isBlank() || it == "." || it == ".." }) return null
      if (segments.any { !SEGMENT_PATTERN.matches(it) }) return null
      var current = base
      for (segment in segments) current = File(current, segment)
      val canonicalBase = runCatching { base.canonicalFile }.getOrNull() ?: base
      val canonicalChild = runCatching { current.canonicalFile }.getOrNull() ?: current
      return canonicalChild.takeIf { it.absolutePath.startsWith(canonicalBase.absolutePath + File.separator) }
    }

    fun sha256(file: File): String {
      val digest = MessageDigest.getInstance("SHA-256")
      file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
          val read = input.read(buffer)
          if (read < 0) break
          digest.update(buffer, 0, read)
        }
      }
      return digest.digest().joinToString("") { "%02x".format(it) }
    }
  }
}
