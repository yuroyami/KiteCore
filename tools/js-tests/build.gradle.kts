// Keep the Kotlin version equal to settings.kotlin.version in kitecore/module.yaml.
plugins { kotlin("multiplatform") version "2.5.0" }

val kitecore = rootDir.resolve("../../kitecore")

kotlin {
    explicitApi()
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }
    // Mocha stops a test after 2 s by default. The digit search tests take longer on JS.
    js { nodejs { testTask { useMocha { timeout = "60s" } } } }
    sourceSets {
        commonMain {
            kotlin.srcDir(kitecore.resolve("src"))
            dependencies { implementation(libs.kotlinx.coroutines.core) }
        }
        jsMain { kotlin.srcDir(kitecore.resolve("src@js")) }
        commonTest {
            kotlin.srcDir(kitecore.resolve("test"))
            dependencies {
                implementation(kotlin("test"))
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        jsTest { kotlin.srcDir(kitecore.resolve("test@js")) }
    }
}
