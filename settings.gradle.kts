rootProject.name = "ICEC"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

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
                includeGroup("org.chromium.net")
            }
        }
        mavenCentral()
    }
}

include(":composeApp")
include(":core:designsystem")
include(":core:navigation")
include(":feature:gallery")
include(":feature:editor")
include(":feature:result")
include(":platform:media")
include(":androidApp")
include(":platform:face-detection")
