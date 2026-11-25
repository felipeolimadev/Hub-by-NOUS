import java.util.Properties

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
if (mnnOpenClPackaged) {
  val openClCache = mnnInstallRoot?.resolve("CMakeCache.txt")
    ?: error("mnnInstallRoot is required when mnnOpenClPackaged=true")
  val cacheContents = openClCache.takeIf { it.isFile }?.readText()
    ?: error("MNN OpenCL CMakeCache.txt not found at $openClCache")
  check(Regex("(?m)^MNN_OPENCL:BOOL=ON$").containsMatchIn(cacheContents)) {
    "mnnOpenClPackaged=true requires an MNN build configured with MNN_OPENCL=ON"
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

android {
  namespace = "com.nous.hub"
  compileSdk = 37
  defaultConfig {
    applicationId = "com.nous.hub"
    minSdk = 29
    targetSdk = 37
    versionCode = 1
    versionName = "1.0"
    buildConfigField("boolean", "MNN_OPENCL_PACKAGED", mnnOpenClPackaged.toString())
  }

  assetPacks += listOf(":modelpack")

  if (mnnSourceRoot != null && mnnInstallRoot != null) {
    // Match the already-installed NDK used to build the pinned MNN runtime.
    ndkVersion = "27.2.12479018"
    defaultConfig {
      ndk {
        abiFilters += "arm64-v8a"
      }
      externalNativeBuild {
        cmake {
          arguments += listOf(
            "-DMNN_SOURCE_ROOT=${mnnSourceRoot.absolutePath.replace('\\', '/')}",
            "-DMNN_INSTALL_ROOT=${mnnInstallRoot.absolutePath.replace('\\', '/')}",
          )
        }
      }
    }
    externalNativeBuild {
      cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
      }
    }
    val mnnJniLibsDir = layout.buildDirectory.dir("generated/mnnJniLibs")
    val stageMnnRuntime by tasks.registering(Sync::class) {
      from(mnnInstallRoot.resolve("lib"))
      include("*.so")
      from(file(mnnSdkRoot.get()).resolve("ndk/27.2.12479018/toolchains/llvm/prebuilt/windows-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so"))
      into(mnnJniLibsDir.map { it.dir("arm64-v8a") })
    }
    sourceSets.getByName("main").jniLibs.srcDir(mnnJniLibsDir.get().asFile)
    tasks.named("preBuild").configure { dependsOn(stageMnnRuntime) }
  }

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
  implementation(libs.play.asset.delivery.ktx)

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
}
