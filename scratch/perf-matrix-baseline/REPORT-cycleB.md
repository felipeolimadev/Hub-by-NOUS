# NOUS - Cycle B: protocol-valid latency baseline

**Date:** 25/11/2026 (15:50 local)
**Device:** Poco X8 Pro (`PZLNMRJNQSBER88T`), Android 16 - **disconnected from USB before B2 could run**
**App:** `com.nous.hub` 1.0 debug APK 48.661.304 B (test APK 2.471.609 B)
**MNN:** 3.6.2, commit `7e3c6fb5225d3ccf22807ee641332669df34650d`
**Status:** B1 complete and verified; B2 blocked by hardware absence; no artifacts produced

---

## 1. Executive summary

| Item | State |
|---|---|
| B1 non-profiled OpenCL runtime | **done** - separate tree, `MNN_GPU_TIME_PROFILE=OFF`, verified |
| Existing attribution runtime untouched | **yes** - `build_64_nous_opencl` not rebuilt or modified |
| JNI links against the perf runtime | **yes** - `getRuntimeLastGpuTimeMs()` exported, app compiled and linked |
| Runtime identity in `BuildConfig` | **yes** - `MNN_GPU_PROFILE_RUNTIME=false` in this APK |
| Harness validity rule | **yes** - VALID only when build says non-profiled **and** no sample timer |
| B2 5-run baseline | **BLOCKED** - device vanished from adb; zero runs, zero artifacts |
| Medians / 5-run spread / per-run temperature | **not measured** (nothing to report; see 4) |
| C1 reproducibility question | answered from recorded evidence (section 6) |

---

## 2. B1 - non-profiled OpenCL runtime

### 2.1 Script change

`scripts/build-mnn-android-opencl.ps1` gained:

```
[string]$GpuTimeProfile = 'on'      # 'on' = attribution runtime, 'off' = perf runtime
```

* `on`  -> `project/android/build_64_nous_opencl` (unchanged, `MNN_GPU_TIME_PROFILE=ON`, `MNN_GPU_PROFILE_SILENT=ON`)
* `off` -> `project/android/build_64_nous_opencl_perf` (`MNN_GPU_TIME_PROFILE=OFF`, `MNN_GPU_PROFILE_SILENT` not passed)

The parameter is a string on purpose: `powershell -File` binds every argument as `System.String`, so a `[bool]` parameter cannot be used from a wrapper shell (first two invocations failed on argument binding only - no build ran).

The script now also verifies the resulting `CMakeCache.txt` after configure and throws if
`MNN_OPENCL` is not `ON` or if `MNN_GPU_TIME_PROFILE` is not the expected value. This check needed
`\r?$` anchors because `CMakeCache.txt` is CRLF and .NET `$` matches only before `\n`; the first
post-configure check threw once for that reason, was fixed, and the build then ran to completion.

Patch handling was **not** changed: the skip-when-marker-exists logic is intact, the op-attribution
patch stays applied, and the GPU-timer patch remains in the source (it is inert without the CMake
flag and is required for the JNI symbol to exist).

### 2.2 Exact CMake configure arguments (perf tree)

```
-S C:\Users\Felipe CPD\AppData\Local\Temp\NOUS-MNN-3.6.2
-B C:\Users\Felipe CPD\AppData\Local\Temp\NOUS-MNN-3.6.2\project\android\build_64_nous_opencl_perf
-G Ninja
-DCMAKE_MAKE_PROGRAM=C:\Users\Felipe CPD\AppData\Local\Android\Sdk\cmake\3.22.1\bin\ninja.exe
-DCMAKE_TOOLCHAIN_FILE=C:\Users\Felipe CPD\AppData\Local\Android\Sdk\ndk\27.2.12479018\build\cmake\android.toolchain.cmake
-DCMAKE_INSTALL_PREFIX=...\build_64_nous_opencl_perf
-DCMAKE_BUILD_TYPE=Release
-DANDROID_ABI=arm64-v8a -DANDROID_STL=c++_shared -DANDROID_NATIVE_API_LEVEL=android-29
-DMNN_BUILD_FOR_ANDROID_COMMAND=ON -DMNN_LOW_MEMORY=ON -DMNN_CPU_WEIGHT_DEQUANT_GEMM=ON
-DMNN_BUILD_LLM=ON -DMNN_SUPPORT_TRANSFORMER_FUSE=ON -DMNN_ARM82=ON -DMNN_USE_LOGCAT=ON
-DMNN_BUILD_TEST=OFF -DMNN_BUILD_BENCHMARK=OFF -DMNN_BUILD_TOOLS=OFF -DMNN_BUILD_DEMO=OFF
-DMNN_LLM_BUILD_DEMO=OFF -DMNN_BUILD_DIFFUSION=OFF -DMNN_BUILD_OPENCV=ON -DMNN_IMGCODECS=OFF
-DMNN_OPENCL=ON -DMNN_SEP_BUILD=OFF
-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384 -lc++_shared
-DMNN_GPU_TIME_PROFILE=OFF
```

Build: 643 ninja targets, 3 parallel jobs, finished 15:46:26.

### 2.3 Verification of the new tree

`build_64_nous_opencl_perf\CMakeCache.txt`:

```
MNN_OPENCL:BOOL=ON
MNN_GPU_TIME_PROFILE:BOOL=OFF
MNN_GPU_PROFILE_SILENT:BOOL=OFF      (CMake default, not passed)
ANDROID_ABI:UNINITIALIZED=arm64-v8a
MNN_BUILD_LLM:BOOL=ON  MNN_LOW_MEMORY:BOOL=ON  MNN_ARM82:BOOL=ON
```

Generated `build.ninja` (the actual compile flags):

| tree | `ENABLE_OPENCL_TIME_PROFILER` refs | `MNN_GPU_PROFILE_SILENT` refs |
|---|---|---|
| `build_64_nous_opencl_perf` | **0** | **0** |
| `build_64_nous_opencl` (attribution) | 166 | 166 |

Symbol export (llvm-nm, dynamic):

```
00000000005bb614 T _ZNK3MNN11Transformer3Llm23getRuntimeLastGpuTimeMsEv
```

Present in **both** trees, so the JNI links either way. Library size:
perf 7.019.520 B vs attribution 7.030.616 B.

### 2.4 Graceful degradation (code path, not yet device-measured)

* `CLRuntime::mLastGpuTimeMs` is initialised to `-1.0f` and is only written inside
  `#ifdef ENABLE_OPENCL_TIME_PROFILER` (`OpenCLBackend.cpp`).
* `getRuntimeLastGpuTimeMs()` therefore returns `-1.0f` on the perf runtime.
* `mnn_chat_jni.cpp` maps `<= 0` to `-1`; `MnnChatEngine` does `takeIf { it > 0L }`, so
  `lastGpuOperationMs == null` and `gpuActivityObserved == false`.
* `ChatScreen` already guards the GPU row with `if (stats.gpuActivityObserved)`.

Expected on-device values: `lastGpuOperationMs = null`, `gpuActivityObserved = false`.
This must still be confirmed by the first B2 artifact; it is a code-level expectation today.

### 2.5 Gradle runtime identity

`app/build.gradle.kts`:

```kotlin
val mnnGpuProfileRuntime = providers.gradleProperty("mnnGpuProfileRuntime")
  .map(String::toBooleanStrict).orElse(true).get()
buildConfigField("boolean", "MNN_GPU_PROFILE_RUNTIME", mnnGpuProfileRuntime.toString())
```

Default `true` reflects the attribution runtime that was packaged until now. When
`mnnOpenClPackaged=true` the build reads the packaged `CMakeCache.txt`:

* `-PmnnGpuProfileRuntime=false` + cache with `MNN_GPU_TIME_PROFILE=ON` -> **hard error** (cannot
  label a profiled runtime clean);
* `mnnGpuProfileRuntime=true` + cache `OFF` -> warning only (result stays conservatively INVALID).

Harness (`MnnPerfMatrixInstrumentedTest.buildArtifact`):

```kotlin
val latencyValidity = when {
  BuildConfig.MNN_GPU_PROFILE_RUNTIME -> "INVALID_MNN_GPU_TIME_PROFILE_RUNTIME"
  gpuKernelTimerDetected              -> "INVALID_RUNTIME_REPORTED_GPU_TIMER"
  else                                -> "clean"
}
```

`runtimeGpuProfile` is written into every artifact and into the run log line.

---

## 3. Build gate and outputs

### 3.1 Free RAM

| Moment | Available (Win32_Perf AvailableBytes) |
|---|---|
| After `gradlew --stop` (only leftover 12 MB java) | **2,97 GB** (FreePhysical 3,31 GB) - **gate NOT met** |
| After `EmptyWorkingSet` on Brave/Edge/WhatsApp/explorer (non-destructive) | **4,57 GB** |
| Immediately before the MNN build | **4,19 GB** |
| Immediately before the Gradle build (second trim) | **4,70 GB** |

The 4 GB gate was only met after trimming working sets; no user application was closed.

### 3.2 Builds

* MNN runtime: one build invocation, 3 jobs, `BUILD` output ends with
  `OpenCL build (GPU time profile: OFF) installed under ...build_64_nous_opencl_perf`.
* App: **one** Gradle invocation (no `--no-daemon`):

```
.\gradlew :app:assembleDebug :app:assembleDebugAndroidTest `
  "-PmnnSourceRoot=C:/Users/Felipe CPD/AppData/Local/Temp/NOUS-MNN-3.6.2" `
  "-PmnnInstallRoot=C:/Users/Felipe CPD/AppData/Local/Temp/NOUS-MNN-3.6.2/project/android/build_64_nous_opencl_perf" `
  -PmnnOpenClPackaged=true -PmnnWarmUpEnabled=false -PmnnGpuProfileRuntime=false
```

`BUILD SUCCESSFUL in 2m 3s` (73 tasks). `mnn_chat_jni.cpp` compiled and linked against the perf
runtime with no missing symbol.

### 3.3 Packaged runtime is the perf runtime (proof)

The APK entry `lib/arm64-v8a/libMNN.so` has size 7.019.520 B and SHA-256
`4FB1107A…F6699BB4`. Running the same `llvm-strip --strip-unneeded` that Gradle applies on the perf
library yields **the identical hash**, while the raw installed perf lib is `026CFD5D…A4B64CC`.
The APK therefore contains the perf build, not a stale attribution binary (whose size differs).

Generated identity:

```
MNN_GPU_PROFILE_RUNTIME = false
MNN_OPENCL_PACKAGED = true
MNN_WARM_UP_ENABLED = false
```

---

## 4. B2 - baseline measurement

**Blocked. No run was executed and no artifact exists.**

The device disappeared between the build and the install step:

* `adb devices` -> empty; `adb kill-server` / `start-server` -> still empty;
* three retries 15 s apart -> empty;
* GNP enumeration shows no Android/MTP/ADB device on any USB controller (only keyboard/hubs);
* `mobile_list_available_devices` -> `{"devices":[]}`.

Consequently the requested 5-run table (medians/min/max per shape and cold|warm, validity flag per
artifact, per-run temperature, spread) **cannot be produced honestly**; reporting numbers here would
mean inventing them.

### 4.1 Reference numbers that the 5-run campaign will be compared against (previous cycle, C2)

`scratch/perf-matrix/absent-20261125-144811.json`, profiled runtime, cache absent, warm-up OFF,
repeats=1, GPU only, all rows `profileFallbackEntries=0`:

| shape | mode | prefill ms | decode ms | tok/s |
|---|---|---|---|---|
| short_30t | cold | 7.636 | 7.859 | 8,14 |
| short_30t | warm | 773 | 3.745 | 11,48 |
| medium_300t | cold | 20.617 | 7.115 | 9,00 |
| medium_300t | warm | 4.707 | 6.724 | 9,52 |
| long_2500t | cold | 68.756 | 7.812 | 8,19 |
| long_2500t | warm | 32.602 | 6.870 | 9,32 |
| calib_mail32_exact | cold | 41.584 | 7.311 | 8,75 |
| calib_mail32_exact | warm | 20.488 | 6.718 | 9,53 |

These are the `15 %` comparison anchors for B3.

### 4.2 Ready to run

`scripts/perf-matrix-baseline.ps1` (new) implements the B2 protocol:

* `-Runs 5 -Repeats 5 -Backends gpu`, `cacheCondition absent` passed to the harness and verified on
  the host before every attempt (deletes only `mnn_cachefile.bin`, never `*.opencl.weight`);
* `am force-stop` before every attempt;
* temperature gate: waits for `<= 35 C` (`-CoolWaitMinutes 25`), and discards a round if the
  harness verdict trips or the driver observes a rise `> 4 C`, printing the discard reason;
* requires exactly one new artifact per run and aborts on `latencyValidity != "clean"` or any GPU
  row with `profileFallbackEntries != 0`;
* aggregates per-run medians, the 5-run spread (median/min/max of the run medians), pooled medians,
  the deviation against the C2 artifact with a 15 % flag, and writes
  `scratch/perf-matrix-baseline/baseline-summary-<stamp>.json`.

Command (once the phone is attached):

```
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\perf-matrix-baseline.ps1
```

---

## 5. B3 stop-condition status

| Condition | Triggered? |
|---|---|
| perf runtime shows CPU fallback on GPU rows | not measured |
| baseline medians deviate > 15 % from C2 | not measured |
| a build or run fails twice for the same reason | no - both failures were one-off (PowerShell bool binding; CRLF regex) and were fixed before the successful builds |

---

## 6. Is the C1 cache test reproducible in normal usage?

Recorded evidence, no new measurement:

1. C1 cache-present artifacts: `mnn_cachefile.bin` 1.067.096 B,
   `local-inference/lfm3-1.7b-precision-normal-v1-gpu/`, mtime **13:10:48**, never modified during
   either C1 round (`cacheCreatedDuringRun=false`).
2. That mtime coincides with `scratch/backend-attribution/instrument-multiturn.txt` (13:10:49), i.e.
   the **multiturn chat test wrote the cache**. The matrix rounds before and after it did not.
3. C2 (cache deleted) ran 254 s / 16 samples and **did not recreate** it
   (`cacheCreatedDuringRun=false`); the file was still absent at the end of C2 and at the start of
   this cycle.

Conclusion: with this runtime, a matrix round alone never creates the tuning cache, but a real
chat/multiturn path does, and the file then survives process death. So the C1 "present" state **is
reachable in normal usage**, but only after the app has completed a cache-writing session - a plain
short chat that is force-stopped afterwards leaves the app cache-absent (the state C2 measured and
the state this cycle inherits). The 1.8x warm slowdown is therefore user-reachable, not a harness
artifact; what is not yet proven is which user action deterministically triggers the write. Mark
this as evidence-backed inference (one observed write, one observed non-write), not a controlled
experiment.

C1 vs C2 summary (prefill, ms), for the record:

| shape/mode | cache present (C1) | cache absent (C2) | present/absent |
|---|---|---|---|
| short cold | 1.962 | 7.636 | 0,26 |
| short warm | 1.329 | 773 | **1,72** |
| medium cold | 9.185 | 20.617 | 0,45 |
| medium warm | 9.021 | 4.707 | **1,92** |
| long cold | 57.412 | 68.756 | 0,84 |
| long warm | 56.642 | 32.602 | **1,74** |
| calib cold | 38.720 | 41.584 | 0,93 |
| calib warm | 37.597 | 20.488 | **1,83** |

---

## 7. Risks / open items

* **R1** - B2 has no data; every B2 number is outstanding.
* **R2** - `lastGpuOperationMs == null` on the perf runtime is a code-level expectation; the first
  artifact must show `runtimeGpuProfile=false`, `latencyValidity=clean` and per-sample
  `gpuKernelTimerActive=false`. If any sample still reports a timer, the run is INVALID by design
  and the runtime identity is wrong, not the harness.
* **R3** - With `repeats=5` the harness produces **1 cold + 9 warm** samples per shape per run (cold
  is "first use in this process"), not 5+5. The 5-run spread therefore comes from 5 cold values
  (one per run) and 45 warm values; the driver reports both levels.
* **R4** - Device thermal: 5 x ~13 min of GPU prefill can exceed the 4 C delta; discards must be
  reported, not averaged.
* **R5** - The `scratch/perf-matrix-baseline` artifacts from this cycle contain only build logs; no
  measurement JSON.

---

## 8. Next action

**Reconnect the Poco X8 Pro (`PZLNMRJNQSBER88T`), then run
`powershell -NoProfile -ExecutionPolicy Bypass -File scripts\perf-matrix-baseline.ps1`.**
Everything else is built, installed-ready and verified: perf runtime + app/test APKs are in place,
the runtime identity is in `BuildConfig`, and the driver enforces the B2 protocol including the
15 % stop condition against C2. Nothing should be scaled up or interpreted before those five
artifacts exist.
