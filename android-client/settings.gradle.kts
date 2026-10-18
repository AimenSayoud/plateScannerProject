// settings.gradle.kts
// Clean multi-module topology for Global Offline ALPR Android Client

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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "plateScanner-android"

// Core SDK Layer (Zero UI Dependencies)
include(":core-alpr-engine")
include(":core-model-manager")
include(":core-database")

// Feature UI Layer (Jetpack Compose)
include(":feature-scanner")
include(":feature-history")
include(":feature-settings")

// App Shell Root (Hilt Application)
include(":app")
