pluginManagement {
  repositories {
    google {
      content {
        includeGroupByRegex("com\\.android.*")
        includeGroupByRegex("com\\.google.*")
        includeGroupByRegex("androidx.*")
      }
    }
    mavenCentral()
    gradlePluginPortal()
  }
}

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  // No FAIL_ON_PROJECT_REPOS: Kotlin/JS and Wasm add their own Node.js/Yarn/Binaryen download repositories
  // on the root project. Modules still declare no repositories of their own and use the ones below.
  repositories {
    google()
    mavenCentral()
  }
}

rootProject.name = "RestorationAI"

include(":app") // Android field app

// Kotlin Multiplatform: shared logic and UI for desktop, web, iOS and the server.
include(":core") // pure Kotlin shared by every target, :app included
include(":shared") // Compose Multiplatform UI
include(":desktopApp")
include(":webApp")
include(":server")
