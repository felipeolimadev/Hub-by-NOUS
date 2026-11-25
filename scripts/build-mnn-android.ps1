param(
  [string]$MnnSourceRoot = (Join-Path $PSScriptRoot '..\build\mnn-3.6.2'),
  [string]$AndroidSdkRoot = $env:ANDROID_SDK_ROOT,
  [string]$AndroidNdkRoot = $env:ANDROID_NDK_HOME,
  [int]$ParallelJobs = 4
)

$ErrorActionPreference = 'Stop'
$expectedCommit = '7e3c6fb5225d3ccf22807ee641332669df34650d'
$mnnTag = '3.6.2'

if ([string]::IsNullOrWhiteSpace($AndroidSdkRoot)) {
  $AndroidSdkRoot = $env:ANDROID_HOME
}
if ([string]::IsNullOrWhiteSpace($AndroidSdkRoot)) {
  $projectRoot = Split-Path -Parent $PSScriptRoot
  $sdkLine = Get-Content (Join-Path $projectRoot 'local.properties') |
    Where-Object { $_ -match '^sdk\.dir=' } |
    Select-Object -First 1
  if ($sdkLine) {
    $AndroidSdkRoot = ($sdkLine -split '=', 2)[1].Replace('\:', ':').Replace('\\', '\')
  }
}
if ([string]::IsNullOrWhiteSpace($AndroidSdkRoot)) {
  throw 'Set ANDROID_SDK_ROOT (or ANDROID_HOME) to the installed Android SDK.'
}
if ([string]::IsNullOrWhiteSpace($AndroidNdkRoot)) {
  $AndroidNdkRoot = Join-Path $AndroidSdkRoot 'ndk\27.2.12479018'
}

$cmakeRoot = Join-Path $AndroidSdkRoot 'cmake\3.22.1\bin'
$cmake = Join-Path $cmakeRoot 'cmake.exe'
$ninja = Join-Path $cmakeRoot 'ninja.exe'
if (-not (Test-Path -LiteralPath $cmake)) { throw "CMake 3.22.1 not found: $cmake" }
if (-not (Test-Path -LiteralPath $ninja)) { throw "Ninja not found: $ninja" }
if (-not (Test-Path -LiteralPath (Join-Path $AndroidNdkRoot 'build\cmake\android.toolchain.cmake'))) {
  throw "Android NDK 27.2.12479018 not found: $AndroidNdkRoot"
}

if (-not (Test-Path -LiteralPath (Join-Path $MnnSourceRoot 'CMakeLists.txt'))) {
  New-Item -ItemType Directory -Path (Split-Path -Parent $MnnSourceRoot) -Force | Out-Null
  git clone --depth 1 --branch $mnnTag https://github.com/alibaba/MNN.git $MnnSourceRoot
  if ($LASTEXITCODE -ne 0) { throw 'Cloning the official Alibaba/MNN source failed.' }
}

$actualCommit = (& git -C $MnnSourceRoot rev-parse HEAD).Trim()
if ($LASTEXITCODE -ne 0 -or $actualCommit -ne $expectedCommit) {
  throw "Expected Alibaba/MNN $mnnTag at $expectedCommit; found $actualCommit."
}

# Keep the JNI ABI compatible in CPU and accelerator builds. The accessor returns
# -1 for CPU runtimes and reads a GPU timestamp only when a profiled backend is active.
$gpuTimerPatch = Join-Path $PSScriptRoot 'mnn\MNN-3.6.2-llm-gpu-time.patch'
$llmHeader = Join-Path $MnnSourceRoot 'transformers\llm\engine\include\llm\llm.hpp'
if (-not (Select-String -Path $llmHeader -Pattern 'getRuntimeLastGpuTimeMs' -Quiet)) {
  & git -C $MnnSourceRoot apply --check $gpuTimerPatch
  if ($LASTEXITCODE -ne 0) { throw 'GPU timer patch does not match the pinned MNN source.' }
  & git -C $MnnSourceRoot apply $gpuTimerPatch
  if ($LASTEXITCODE -ne 0) { throw 'Could not apply the pinned MNN GPU timer patch.' }
}

# The opt-in attribution patch records per-operation host dispatch metadata for
# isolated benchmark requests; production generation leaves it disabled.
$opAttributionPatch = Join-Path $PSScriptRoot 'mnn\MNN-3.6.2-op-attribution.patch'
$pipelineSource = Join-Path $MnnSourceRoot 'source\core\Pipeline.cpp'
if (-not (Select-String -Path $pipelineSource -Pattern 'nousOpProfileStart' -Quiet)) {
  & git -C $MnnSourceRoot apply --check $opAttributionPatch
  if ($LASTEXITCODE -ne 0) { throw 'Operation attribution patch does not match the pinned MNN source.' }
  & git -C $MnnSourceRoot apply $opAttributionPatch
  if ($LASTEXITCODE -ne 0) { throw 'Could not apply the pinned MNN operation attribution patch.' }
}

$buildDirectory = Join-Path $MnnSourceRoot 'project\android\build_64_nous'
New-Item -ItemType Directory -Path $buildDirectory -Force | Out-Null
$configureArguments = @(
  '-S', $MnnSourceRoot,
  '-B', $buildDirectory,
  '-G', 'Ninja',
  "-DCMAKE_MAKE_PROGRAM=$ninja",
  "-DCMAKE_TOOLCHAIN_FILE=$(Join-Path $AndroidNdkRoot 'build\cmake\android.toolchain.cmake')",
  "-DCMAKE_INSTALL_PREFIX=$buildDirectory",
  '-DCMAKE_BUILD_TYPE=Release',
  '-DANDROID_ABI=arm64-v8a',
  '-DANDROID_STL=c++_shared',
  '-DANDROID_NATIVE_API_LEVEL=android-29',
  '-DMNN_BUILD_FOR_ANDROID_COMMAND=ON',
  '-DMNN_LOW_MEMORY=ON',
  '-DMNN_CPU_WEIGHT_DEQUANT_GEMM=ON',
  '-DMNN_BUILD_LLM=ON',
  '-DMNN_SUPPORT_TRANSFORMER_FUSE=ON',
  '-DMNN_ARM82=ON',
  '-DMNN_USE_LOGCAT=ON',
  '-DMNN_BUILD_TEST=OFF',
  '-DMNN_BUILD_BENCHMARK=OFF',
  '-DMNN_BUILD_TOOLS=OFF',
  '-DMNN_BUILD_DEMO=OFF',
  '-DMNN_LLM_BUILD_DEMO=OFF',
  '-DMNN_BUILD_DIFFUSION=OFF',
  # The approved Qwen3.5 package loads a Qwen3-VL vision processor at model init,
  # even for text-only turns, so MNN's built-in CV/vision processor support is required.
  '-DMNN_BUILD_OPENCV=ON',
  '-DMNN_IMGCODECS=OFF',
  '-DMNN_OPENCL=OFF',
  '-DMNN_SEP_BUILD=OFF',
  '-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384 -lc++_shared'
)

& $cmake @configureArguments
if ($LASTEXITCODE -ne 0) { throw 'MNN Android CMake configuration failed.' }
& $cmake --build $buildDirectory --target MNN --parallel $ParallelJobs
if ($LASTEXITCODE -ne 0) { throw 'MNN Android compilation failed.' }
& $cmake --install $buildDirectory --prefix $buildDirectory
if ($LASTEXITCODE -ne 0) { throw 'MNN Android install step failed.' }

Write-Output "MNN $mnnTag ($actualCommit) installed under $buildDirectory for arm64-v8a."
