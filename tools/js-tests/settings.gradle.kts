// Runs the KiteCore tests on JS (Node and a browser) and on Wasm in Node. Kotlin Toolchain 0.15.0
// has no JS test task (issue #3), and its Wasm test task runs only in a browser.
// Remove this folder when `./kotlin test` covers both.
pluginManagement {
    repositories {
        // Google's official mirror comes first, because Maven Central limits the request rate (issue #66).
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
    }
    versionCatalogs { create("libs") { from(files("../../libs.versions.toml")) } }
}
rootProject.name = "kitecore-js-tests"
