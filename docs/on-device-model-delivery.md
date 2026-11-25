# On-device model delivery

The Chat screen selects **LFM3 1.7B (MNN)**, a 4-bit MNN package converted by
TokForge/darkmaniac7 from LiquidAI/LFM3-1.7B. The source repository is pinned
to `fa89134e36b69aa288d375bc2851482e11043aab`. Its 9 pinned files total
1,307,151,774 bytes (1.307 GB decimal; 1.217 GiB). The source cache contains
additional Windows-only config variants; they are excluded from the PAD pack.

The model package is distributed under **LFM Open License v1.0**. Its original
`LICENSE` is retained beside the model, with a copy and attribution notice in
`modelpack/src/main/assets/legal/`. Section 5 includes a commercial-use revenue
threshold; consult the included license for its terms. MNN runtime licensing is
separate from the model license.

The asset pack identity is `nous_lfm3_17b`, separate from the previous
`nous_qwen35_08b` pack. Delivery resolves only the LFM3 pack and validates
`config.json`, `llm.mnn`, `llm.mnn.weight`, `llm_config.json`, and
`tokenizer.mtok` before exposing its model directory. This prevents an old
Qwen pack from being treated as the currently selected model after an app
update. The previous model cache remains outside the repository; device app
data is not part of the pack staging process.

The model package is staged from an existing local cache, without putting
weight binaries in Git:

```powershell
.\gradlew bundleDebug `
  -PnousModelDirectory="D:\NOUS_model_cache\LFM3-1.7B-MNN" `
  -PmnnSourceRoot="C:\path\to\pinned\MNN"
```

The `modelpack/src/main/assets/model/` directory is generated and git-ignored.
`modelpack/build.gradle.kts` stages only the exact file allowlist from the
pinned repository revision.

## Local Play Asset Delivery packaging

Create and install the local-testing APK set with the official bundletool. This
does not publish or upload a build:

```powershell
java -jar D:\NOUS_model_cache\bundletool-all-1.18.3.jar build-apks `
  --bundle=app\build\outputs\bundle\debug\app-debug.aab `
  --output=app\build\outputs\bundle\debug\app-debug-local.apks `
  --local-testing --overwrite
java -jar D:\NOUS_model_cache\bundletool-all-1.18.3.jar install-apks `
  --apks=app\build\outputs\bundle\debug\app-debug-local.apks
```

Local-testing asset delivery is for device validation only. The application
should request the on-demand pack only after an explicit user action. Installing
an app update and downloading/loading the model are distinct actions.
