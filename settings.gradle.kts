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
        google()
        mavenCentral()
        // KOMORAN (Korean morphological analyser, Apache-2.0) is published on JitPack only.
        maven("https://jitpack.io") {
            content { includeGroupByRegex("com\\.github\\.(shin285|shineware)") }
        }
    }
}
rootProject.name = "SnapText"
include(":app")
