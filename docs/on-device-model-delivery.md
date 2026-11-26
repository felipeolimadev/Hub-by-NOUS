# On-device model delivery (Hugging Face, runtime download)

NOUS ships **no model weights**. The APK/AAB contains only the MNN runtime (`libnous_mnn.so`
when built with a pinned MNN checkout), the app code, and UI assets. Every model file is
downloaded from public Hugging Face repositories **at runtime**, into app-private storage, only
after an explicit user action in **Model Hub**.

Play Asset Delivery is no longer used and the `:modelpack` asset pack module has been removed.
There is no `nous_lfm3_17b` pack, no model directory inside `assets/`, and no model file in the
bundle.

## What the user does

1. Open **Chat → Model Hub** (or **Settings → Model Hub**).
2. Pick an inference engine: **MNN** or **ONNX Runtime · NeuroPilot**.
3. Open **Details** on a repository (the pinned suggestions appear first; public search is also
   available). The detail screen lists **every file that will be downloaded** with its size,
   the total, and the revision.
4. Tap **Download from Hugging Face**.
5. Progress, pause/cancel and retry are provided by WorkManager. Partial files are resumed with
   HTTP `Range` requests across app restarts and WorkManager retries.
6. After all files verify, the package is installed, saved in the installed-model library,
   selected, and `LocalInferenceRepository.prepare()` is attempted.

The **Download** action is enabled only when the repository manifest contains the complete file
set for the selected engine. Files are never converted between formats and no engine fallback is
performed.

## Storage layout

```
filesDir/models/<owner>/<name>/            installed package (relative repo paths preserved)
filesDir/models/<owner>/<name>/.nous-package.json   completion marker + file sizes/SHA-256
filesDir/models/.staging/<owner>/<name>/   partial downloads (`<path>.part`)
```

`ModelPackageStore` exposes a directory only when:

- `.nous-package.json` exists (written after the last file verified);
- every file listed in the marker is present with the recorded size.

A tampered or half-deleted package stops being resolvable. Relative paths are preserved because
ONNX external tensor data (`<graph>_data`, `<graph>.data`) is resolved next to its graph.

Removing a model from the library (explicit confirmation in the UI) deletes both the installed
package and its staging tree. Switching engines never deletes or hides models: every engine's
installations stay listed and selectable.

## Pinned suggestions and compatibility rules

| Engine | Suggested repository | Required files |
|---|---|---|
| MNN | `darkmaniac7/LFM3-1.7B-MNN` (revision `fa89134e36b69aa288d375bc2851482e11043aab`) | `config.json`, `llm.mnn`, `llm.mnn.weight`, `llm_config.json`, `tokenizer.mtok` |
| ONNX | `LiquidAI/LFM3-1.7B-ONNX` | `.onnx` graph + **all** external data shards for that variant + tokenizer + `config.json` |

- MNN: a repository that does not contain the loader's required files is marked
  **Incompatible**, and an ONNX/GGUF/LiteRT repository is never treated as an MNN package.
  The pinned LFM3 repository is **Compatible**; other MNN families are
  **Requires validation** (files are downloadable, but no chat-template adapter is proven).
- ONNX: one declared quantization variant is downloaded (`q4f32` preferred, then `q4/q8/int4/int8`),
  never every variant. The compatibility label is always **Requires validation**: ONNX Runtime and
  the NeuroPilot plugin EP are packaged, but a session and an attached EP device are only proven
  for the graph/device at runtime, and token generation is not implemented yet.
- GGUF and LiteRT repositories are never labelled loadable by either engine.

## Download correctness

`ModelDownloadWorker` (a `CoroutineWorker`) receives the complete manifest as JSON, then:

1. rejects unsafe repository/file paths before any network or file work;
2. checks free space on the staging volume (with a safety margin) and fails with an explicit
   message when insufficient;
3. follows Hugging Face's redirect to its CDN while preserving `Range` headers;
4. verifies exact size and, when Hugging Face publishes the LFS digest (`lfs.sha256`, legacy
   `lfs.oid`), the hash; a mismatch discards the file and fails with the reason;
5. writes the completion marker and atomically moves the staging tree into place.

Only model metadata and explicit model downloads reach `huggingface.co`. Prompts,
conversations, Gmail content, and personal data are never sent there.

A download runs as normal WorkManager work (network-connected constraint). Android may suspend
background work; because every file resumes from its `.part` offset, the transfer continues after
the worker is rescheduled. A foreground-service upgrade is not part of this build.

## Runtime reality

- **MNN** runtime packaging is unchanged: `nous_mnn` is built from a pinned MNN checkout when
  `-PmnnSourceRoot`/`MNN_SOURCE_ROOT` is provided. CPU always works; OpenCL is selectable only
  when the runtime was built with it (`MNN_OPENCL_PACKAGED`). NPU is reported unavailable.
- **ONNX Runtime + MediaTek NeuroPilot plugin EP are packaged** on `arm64-v8a`:
  - `lib/arm64-v8a/libonnxruntime.so` comes from `com.microsoft.onnxruntime:onnxruntime-android`
    (pinned to **1.26.0**, the ORT version the EP prebuilt targets);
  - `lib/arm64-v8a/libonnxruntime_providers_neuropilot.so` and
    `lib/arm64-v8a/libneuron_op_capability.so` come from the official
    `onnxruntime-ep-neuropilot v0.3.1` `android-arm64-v8a` release tarball (see
    `app/src/main/cpp/third_party/neuropilot-ep/NOTICE`);
  - `libonnxruntime.so` is **not** linked at build time: `app/src/main/cpp/onnx_chat_jni.cpp`
    `dlopen`s it and resolves `OrtGetApiBase`. The plugin EP is registered with
    `RegisterExecutionProviderLibrary`, its devices are enumerated with `GetEpDevices`, and only
    then is an `OrtSession` created with `SessionOptionsAppendExecutionProvider_V2`.
  - `nativeDiagnostics` returns the evidence (`providerLoaded`, `envCreated`, `epDeviceCount`,
    `epDeviceNames`, `sessionCreated`, `providerNames`, `epAppended`, `lastError`) and Model Hub
    shows it. NPU execution is never claimed from provider packaging alone, and no CPU session is
    substituted when the EP reports no device — the load fails with the exact `OrtStatus` message.
- **Token generation over the ONNX graph is not implemented** in this milestone. `nativeGenerate`
  returns code `5` with "ONNX token generation not implemented in this milestone (runtime loaded,
  generation pending)". Chat surfaces that verbatim; no tokens are fabricated. ONNX files can still
  be downloaded, verified, installed, selected and removed. There is no silent fallback to MNN.
- Chat, Gmail summaries and isolated generation all use the selected installed model through
  `LocalInferenceRepository`. With no selection (or an unavailable model), they return an explicit
  error instead of guessing.

## Verification

```powershell
.\gradlew assembleDebug
.\gradlew testDebugUnitTest
.\gradlew lintDebug
```

Unit tests cover the manifest planner (MNN required files, ONNX external data, GGUF/ONNX never
MNN-loadable), the app-private store (exposure only after verification, tamper detection, path
traversal rejection) and the inference repository's explicit unavailable messages. The full suite
is green (339/339 across 35 classes); `lintDebug` reports no errors.
