# Getting Started

Set up KiteCore in a Kotlin Multiplatform project and use its core APIs.

## Step 1: Add the dependency

Requirements:

| | Minimum |
| --- | --- |
| Kotlin, for iOS, macOS, JS and Wasm | 2.5.0 |
| Kotlin, for JVM and Android | 2.4 |
| JDK | 11 |
| Android | `minSdk` 21 |

KiteCore is a single artifact. Its only dependency is kotlinx-coroutines-core,
which it exposes transitively (`api`), so you do not need to declare coroutines
yourself.

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("io.github.yuroyami:kitecore:0.4.0")
        }
    }
}
```

With the [Kotlin Toolchain](https://kotlin-toolchain.org), add it to `module.yaml`:

```yaml
dependencies:
  - io.github.yuroyami:kitecore:0.4.0
```

Supported targets: Android (minSdk 21), `jvm`, `iosArm64`, `iosSimulatorArm64`,
`iosX64`, `macosArm64`, `js` (browser and Node), and `wasmJs` (browser and Node).

## Step 2: Move blocking work off the main thread

`ioDispatcher` resolves to the real `Dispatchers.IO` on JVM, Android, iOS, and
macOS. On the web targets it resolves to whatever you install, else to
`Dispatchers.Default`. On the web, the block still runs on the calling thread,
because no dispatcher can run Kotlin code in a Web Worker.

```kotlin
import io.github.yuroyami.kitecore.ioDispatcher
import kotlinx.coroutines.withContext

suspend fun loadConfig(path: String): Config =
    withContext(ioDispatcher) {
        parseConfig(readFileBlocking(path))
    }
```

See [IO dispatcher](io-dispatcher.md) for the limit on the web.

## Step 3: Report progress from a long operation

```kotlin
import io.github.yuroyami.kitecore.asyncWithProgress

val export = scope.asyncWithProgress {
    val fetch = slice(0.4f, "fetching")   // the first 40% of the bar
    val rows = fetchRows { done, total -> fetch.report(done, total) }
    val write = slice(0.6f, "writing")    // the last 60%, taken when the step starts
    writeRows(rows) { done, total -> write.report(done, total) }
}

val bar = launch {
    export.progress.collect { p ->
        // p.fraction: 0.0..1.0 or null, p.phase: "fetching" / "writing"
        updateProgressBar(p)
    }
}
val file = export.await()
bar.cancel()   // a StateFlow never ends, so its collector does not either
```

See [Progress futures](progress-future.md) for cancellation and adapter details.

## Step 4: Use the helpers

Three small packages hold the rest: `text` (a portable `String.format`),
`coroutines`, and `flow`. They are ordinary top-level functions and classes:
import what you use.

```kotlin
import io.github.yuroyami.kitecore.coroutines.retryWithBackoff
import io.github.yuroyami.kitecore.coroutines.runCatchingCancellable
import io.github.yuroyami.kitecore.text.format
import kotlin.time.Duration.Companion.milliseconds

val data = retryWithBackoff(times = 5, initialDelay = 200.milliseconds) {
    api.fetch()
}
val result = runCatchingCancellable { api.fetch() }   // cancellation still propagates
val label = "%.1f MiB".format(bytes / 1_048_576.0)    // "1.5 MiB" for 1_572_864 bytes
```

Each package has its own walkthrough page in the navigation.

## Where next

- [IO dispatcher](io-dispatcher.md): per-target behavior and the limit on the web.
- [Progress futures](progress-future.md): slices, phases, cancellation.
- [Weak references](weakref.md): platform semantics and the support flag.
- [Platform identity](platform.md): branching on the host platform.
- [String formatting](text.md), [Coroutines](coroutines.md), and [Flow](flow.md): the helper packages.
