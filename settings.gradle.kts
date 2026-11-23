pluginManagement {
    resolutionStrategy {
        eachPlugin {
            // The plugin marker for this version is not reliably cached offline; the implementation jar is.
            if (requested.id.id == "androidx.baselineprofile") {
                useModule("androidx.benchmark:benchmark-baseline-profile-gradle-plugin:${requested.version}")
            }
        }
    }
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io") {
            content {
                includeGroup("com.github.MetrolistGroup.innertubex")
                includeGroup("com.github.MetrolistGroup.quackjs")
            }
        }
    }
}

rootProject.name = "Riff"
include(":app")
include(":benchmark")

// Windows desktop feasibility module; Android modules keep their existing boundaries.
if (providers.gradleProperty("riffDesktop").orNull == "true") include(":desktop", ":desktop-data")

// Wi-Fi sync: the protocol the phone and the desktop app share (desktop decision D17).
include(":riff-sync")
