plugins { id("com.android.application") }

android {
  compileSdk = 37
  namespace = "org.matrix.chromext"

  defaultConfig {
    applicationId = "org.matrix.chromext"
    minSdk = 26
    targetSdk = 35
    versionCode = 38
    versionName = "4.2"
  }

  buildFeatures { buildConfig = true }

  buildTypes {
    release {
      isShrinkResources = false
      isMinifyEnabled = false
    }
  }

  androidResources {
    additionalParameters += listOf("--allow-reserved-package-id", "--package-id", "0x42")
  }

  compileOptions {
    isCoreLibraryDesugaringEnabled = true
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
  }

  lint {
    disable +=
        listOf(
            "Internationalization",
            "UnsafeIntentLaunch",
            "SetJavaScriptEnabled",
            "UnspecifiedRegisterReceiverFlag",
            "Usability:Icons",
        )
  }
}

dependencies {
  testImplementation("junit:junit:4.13.2")
  testImplementation("org.json:json:20240303")
  coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
  implementation("org.jsoup:jsoup:1.21.2")
  implementation("androidx.annotation:annotation:1.9.1")
  compileOnly("io.github.libxposed:api:102.0.0")
  implementation("io.github.libxposed:service:102.0.0")
}
