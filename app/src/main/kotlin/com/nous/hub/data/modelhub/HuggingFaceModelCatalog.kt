package com.nous.hub.data.modelhub

import com.nous.hub.data.ai.LocalInferenceEngine
import com.nous.hub.data.log.AppLogs
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class CatalogPage(val models: List<HubModel>, val hasMore: Boolean)

/**
 * Public Hub metadata client.
 *
 * Only model metadata is requested. Prompts, conversations, credentials and personal content
 * are never sent. There is no catalog-side model execution and no download here — downloads are
 * explicit user actions handled by [ModelDownloadManager].
 */
class HuggingFaceModelCatalog {
  suspend fun search(query: String, engine: LocalInferenceEngine, offset: Int): CatalogPage =
    withContext(Dispatchers.IO) {
      val safeQuery = query.trim().take(MAX_QUERY_CHARS)
      if (safeQuery.isEmpty()) return@withContext CatalogPage(emptyList(), hasMore = false)
      val encoded = URLEncoder.encode(safeQuery, Charsets.UTF_8.name())
      val body = get("https://huggingface.co/api/models?search=$encoded&limit=$PAGE_SIZE&offset=${offset.coerceAtLeast(0)}&blobs=true&expand%5B%5D=siblings&expand%5B%5D=sha")
      val array = JSONArray(body)
      val models = buildList {
        for (i in 0 until array.length()) {
          val item = array.optJSONObject(i) ?: continue
          parse(item, engine)?.let(::add)
        }
      }
      CatalogPage(models, array.length() >= PAGE_SIZE)
    }

  /** Fetches one exact repository revision's manifest. Used by the curated suggestions. */
  suspend fun fetchModel(repoId: String, engine: LocalInferenceEngine): HubModel? = withContext(Dispatchers.IO) {
    val encodedId = repoId.split('/').joinToString("/") { URLEncoder.encode(it, Charsets.UTF_8.name()) }
    val body = get("https://huggingface.co/api/models/$encodedId?blobs=true&expand%5B%5D=siblings&expand%5B%5D=sha")
    parse(JSONObject(body), engine)
  }

  private fun get(url: String): String {
    val startedAtMs = System.currentTimeMillis()
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
      connectTimeout = 12_000
      readTimeout = 20_000
      requestMethod = "GET"
      instanceFollowRedirects = true
      setRequestProperty("Accept", "application/json")
      setRequestProperty("User-Agent", USER_AGENT)
    }
    return try {
      val code = connection.responseCode
      AppLogs.event(
        "http.hf.metadata",
        "status" to code,
        "path" to url.substringAfter("huggingface.co").substringBefore('?'),
        "ms" to (System.currentTimeMillis() - startedAtMs),
      )
      if (code !in 200..299) {
        throw IOException("Hugging Face returned HTTP $code.")
      }
      connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (error: IOException) {
      AppLogs.w(
        "HuggingFace",
        "metadata request failed: ${error.message} (${System.currentTimeMillis() - startedAtMs} ms)",
        error,
      )
      throw error
    } finally {
      connection.disconnect()
    }
  }

  private fun parse(item: JSONObject, engine: LocalInferenceEngine): HubModel? {
    val id = item.optString("id").takeIf(String::isNotBlank) ?: return null
    val siblings = item.optJSONArray("siblings") ?: JSONArray()
    val files = buildList {
      for (i in 0 until siblings.length()) {
        val sibling = siblings.optJSONObject(i) ?: continue
        val path = sibling.optString("rfilename").takeIf(String::isNotBlank) ?: continue
        val lfs = sibling.optJSONObject("lfs")
        val size = sibling.optLong("size", -1L).takeIf { it >= 0 }
          ?: lfs?.optLong("size", -1L)?.takeIf { it >= 0 }
        // Hugging Face exposes the LFS digest as `lfs.sha256` (tree API); older payloads used `oid`.
        val sha256 = (lfs?.optString("sha256") ?: lfs?.optString("oid"))?.takeIf { it.matches(SHA256_PATTERN) }
        add(HubFile(path, size, sha256))
      }
    }
    val plan = ModelPackagePlan.plan(engine, id, files)
    val installedBytes = plan.installFiles.mapNotNull(HubFile::bytes).takeIf { it.size == plan.installFiles.size }?.sum()
    return HubModel(
      id = id,
      revision = item.optString("sha").takeIf(String::isNotBlank),
      engine = engine,
      format = plan.format,
      files = files,
      reportedBytes = installedBytes ?: files.mapNotNull(HubFile::bytes).takeIf { it.isNotEmpty() }?.sum(),
      compatibility = plan.compatibility,
      explanation = plan.explanation,
      installFiles = plan.installFiles,
      requiredPaths = plan.requiredPaths,
    )
  }

  companion object {
    const val USER_AGENT = "NOUS-Android-ModelHub/1.0"

    /** Metadata-only revision-pinned download URL. Path segments are encoded individually. */
    fun downloadUrl(repoId: String, revision: String?, path: String): String {
      val encodedId = repoId.split('/').joinToString("/") { encodeSegment(it) }
      val encodedRevision = encodeSegment(revision ?: "main")
      val encodedPath = path.split('/').joinToString("/") { encodeSegment(it) }
      return "https://huggingface.co/$encodedId/resolve/$encodedRevision/$encodedPath"
    }

    private fun encodeSegment(value: String): String =
      URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private const val PAGE_SIZE = 20
    private const val MAX_QUERY_CHARS = 160
    private val SHA256_PATTERN = Regex("[0-9a-fA-F]{64}")
  }
}
