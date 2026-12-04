# IO dispatcher

`ioDispatcher` is a top-level `CoroutineDispatcher` for blocking and IO-bound work in shared code. On targets with real threads it resolves to `Dispatchers.IO`. On the web it resolves to a dispatcher that you install, else to `Dispatchers.Default`. On the web, the block always runs on the calling thread.

```kotlin
import io.github.yuroyami.kitecore.ioDispatcher
```

## Know what it resolves to

| Target | `ioDispatcher` resolves to |
|---|---|
| JVM | `Dispatchers.IO` |
| Android | `Dispatchers.IO` |
| iOS, macOS | `Dispatchers.IO` (elastic up to 64 threads on Kotlin/Native) |
| js | the dispatcher passed to `installIoDispatcher`, otherwise `Dispatchers.Default` |
| wasmJs | the dispatcher passed to `installIoDispatcher`, otherwise `Dispatchers.Default` |

## Move blocking work off the caller

Use it exactly like `Dispatchers.IO` in a `withContext` block:

```kotlin
import io.github.yuroyami.kitecore.ioDispatcher
import kotlinx.coroutines.withContext

suspend fun readSettings(path: String): Settings = withContext(ioDispatcher) {
    val bytes = readFileBytes(path)  // blocking call, off the caller's thread
    parseSettings(bytes)
}
```

On JVM, Android, and Apple targets the block runs on an IO pool thread. On js and wasmJs it runs on the calling thread.

## Know the limit on the web

On JS and Wasm, no dispatcher can run Kotlin code off the main thread, because a Web Worker has its own memory. There, `withContext(ioDispatcher)` runs the block on the calling thread, so blocking or CPU-heavy work still freezes the page. For heavy work on the web, run a separate Worker script and exchange messages with it.

## Install a dispatcher on web

`installIoDispatcher` sets the dispatcher that `ioDispatcher` resolves to on js and wasmJs. It cannot move work off the main thread. Use it for a dispatcher on the same thread with another policy, for example a test dispatcher:

```kotlin
import io.github.yuroyami.kitecore.installIoDispatcher

fun main() {
    installIoDispatcher(myDispatcher)
    startApp()
}
```

Rules:

- Call it once at startup, before the first read of `ioDispatcher`.
- A later call replaces the previously installed dispatcher.
- On JVM, Android, and Apple targets the call is a no-op, because `ioDispatcher` is already backed by a real thread pool. It is safe to call unconditionally from common code.

## Understand the fallback

If nothing was installed on js or wasmJs, `ioDispatcher` returns `Dispatchers.Default`, the single-threaded JS event loop. Coroutines still run, suspend, and resume correctly. Long computations still freeze the UI, as described above.

Installing a dispatcher after the first read still works: the next read resolves to it.
