import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.compose.multiplatform)
  alias(libs.plugins.kotlin.compose)
}

dependencies {
  implementation(project(":shared"))
  // Native Skiko rendering for the OS doing the build; without it :desktopApp:run can't open a window.
  implementation(compose.desktop.currentOs)
  implementation(libs.cmp.ui)
  implementation(libs.kotlinx.coroutines.swing)
}

compose.desktop {
  application {
    mainClass = "com.restorationai.desktop.MainKt"
    nativeDistributions {
      targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
      packageName = "RestorationAI"
      packageVersion = "1.0.0"
    }
  }
}
