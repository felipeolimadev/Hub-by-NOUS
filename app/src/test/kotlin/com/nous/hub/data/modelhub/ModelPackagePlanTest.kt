package com.nous.hub.data.modelhub

import com.nous.hub.data.ai.LocalInferenceEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelPackagePlanTest {
  private fun file(path: String, bytes: Long = 10L, sha: String? = null) = HubFile(path, bytes, sha)

  private val mnnFiles = listOf(
    file("config.json", 527L),
    file("llm.mnn", 1_122_880L),
    file("llm.mnn.json", 2_687_389L),
    file("llm.mnn.weight", 1_297_925_440L, "a".repeat(64)),
    file("llm_config.json", 13_103L),
    file("tokenizer.mtok", 5_386_333L, "b".repeat(64)),
    file("LICENSE", 10_574L),
    file("README.md", 3_871L),
    file(".gitattributes", 57L),
  )

  @Test
  fun knownMnnPackageIsCompatibleAndExcludesRepoMetadata() {
    val plan = ModelPackagePlan.plan(LocalInferenceEngine.MNN, ModelCatalogIds.LFM3_MNN_REPO, mnnFiles)

    assertEquals(ModelFormat.MNN, plan.format)
    assertEquals(ModelCompatibility.COMPATIBLE, plan.compatibility)
    assertEquals(ModelPackagePlan.MNN_REQUIRED_FILES, plan.requiredPaths)
    assertTrue(plan.installFiles.none { it.path == ".gitattributes" })
    assertTrue(plan.installFiles.any { it.path == "llm.mnn.weight" })
  }

  @Test
  fun unknownMnnFamilyRequiresValidationButRemainsDownloadable() {
    val plan = ModelPackagePlan.plan(LocalInferenceEngine.MNN, "someone/other-mnn-model", mnnFiles)
    val model = HubModel(
      id = "someone/other-mnn-model",
      revision = "rev",
      engine = LocalInferenceEngine.MNN,
      format = plan.format,
      files = mnnFiles,
      reportedBytes = 100L,
      compatibility = plan.compatibility,
      explanation = plan.explanation,
      installFiles = plan.installFiles,
      requiredPaths = plan.requiredPaths,
    )

    assertEquals(ModelCompatibility.REQUIRES_VALIDATION, plan.compatibility)
    assertTrue(model.canDownload)
  }

  @Test
  fun incompleteMnnManifestIsIncompatible() {
    val plan = ModelPackagePlan.plan(
      LocalInferenceEngine.MNN,
      ModelCatalogIds.LFM3_MNN_REPO,
      mnnFiles.filterNot { it.path == "tokenizer.mtok" },
    )

    assertEquals(ModelCompatibility.INCOMPATIBLE, plan.compatibility)
    assertTrue(plan.explanation.contains("tokenizer.mtok"))
    assertTrue(plan.installFiles.isEmpty())
  }

  @Test
  fun onnxRepositoryIsNeverTreatedAsAnMnnPackage() {
    val plan = ModelPackagePlan.plan(
      LocalInferenceEngine.MNN,
      ModelCatalogIds.LFM3_ONNX_REPO,
      listOf(file("onnx/model_q4f32.onnx", 322_000L), file("tokenizer.json"), file("config.json")),
    )

    assertEquals(ModelFormat.ONNX, plan.format)
    assertEquals(ModelCompatibility.INCOMPATIBLE, plan.compatibility)
    assertTrue(plan.explanation.contains("not an MNN package"))
  }

  @Test
  fun onnxPlanIncludesEveryExternalDataShardForTheChosenVariant() {
    val files = listOf(
      file("onnx/model_q4f32.onnx", 322_000L),
      file("onnx/model_q4f32.onnx_data", 2_147_131_392L),
      file("onnx/model_q4f32.onnx_data_1", 87_838_720L),
      file("onnx/model_q8.onnx", 200_000L),
      file("onnx/model_q8.onnx_data", 10L),
      file("tokenizer.json", 1000L),
      file("tokenizer_config.json", 500L),
      file("config.json", 600L),
      file("chat_template.jinja", 120L),
      file("generation_config.json", 80L),
      file("README.md", 30L),
      file(".gitattributes", 20L),
    )

    val plan = ModelPackagePlan.plan(LocalInferenceEngine.ONNX_NEUROPILOT, ModelCatalogIds.LFM3_ONNX_REPO, files)
    val paths = plan.installFiles.map(HubFile::path)

    assertEquals(ModelFormat.ONNX, plan.format)
    assertEquals(ModelCompatibility.REQUIRES_VALIDATION, plan.compatibility)
    assertTrue(paths.contains("onnx/model_q4f32.onnx"))
    assertTrue(paths.contains("onnx/model_q4f32.onnx_data"))
    assertTrue(paths.contains("onnx/model_q4f32.onnx_data_1"))
    assertFalse(paths.contains("onnx/model_q8.onnx"))
    assertTrue(paths.contains("tokenizer.json"))
    assertTrue(paths.contains("config.json"))
    assertEquals(
      setOf(
        "onnx/model_q4f32.onnx",
        "onnx/model_q4f32.onnx_data",
        "onnx/model_q4f32.onnx_data_1",
        "tokenizer.json",
        "config.json",
      ),
      plan.requiredPaths,
    )
  }

  @Test
  fun ggufRepositoryIsIncompatibleWithBothEngines() {
    val files = listOf(file("model-q4.gguf", 4_000_000_000L))

    val forMnn = ModelPackagePlan.plan(LocalInferenceEngine.MNN, "someone/gguf", files)
    val forOnnx = ModelPackagePlan.plan(LocalInferenceEngine.ONNX_NEUROPILOT, "someone/gguf", files)

    assertEquals(ModelFormat.GGUF, forMnn.format)
    assertEquals(ModelCompatibility.INCOMPATIBLE, forMnn.compatibility)
    assertEquals(ModelFormat.GGUF, forOnnx.format)
    assertEquals(ModelCompatibility.INCOMPATIBLE, forOnnx.compatibility)
  }

  @Test
  fun emptyManifestIsInsufficientMetadata() {
    val plan = ModelPackagePlan.plan(LocalInferenceEngine.MNN, "someone/empty", emptyList())
    assertEquals(ModelCompatibility.INSUFFICIENT_METADATA, plan.compatibility)
  }
}
