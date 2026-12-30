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
                if (providers.gradleProperty("localAiRuntime").orNull == "true" || providers.gradleProperty("compactModelPilot").orNull == "true") {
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

// Standalone debug-only synthetic model lab; excluded unless explicitly requested.
if (providers.gradleProperty("compactModelPilot").orNull == "true") include(":compactPilot")
