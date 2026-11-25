import org.gradle.api.tasks.Sync

plugins {
  id("com.android.asset-pack")
}

assetPack {
  // A new pack id prevents a previously delivered Qwen package from ever being
  // interpreted as the selected LFM3 model after an app update.
  packName.set("nous_lfm3_17b")
  dynamicDelivery {
    deliveryType.set("on-demand")
  }
}

val modelDirectory = providers.gradleProperty("nousModelDirectory")
  .orElse(providers.environmentVariable("NOUS_MODEL_DIRECTORY"))
val stagedModelDirectory = layout.projectDirectory.dir("src/main/assets/model")

val stageModelPack by tasks.registering(Sync::class) {
  val sourcePath = modelDirectory.orNull
  if (sourcePath != null) {
    from(sourcePath) {
      // Only include files present in the pinned LFM3 repository revision.
      // The downloaded cache also contains unpinned Windows-only configs.
      include(
        "LICENSE",
        "README.md",
        "config.json",
        "llm.mnn",
        "llm.mnn.json",
        "llm.mnn.weight",
        "llm_config.json",
        "tokenizer.mtok",
      )
    }
    into(stagedModelDirectory)
    // Gradle's default copy excludes omit dotfiles; copy this pinned metadata
    // file explicitly so the staged source package matches the exact repo size.
    val gitAttributes = file(sourcePath).resolve(".gitattributes")
    val stagedGitAttributes = stagedModelDirectory.file(".gitattributes").asFile
    inputs.file(gitAttributes)
    outputs.file(stagedGitAttributes)
    doLast {
      java.nio.file.Files.copy(
        gitAttributes.toPath(),
        stagedGitAttributes.toPath(),
        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
      )
    }
  }
  onlyIf { sourcePath != null }
}

tasks.configureEach {
  if (name == "preBuild" || (name.startsWith("merge") && name.endsWith("Assets"))) {
    dependsOn(stageModelPack)
  }
}
