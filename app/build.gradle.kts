plugins { id("com.android.application") }

android {
  compileSdk = 37
  namespace = "org.matrix.chromext"

  defaultConfig {
    applicationId = "org.matrix.chromext"
    minSdk = 26
    targetSdk = 35
    versionCode = 33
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
  implementation("androidx.annotation:annotation:1.9.1")
  implementation("org.luckypray:dexkit:2.3.1")
  compileOnly("io.github.libxposed:api:102.0.0")
  implementation("io.github.libxposed:service:102.0.0")
}
