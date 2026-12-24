// Keep the Kotlin version equal to settings.kotlin.version in kitecore/module.yaml.
plugins { kotlin("multiplatform") version "2.5.0" }

val kitecore = rootDir.resolve("../../kitecore")

kotlin {
    explicitApi()
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }
    // Mocha stops a test after 2 s by default. The digit search tests take longer on JS.
    // karma.config.d/timeout.js sets the same timeout for the browser run.
    js {
        nodejs {
            testTask {
                useMocha { timeout = "60s" }
                nodeJsArgs += "--expose-gc" // for WeakRefJsTest
            }
        }
        // The browser run covers the code paths that only run outside Node, for example in Platform.
        browser { testTask { useKarma { useChromeHeadless() } } }
    }
    // `./kotlin test -p wasmJs` runs the Wasm tests in a browser. This run adds Node.
    @OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)
    wasmJs { nodejs { testTask { nodeJsArgs += "--expose-gc" } } } // for WeakRefWasmTest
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
        wasmJsMain { kotlin.srcDir(kitecore.resolve("src@wasmJs")) }
        wasmJsTest { kotlin.srcDir(kitecore.resolve("test@wasmJs")) }
    }
}
