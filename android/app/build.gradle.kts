import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
  id("com.android.application")
  id("org.jetbrains.kotlin.plugin.compose")
}

// GitHub Actions passes the build number, so every published APK has a higher version.
val buildNumber = (findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1

// The release key comes from a GitHub secret. Every update must be signed with the same key,
// or Android refuses to install it over the old version.
val keystoreFile = System.getenv("LENS_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
val keystorePassword = System.getenv("LENS_KEYSTORE_PASSWORD") ?: ""

android {
  namespace = "io.github.hevebii.offlinelens"
  compileSdk { version = release(37) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "io.github.hevebii.offlinelens"
    minSdk = 29
    targetSdk = 36
    versionCode = buildNumber
    versionName = "1.0.$buildNumber"
  }

  signingConfigs {
    if (keystoreFile != null) {
      create("release") {
        storeFile = keystoreFile
        storePassword = keystorePassword
        keyAlias = "offlinelens"
        keyPassword = keystorePassword
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  packaging {
    jniLibs {
      pickFirsts.add("**/liblitertlm_jni.so")
      // Keep the AI runtime's native libraries uncompressed so they load straight from the APK.
      useLegacyPackaging = false
    }
  }
}

kotlin {
  compilerOptions {
    jvmTarget.set(JvmTarget.JVM_17)
    // The AI runtime is built with a newer Kotlin than this project's compiler.
    freeCompilerArgs.addAll("-Xskip-metadata-version-check")
  }
}

dependencies {
  implementation("com.google.ai.edge.litertlm:litertlm-android:0.20.1")

  implementation(platform("androidx.compose:compose-bom:2026.12.00"))
  implementation("androidx.compose.ui:ui")
  implementation("androidx.compose.ui:ui-graphics")
  implementation("androidx.compose.foundation:foundation")
  implementation("androidx.compose.material3:material3")
  implementation("androidx.activity:activity-compose:1.10.1")
  // A library pulls in an old Fragment version; the photo pickers need 1.3 or newer.
  implementation("androidx.fragment:fragment-ktx:1.8.9")
  implementation("androidx.core:core-ktx:1.15.0")
  implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
  implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
  implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
