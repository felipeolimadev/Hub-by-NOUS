import java.util.Properties
import java.util.Locale

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

val mnnSourceRoot = providers.gradleProperty("mnnSourceRoot")
  .orElse(providers.environmentVariable("MNN_SOURCE_ROOT"))
  .orNull
  ?.let(::file)
val mnnInstallRoot = providers.gradleProperty("mnnInstallRoot")
  .orNull
  ?.let(::file)
  ?: mnnSourceRoot?.resolve("project/android/build_64_nous")
val mnnOpenClPackaged = providers.gradleProperty("mnnOpenClPackaged")
  .map(String::toBooleanStrict)
  .orElse(false)
  .get()
// Single opt-in switch for the blocking accelerator warm-up inside load(). It defaults to
// OFF because the warm-up runs under lifecycleMutex + generationMutex and can block the
// first Chat open for up to 45 s. Enable per build with -PmnnWarmUpEnabled=true.
val mnnWarmUpEnabled = providers.gradleProperty("mnnWarmUpEnabled")
  .map(String::toBooleanStrict)
  .orElse(false)
  .get()
// Runtime identity: true means the packaged libMNN.so was built with MNN_GPU_TIME_PROFILE=ON
// (the attribution runtime). The perf-matrix harness derives latency validity from this, so it
// must be kept honest: override with -PmnnGpuProfileRuntime=false only when packaging the
// non-profiled runtime from scripts/build-mnn-android-opencl.ps1 -GpuTimeProfile off.
val mnnGpuProfileRuntime = providers.gradleProperty("mnnGpuProfileRuntime")
  .map(String::toBooleanStrict)
  .orElse(true)
  .get()
if (mnnOpenClPackaged) {
  val openClCache = mnnInstallRoot?.resolve("CMakeCache.txt")
    ?: error("mnnInstallRoot is required when mnnOpenClPackaged=true")
  val cacheContents = openClCache.takeIf { it.isFile }?.readText()
    ?: error("MNN OpenCL CMakeCache.txt not found at $openClCache")
  check(Regex("(?m)^MNN_OPENCL:BOOL=ON$").containsMatchIn(cacheContents)) {
    "mnnOpenClPackaged=true requires an MNN build configured with MNN_OPENCL=ON"
  }
  val profiledRuntime = Regex("(?m)^MNN_GPU_TIME_PROFILE:BOOL=ON$").containsMatchIn(cacheContents)
  check(mnnGpuProfileRuntime || !profiledRuntime) {
    "mnnGpuProfileRuntime=false refuses a runtime built with MNN_GPU_TIME_PROFILE=ON " +
      "($openClCache). Build the perf runtime with scripts/build-mnn-android-opencl.ps1 " +
      "-GpuTimeProfile off or drop -PmnnGpuProfileRuntime=false."
  }
  if (mnnGpuProfileRuntime && !profiledRuntime) {
    logger.warn(
      "mnnGpuProfileRuntime defaults to true but $openClCache was built with " +
        "MNN_GPU_TIME_PROFILE=OFF. The perf matrix will treat latencies as INVALID; pass " +
        "-PmnnGpuProfileRuntime=false for the non-profiled runtime."
    )
  }
}
val mnnSdkRoot = providers.gradleProperty("androidSdkRoot")
  .orElse(providers.environmentVariable("ANDROID_SDK_ROOT"))
  .orElse(providers.environmentVariable("ANDROID_HOME"))
  .orElse(providers.provider {
    val localProperties = Properties().apply {
      rootProject.file("local.properties").inputStream().use { stream -> load(stream) }
    }
    localProperties.getProperty("sdk.dir") ?: error("Set androidSdkRoot or ANDROID_SDK_ROOT to stage libc++_shared.so")
  })

val nousCi = providers.environmentVariable("GITHUB_ACTIONS").orNull == "true"
val nousRun = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toLongOrNull()
val nousAttempt = providers.environmentVariable("GITHUB_RUN_ATTEMPT").orNull?.toLongOrNull()
val nousCode = if (nousCi) {
    require(nousRun != null && nousRun in 1L..2_099_999L && nousAttempt != null && nousAttempt in 1L..999L)
    (requireNotNull(nousRun) * 1000 + requireNotNull(nousAttempt)).toInt()
} else providers.gradleProperty("nousLocalVersionCode").orNull?.toInt() ?: 1
val nousName = if (nousCi) "1.0.0-ci.$nousRun.$nousAttempt" else "1.0"

android {
  namespace = "com.nous.hub"
  compileSdk = 37
  defaultConfig {
    applicationId = "com.nous.hub"
    minSdk = 29
    targetSdk = 37
    versionCode = nousCode
    versionName = nousName
    buildConfigField("boolean", "MNN_OPENCL_PACKAGED", mnnOpenClPackaged.toString())
    buildConfigField("boolean", "MNN_WARM_UP_ENABLED", mnnWarmUpEnabled.toString())
    buildConfigField("boolean", "MNN_GPU_PROFILE_RUNTIME", mnnGpuProfileRuntime.toString())
  }

  // Model weights are downloaded from Hugging Face at runtime into app-private storage.
  // No asset pack (Play Asset Delivery) and no model file is bundled with the APK/bundle.

  // Native runtime packaging. nous_onnx (ONNX Runtime + NeuroPilot plugin EP) is always built;
  // nous_mnn is added when a pinned MNN checkout/install is available (CMakeLists treats MNN as
  // optional so the ONNX runtime can be packaged without an MNN build).
  ndkVersion = "27.2.12479018"
  defaultConfig {
    ndk {
      abiFilters += "arm64-v8a"
    }
    externalNativeBuild {
      cmake {
        if (mnnSourceRoot != null && mnnInstallRoot != null) {
          arguments += listOf(
            "-DMNN_SOURCE_ROOT=${mnnSourceRoot.absolutePath.replace('\\', '/')}",
            "-DMNN_INSTALL_ROOT=${mnnInstallRoot.absolutePath.replace('\\', '/')}",
          )
        }
      }
    }
  }
  externalNativeBuild {
    cmake {
      path = file("src/main/cpp/CMakeLists.txt")
      version = "3.22.1"
    }
  }

  // Stage the shared C++ runtime that nous_onnx links against (plus libMNN.so when MNN is built).
  val nativeJniLibsDir = layout.buildDirectory.dir("generated/nativeJniLibs")
  // Resolve the NDK toolchain installed for this build host, not a Windows-only path.
  // The target ABI remains arm64-v8a regardless of the host architecture.
  val libcxxShared = providers.provider {
    val hostOs = System.getProperty("os.name").lowercase(Locale.ROOT)
    val hostPrefix = when {
      hostOs.startsWith("windows") -> "windows"
      hostOs.startsWith("linux") -> "linux"
      hostOs.startsWith("mac") || hostOs.startsWith("darwin") -> "darwin"
      else -> error("Unsupported Android NDK build host: $hostOs")
    }
    val hostArch = System.getProperty("os.arch").lowercase(Locale.ROOT)
    val preferredArch = when (hostArch) {
      "amd64", "x86_64" -> "x86_64"
      "aarch64", "arm64" -> "aarch64"
      else -> hostArch
    }
    val prebuilt = file(mnnSdkRoot.get()).resolve(
      "ndk/27.2.12479018/toolchains/llvm/prebuilt",
    )
    val runtimePath = "sysroot/usr/lib/aarch64-linux-android/libc++_shared.so"
    val candidates = prebuilt.listFiles().orEmpty()
      .filter { it.isDirectory && it.name.startsWith("$hostPrefix-") && it.resolve(runtimePath).isFile }
    val toolchain = candidates.singleOrNull { it.name == "$hostPrefix-$preferredArch" }
      ?: candidates.singleOrNull()
      ?: error("Expected an unambiguous $hostPrefix NDK 27.2.12479018 toolchain with $runtimePath under $prebuilt")
    toolchain.resolve(runtimePath)
  }
  val stageNativeRuntime by tasks.registering(Sync::class) {
    if (mnnSourceRoot != null && mnnInstallRoot != null) {
      from(mnnInstallRoot.resolve("lib")) {
        include("*.so")
      }
    }
    from(libcxxShared)
    into(nativeJniLibsDir.map { it.dir("arm64-v8a") })
  }
  sourceSets.getByName("main").jniLibs.srcDir(nativeJniLibsDir.get().asFile)
  tasks.named("preBuild").configure { dependsOn(stageNativeRuntime) }


  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = true
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }
}

kotlin {
  jvmToolchain(21)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Weather slice: snapshot + preferences serialization (pure Kotlin, unit-testable)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.play.services.auth)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // Navigation
  implementation(libs.androidx.navigation3.ui)
  implementation(libs.androidx.navigation3.runtime)
  implementation(libs.androidx.lifecycle.viewmodel.navigation3)

  // WorkManager — persistent, resumable model downloads
  implementation(libs.androidx.work.runtime.ktx)

  // ONNX Runtime. The AAR packages lib/arm64-v8a/libonnxruntime.so; the JNI bridge dlopen()s it
  // and registers the NeuroPilot plugin EP from app/src/main/jniLibs/arm64-v8a.
  implementation(libs.onnxruntime.android)
}

val nousSigningPath = providers.environmentVariable("NOUS_SIGNING_KEYSTORE_PATH").orNull
val nousSigningStorePassword = providers.environmentVariable("NOUS_SIGNING_STORE_PASSWORD").orNull
val nousSigningAlias = providers.environmentVariable("NOUS_SIGNING_KEY_ALIAS").orNull
val nousSigningKeyPassword = providers.environmentVariable("NOUS_SIGNING_KEY_PASSWORD").orNull
val nousSigningValues = listOf(nousSigningPath, nousSigningStorePassword, nousSigningAlias, nousSigningKeyPassword)
val nousSigningEnabled = nousSigningValues.all { !it.isNullOrBlank() }
val nousSigningRequired = providers.environmentVariable("GITHUB_ACTIONS").orNull == "true" || gradle.startParameter.taskNames.any { it.substringAfterLast(':').let { name -> name.startsWith("assemble") || name.startsWith("bundle") || name.startsWith("install") || name.startsWith("package") || name == "build" } }
require(!nousSigningRequired || nousSigningEnabled) { "NOUS unified signing credentials required for APK builds" }
require(!nousSigningEnabled || file(requireNotNull(nousSigningPath)).isFile) { "NOUS signing keystore missing" }
if (nousSigningEnabled) {
    android {
        signingConfigs.create("nousUnified") {
            storeFile = file(requireNotNull(nousSigningPath))
            storeType = "PKCS12"
            storePassword = nousSigningStorePassword
            keyAlias = nousSigningAlias
            keyPassword = nousSigningKeyPassword
        }
        buildTypes.getByName("debug").signingConfig = signingConfigs.getByName("nousUnified")
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("nousUnified")
    }
}
