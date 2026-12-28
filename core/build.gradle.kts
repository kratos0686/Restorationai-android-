import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin shared by every target: the Android app (:app), desktop, web, iOS and the server.
// Keep it free of Android or platform APIs so it compiles everywhere.
plugins {
  alias(libs.plugins.kotlin.multiplatform)
  alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
  iosArm64()
  iosSimulatorArm64()
  jvm()
  js { browser() }
  @OptIn(ExperimentalWasmDsl::class)
  wasmJs { browser() }
  android {
    namespace = "com.restorationai.core"
    compileSdk = 36
    minSdk = 24 // same as :app, which depends on this module
    compilerOptions { jvmTarget = JvmTarget.JVM_11 }
    withHostTest {}
  }
  sourceSets {
    commonTest.dependencies { implementation(libs.kotlin.test) }
  }
}
