plugins {
  alias(libs.plugins.android.library)
}

android {
  namespace = "com.scenelens.app.data.litertlm"
  compileSdk = 37

  defaultConfig {
    minSdk = 26
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  implementation(project(":domain"))
  implementation(libs.litertlm.android)
  implementation(libs.kotlinx.coroutines.android)

  testImplementation(libs.junit)
}
