plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.ktor)
}

group = "com.restorationai"
version = "1.0.0"

application { mainClass = "com.restorationai.server.ApplicationKt" }

dependencies {
  implementation(project(":core"))
  implementation(libs.logback)
  implementation(libs.ktor.server.core)
  implementation(libs.ktor.server.netty)
  testImplementation(libs.ktor.server.test.host)
  testImplementation(libs.kotlin.test.junit)
}
