// Runs the KiteCore tests on JS. Kotlin Toolchain 0.14.1 has no JS test task (issue #3).
// Remove this folder when `./kotlin test -p js` works.
pluginManagement {
    repositories { mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositories { mavenCentral() }
    versionCatalogs { create("libs") { from(files("../../libs.versions.toml")) } }
}
rootProject.name = "kitecore-js-tests"
