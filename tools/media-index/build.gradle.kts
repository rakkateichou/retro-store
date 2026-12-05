// Milou r: builds the store's media index from the LaunchBox Games Database (BuildMediaIndex.kt), weekly in
// .github/workflows/media-index.yml. A standalone build, so the app's build (upstream's settings, AGP) is untouched.
//
// The keys catalog titles are matched by, and the index's file format, are the app's own code (core/media and
// PlatformCatalog.kt), compiled here from the app's sources: the app and the index can't normalise differently.
// Those files may use nothing but the JDK, Kotlin and Gson (the app's MediaIndexSourcesTest checks it).
//
//   ./gradlew -p tools/media-index test
//   ./gradlew -p tools/media-index run --args="<Metadata.zip or Metadata.xml> <out dir> <overrides.json>"
plugins {
    kotlin("jvm") version "2.3.20"
    application
}

val appSources = tasks.register<Sync>("appSources") {
    from("../../app/src/main/java") {
        include("com/santiifm/milou/core/media/**")
        include("com/santiifm/milou/core/platform/PlatformCatalog.kt")
    }
    into(layout.buildDirectory.dir("app-sources"))
}

kotlin {
    sourceSets.named("main") { kotlin.srcDir(appSources) }
}

dependencies {
    implementation("com.google.code.gson:gson:2.13.2") // the app's version (gradle/libs.versions.toml)
    testImplementation("junit:junit:4.13.2")
}

application {
    mainClass.set("com.santiifm.milou.tools.mediaindex.BuildMediaIndexKt")
    // Metadata.xml is about 530 MB; the platforms kept, with their images, need well under 1 GB.
    applicationDefaultJvmArgs = listOf("-Xmx3g")
}

tasks.test {
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
