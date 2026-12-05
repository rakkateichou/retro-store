// Milou r: the store's media index builder, a build of its own. The app's settings.gradle.kts (upstream's) doesn't
// include it: run it with the app's wrapper, ./gradlew -p tools/media-index test|run. See build.gradle.kts.
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "media-index"
