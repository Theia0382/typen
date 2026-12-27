pluginManagement {
    includeBuild("build-logic")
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

rootProject.name = "Typen"
include(":app")
include(":benchmark")
include(":core:document")
include(":core:formula")
include(":core:layout")
include(":core:rendering")
include(":core:storage")
include(":core:testing")
include(":core:typography")
include(":core:ui")
include(":platform:logging:android")
include(":platform:logging:api")
include(":source-gate")
