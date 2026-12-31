pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "XMusic"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":composeApp")
include(":core:model")
include(":core:designsystem")
include(":core:network")
include(":core:script")
include(":core:source")
include(":core:player")
include(":feature:discover")
include(":feature:search")
include(":feature:player")
include(":feature:source")
include(":feature:mine")
include(":feature:settings")
include(":feature:sync")
include(":tools:playback-bench")
