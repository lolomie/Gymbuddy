pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("androidx.*")
                includeGroup("com.google.firebase")
                includeGroup("com.google.firebase.encoders")
                includeGroupByRegex("com\\.android.*")
                if (providers.gradleProperty("localAiRuntime").orNull == "true") {
                    includeGroupByRegex("com\\.google\\.ai\\.edge.*")
                }
                includeGroupByRegex("com\\.google\\.(android|testing).*")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "GymOS"

include(":app")

// Optional native inference runtime; default/offline builds do not resolve it.
if (providers.gradleProperty("localAiRuntime").orNull == "true") include(":localAiRuntime")
