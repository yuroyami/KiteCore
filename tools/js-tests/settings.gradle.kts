// Runs the KiteCore tests on JS (Node and a browser) and on Wasm in Node. Kotlin Toolchain 0.14.1
// has no JS test task (issue #3), and its Wasm test task runs only in a browser.
// Remove this folder when `./kotlin test` covers both.
pluginManagement {
    repositories { mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { mavenCentral() }
    versionCatalogs { create("libs") { from(files("../../libs.versions.toml")) } }
}
rootProject.name = "kitecore-js-tests"
