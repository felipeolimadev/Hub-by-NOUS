package com.nous.hub.data.modelhub

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ModelPackageStoreTest {
  @Test
  fun commitExposesDirectoryOnlyAfterEveryFileVerifies() {
    val root = Files.createTempDirectory("nous-store").toFile()
    try {
      val store = ModelPackageStore(File(root, "models"))
      val content = "{\"model_type\":\"lfm2\"}"
      val spec = DownloadSpec(
        repoId = "owner/repo",
        engine = "MNN",
        format = "MNN",
        revision = "rev",
        files = listOf(DownloadFileSpec("config.json", "https://example.invalid/config.json", content.toByteArray().size.toLong())),
      )
      val staging = store.stagingDirectory(spec.repoId)
      File(staging, "config.json").apply {
        parentFile?.mkdirs()
        writeText(content, Charsets.UTF_8)
      }

      assertNull(store.installedDirectory(spec.repoId))

      val manifest = store.commit(spec.repoId, spec)

      assertEquals(1, manifest.files.size)
      assertEquals(content.toByteArray().size.toLong(), manifest.files.single().bytes)
      assertNotNull(store.installedDirectory(spec.repoId))
      assertEquals(PackageVerification.INSTALLED, store.verify(spec.repoId))
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun tamperedFileHidesThePackageAgain() {
    val root = Files.createTempDirectory("nous-store").toFile()
    try {
      val store = ModelPackageStore(File(root, "models"))
      val spec = DownloadSpec(
        repoId = "owner/repo",
        engine = "MNN",
        format = "MNN",
        files = listOf(DownloadFileSpec("llm.mnn", "https://example.invalid/llm.mnn", 4L)),
      )
      val staging = store.stagingDirectory(spec.repoId)
      File(staging, "llm.mnn").apply {
        parentFile?.mkdirs()
        writeText("abcd", Charsets.UTF_8)
      }
      store.commit(spec.repoId, spec)
      assertNotNull(store.installedDirectory(spec.repoId))

      File(store.packageDirectory(spec.repoId), "llm.mnn").appendText("extra")

      assertNull(store.installedDirectory(spec.repoId))
      assertEquals(PackageVerification.INCOMPLETE, store.verify(spec.repoId))
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun commitRejectsWrongSizeAndSha() {
    val root = Files.createTempDirectory("nous-store").toFile()
    try {
      val store = ModelPackageStore(File(root, "models"))
      val badSize = DownloadSpec(
        repoId = "owner/repo",
        engine = "MNN",
        format = "MNN",
        files = listOf(DownloadFileSpec("config.json", "https://example.invalid/config.json", 999L)),
      )
      val staging = store.stagingDirectory(badSize.repoId)
      File(staging, "config.json").apply {
        parentFile?.mkdirs()
        writeText("{}", Charsets.UTF_8)
      }
      try {
        store.commit(badSize.repoId, badSize)
        fail("Expected a size mismatch")
      } catch (expected: java.io.IOException) {
        assertTrue(expected.message.orEmpty().contains("Size mismatch"))
      }

      val badHash = badSize.copy(
        files = listOf(DownloadFileSpec("config.json", "https://example.invalid/config.json", 2L, "0".repeat(64))),
      )
      File(staging, "config.json").apply {
        parentFile?.mkdirs()
        writeText("{}", Charsets.UTF_8)
      }
      try {
        store.commit(badHash.repoId, badHash)
        fail("Expected a hash mismatch")
      } catch (expected: java.io.IOException) {
        assertTrue(expected.message.orEmpty().contains("SHA-256 mismatch"))
      }
      assertNull(store.installedDirectory(badHash.repoId))
    } finally {
      root.deleteRecursively()
    }
  }

  @Test
  fun repositoryIdsAndPathsCannotEscapeTheStoreRoot() {
    try {
      ModelPackageStore.segments("../evil")
      fail("Expected an unsafe repository id to be rejected")
    } catch (_: IllegalArgumentException) {
      // expected
    }
    try {
      ModelPackageStore.segments("owner/repo/extra/segment")
      fail("Expected an unexpected repository shape to be rejected")
    } catch (_: IllegalArgumentException) {
      // expected
    }

    val base = Files.createTempDirectory("nous-store").toFile()
    try {
      assertNull(ModelPackageStore.safeChild(base, "../escape"))
      assertNull(ModelPackageStore.safeChild(base, "/absolute"))
      assertNull(ModelPackageStore.safeChild(base, "dir\\windows"))
      assertNotNull(ModelPackageStore.safeChild(base, "onnx/model.onnx_data"))
    } finally {
      base.deleteRecursively()
    }
  }
}
