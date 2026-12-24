import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsBinaryMode
import org.jetbrains.kotlin.gradle.targets.js.ir.JsIrBinary
import org.jetbrains.kotlin.gradle.targets.js.testing.KotlinJsTest
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnPlugin
import org.jetbrains.kotlin.gradle.targets.js.yarn.YarnRootExtension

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

// `gradle -p tools/js-tests jsNodeTest wasmJsNodeTest -Poptimized` tests the code that the optimizer
// of the compiler made, which is what users ship. The normal run tests the development code.
if (providers.gradleProperty("optimized").isPresent) {
    listOf(kotlin.js(), kotlin.wasmJs()).forEach { target ->
        val optimized = target.compilations["test"].binaries.withType<JsIrBinary>()
            .single { it.mode == KotlinJsBinaryMode.PRODUCTION }
        tasks.named<KotlinJsTest>("${target.name}NodeTest") {
            dependsOn(optimized.linkSyncTask)
            inputFileProperty.set(optimized.mainFileSyncPath)
        }
    }
}

// Mocha and webpack ask for versions with known advisories. Only the tests use these packages.
// After a change here, delete tools/js-tests/build/js and run kotlinUpgradeYarnLock. With the old folder,
// Gradle does not see the change and writes the old versions into yarn.lock.
plugins.withType<YarnPlugin> {
    the<YarnRootExtension>().apply {
        resolution("serialize-javascript", "7.1.6")
        resolution("diff", "8.0.4")
    }
}
