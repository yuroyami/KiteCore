# KiteCore

Runtime utilities for Kotlin Multiplatform. One dependency (kotlinx-coroutines),
six platforms: Android, JVM, iOS, macOS, JS, and Wasm.

## What you get

| API | What it does |
| --- | --- |
| [`ioDispatcher`](io-dispatcher.md) | `Dispatchers.IO` under one name in common code. On the web, the block runs on the calling thread. |
| [`asyncWithProgress { }`](progress-future.md) | `async`, plus a `StateFlow` of live progress |
| [`WeakRef<T>`](weakref.md) | weak reference usable from common code |
| [`Platform.current`](platform.md) | OS name, version, device model, family |
| [`String.format`](text.md) | JVM-style string formatting in common code |
| [Coroutine helpers](coroutines.md) | `retryWithBackoff`, `runCatchingCancellable`, `parallelMap`, `SingleFlight`, `suspendLazy` |
| [Flow helpers](flow.md) | `throttleFirst`, `mapAsync`, `mapState`, `combineStates` |

## Install

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("io.github.yuroyami:kitecore:0.4.0")
        }
    }
}
```

## Thirty seconds of flavor

```kotlin
// Blocking work off the main thread, on the targets that have threads:
val bytes = withContext(ioDispatcher) { readFileBlocking(path) }

// A future that reports progress:
val job = scope.asyncWithProgress {
    repeat(100) { i ->
        delay(10)
        report(done = i + 1L, total = 100)
    }
    "finished"
}
val bar = launch { job.progress.collect { println(it) } }
job.await()
bar.cancel()   // a StateFlow never ends, so its collector does not either

// Who am I?
println(Platform.current)   // "iOS 17.5 (iPhone15,3)"

// String.format in common code:
val load = "%.1f%%".format(82.75)   // "82.8%"
```

Start with [Getting Started](getting-started.md), or jump straight to the
feature you need from the navigation.

## Status

Pre-1.0. The public surface is guarded by explicit API mode and committed ABI
dumps for the JVM and for klibs. The tests run on the JVM, Android (host tests), macOS,
the iOS simulator, and Wasm and JS in Node and a browser. `iosArm64` and `iosX64` are
compiled, not tested.

## License

Apache-2.0. See [NOTICE](https://github.com/yuroyami/KiteCore/blob/main/NOTICE).
