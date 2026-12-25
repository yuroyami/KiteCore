# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.4.0] - 2026-12-25

### Added

- The JVM jar holds the LICENSE and NOTICE files, in `META-INF/licenses/kitecore`.

### Changed

- KiteCore now depends on kotlinx.coroutines 1.12.0-rc01 instead of 1.11.0. The dependency is
  exported, so an app on an older version moves to 1.12.0-rc01 when it updates KiteCore.
- The build moves to the Kotlin Toolchain 0.15.0. The Wasm artifact is `kitecore-wasm-js` again, instead of
  `kitecore-wasmjs`. Gradle finds it through the module metadata. Only a direct dependency on
  `kitecore-wasmjs` must change.
- `mapState`, `combineStates` and `ProgressFuture.progress` run each collector through a
  `MutableStateFlow` of its own, which costs one coroutine for each collector. The transform now also
  runs for the values that a slow collector skips.
- `String.format` is about 10 KB smaller on JS. The slow fallback of the digit search was never used
  and is now part of the tests.
- On Wasm, `WeakRef` holds its object weakly, through the JavaScript `WeakRef`. Before, it held it
  strongly. `WeakRef.isWeakSupported` is `true` there, except in a runtime older than ES2021. Code
  that relied on the strong hold must keep its own reference.
- On the JVM and Android, `ioDispatcher` and `installIoDispatcher` are in the class `IoDispatcherKt`.
  Java code must use this name. Compiled code still finds the old classes.

### Fixed

- `suspendLazy` and `SingleFlight` keep a value that the block finished after its caller was
  cancelled. Before, the block ran again.
- `SuspendLazy.get()` no longer throws `IllegalStateException` in a coroutine that a failed run of
  the initializer left behind.
- `mapAsync` closes its upstream when the collector is cancelled before it starts, reports an
  exception from the cleanup of the upstream, and no longer reads one value too far
  ahead: `emit` in the upstream returns only when the next call can start.
- `combineStates` gives a slow collector the latest value instead of old ones.
- `onSubscription` works on `mapState`, `combineStates` and `ProgressFuture.progress`. Before, its
  action never ran.
- `report(done, total)` no longer shows 100% for an unfinished count with a total above 16 million.
- `String.format` checks the whole pattern before it uses an argument, as Java does. An invalid
  pattern no longer calls `toString()` of the arguments first.
- On JS, `String.format` with a very large precision is no longer slow.
- A library that was compiled against the JVM artifact no longer fails in an Android app with
  `NoClassDefFoundError: IoDispatcher_jvmKt`.
- `Platform.osVersion` names Bun and Deno instead of Node, and a global `process` that is `null` no
  longer makes `Platform.current` throw.

## [0.3.1] - 2026-12-06

### Changed

- `asyncWithProgress`: a label belongs to the whole bar now, not to one slice. A slice without
  a label keeps the label of the bar, so the bar no longer shows no label after a named slice.
- `Progress.toString()` shows 100% only for a fraction of exactly 1. A fraction such as
  0.999999 shows 99%.
- `retryWithBackoff` rejects an infinite `initialDelay` with an `IllegalArgumentException`.

### Fixed

- `mapAsync` delivers the results that came before a `CancellationException` of the upstream,
  for example a timeout. It now fails at once when a `transform` times out or throws.
- `throttleFirst` passes a value that arrives exactly at the end of a window.
- `mapState` on JS sees a change from 0.0 to -0.0, and stores the result for a NaN source.
- `String.format` throws `StringFormatException` for a floating precision too large to use,
  for example `%.2147483647f`.
- `Platform.current.deviceModel` on macOS no longer reads the simulator model variable.
- `LICENSE` no longer holds the license text of an unrelated project.
- The docs of `WeakRef` name the right JS values that are held strongly: strings, booleans and
  numbers other than `Long`.
- The docs of `format` say that a `Locale?` first argument is not stopped on the JVM and
  Android, and prints as the first value.
- The docs of `suspendLazy` say that after a failure each waiting caller runs the initializer
  again.
- The API reference links the kotlinx.coroutines types.

## [0.3.0] - 2026-12-04

### Added

- The POM of the `kitecore` artifact depends on `kitecore-jvm`, so a plain Maven project can
  depend on `kitecore` directly.

### Changed

- KiteCore now builds with the [Kotlin Toolchain](https://kotlin-toolchain.org) instead of
  Gradle. The public API and the coordinates `io.github.yuroyami:kitecore` stay the same.
- KiteCore now builds with Kotlin 2.5.0 instead of 2.4.10. A project that uses KiteCore on iOS,
  macOS, JS or Wasm needs Kotlin 2.5.0 or later, because a Kotlin 2.4 compiler cannot read
  libraries built with Kotlin 2.5. JVM and Android projects can stay on Kotlin 2.4. A JVM or
  Android project on Kotlin 2.3 must move to Kotlin 2.4 or later.
- The Wasm artifact is now `kitecore-wasmjs` instead of `kitecore-wasm-js`. Gradle finds it
  through the module metadata, so `implementation("io.github.yuroyami:kitecore:...")` keeps
  working. Only a direct dependency on `kitecore-wasm-js` must change.
- The Android classes are now Java 11 bytecode instead of Java 21 bytecode.
- The JS klib no longer sets `jsOutputName`. In a JS build, the output file of KiteCore is now
  `kotlin_io_github_yuroyami_kitecore.js` instead of a name that starts with `KiteCore-kitecore`.
- The Android AAR now holds the classes in `libs/kitecore-jvm.jar` instead of `classes.jar`.
  Android builds, R8 included, read both layouts.
- In the POM files, `kotlin-stdlib` now has the `runtime` scope instead of `compile`. This only
  matters for Maven builds.
- The Android artifact now also depends on `kotlin-stdlib-jdk7` and `kotlin-stdlib-jdk8`. These
  artifacts are empty since Kotlin 1.8, so the app size does not change.
- The javadoc jars are empty. The API reference is at
  [yuroyami.github.io/KiteCore/api](https://yuroyami.github.io/KiteCore/api/).
- The pages of the API reference moved from `api/kitecore/...` to `api/-kite-core/...`. The
  start page `api/` stays the same.
- On JS and Wasm, `ioDispatcher` no longer logs a console warning when no dispatcher is
  installed. The docs no longer suggest a Web Worker dispatcher, because no dispatcher can run
  Kotlin code in a Web Worker. On the web, `withContext(ioDispatcher)` runs the block on the
  calling thread.
- The docs of `parallelMap` and `parallelForEach` now say that the default `concurrency` starts
  one coroutine per element, so memory grows with the input. Pass a limit for large inputs.
- The docs of `mapAsync` now say that a failure in the upstream fails the flow after the results
  of the earlier values, as with `map`. Only a failure in `transform` cancels the running calls.
- The docs of `String.format` now name `java.util.Formatter` of JDK 21 and later as the
  reference. On older JDKs and on Android, the formatter of the platform can differ in the last
  digits of rare floating-point values.
- The docs now name the targets that run the tests and the targets that are only compiled.
- The docs of `PlatformFamily` now say that new entries can be added in a minor release, so a
  `when` on it needs an `else` branch. `OTHER` now means a platform that has no entry of its own.
- On the JVM and Android, `pattern.format(locale, ...)` in a file that imports KiteCore's
  `format` no longer compiles. Before, the call treated the `Locale` as the first value. For a
  locale, call `java.lang.String.format(locale, pattern, ...)`.
- `SingleFlight.run { ... }` without a key no longer compiles. Before, it called the `run` of the
  standard library and shared nothing.
- `String.format` with `%e`, `%f` and `%g` is much faster. It computes the shortest decimal of a
  double with 64-bit integer arithmetic (the Schubfach method) instead of parsing up to 16
  strings. On the JVM, `%.2f` now takes about as long as `java.util.Formatter`, and `%e` and `%g`
  take up to twice as long. Before, they took 6 to 14 times as long. The output is unchanged.
- `mapState` and `combineStates` store the result until a source changes. A read without a
  change, and the other collectors of one change, no longer run the transform again. The
  transform must depend only on the source values.
- `SuspendLazy.get()` no longer allocates after the value exists.
- On JS, a `WeakRef` of a string or a number no longer throws and catches a `TypeError` inside.
- The docs of `mapState` and `combineStates` now say that the result is KiteCore's own
  `StateFlow` class, tested with kotlinx-coroutines 1.11.0.

### Fixed

- `parallelMap` and `parallelForEach` now fail with the `TimeoutCancellationException` of a
  `withTimeout` inside the block. Before, the call could hang, return a list with `null` in it,
  or skip elements and return normally.
- `SingleFlight.run` and `SuspendLazy.get` no longer reject a call from a child coroutine of the
  caller that is not inside the block. Such a call now waits for the result. A real call from
  inside the block now fails with `IllegalStateException` also without a `Job` in the context
  and inside `withContext(NonCancellable)`. Before, these calls waited forever.
- A late report from another thread can no longer leave the bar of a finished
  `asyncWithProgress` below 100%.
- When `ProgressFuture.await()` returns a result of `asyncWithProgress`, the bar is at `1f`.
  Before, on a target with threads, `await()` could return a moment before the bar was full.
- `String.format` now prints the same digits as `java.util.Formatter` for every power of two
  with `%e`, `%f` and `%g`. Before, 46 powers of two got one more digit and differed in the last
  digits.
- `Progress.toString()` now prints `Progress(53%)` for a fraction of `0.53f`. Before, a rounding
  error of the product cut some fractions to one percent less.
- On Node, `Platform.current` now reports the Node version and `process.platform` with
  `process.arch`, for example `Node v26.11.0 (darwin arm64)`, as the docs say. Before, it
  reported the values of the global `navigator` object that Node defines since version 21.

## [0.2.0] - 2026-09-29

KiteCore now keeps only the APIs that fill a real gap in `commonMain`. This is
a breaking change. Every kept API has the same signature as in 0.1.0, except
`ProgressFuture` and `ProgressScope` (see Changed).

### Removed

- `WebWorker`, `WebWorkerException`, and `runInWorker` on js and wasmJs.
- The `collections`, `encoding`, `math`, `random`, `structures`, `time`, and
  `util` packages.
- From `text`: everything except `format` and `StringFormatException`.
- From `coroutines`: everything except `retryWithBackoff`,
  `runCatchingCancellable`, `parallelMap`, `parallelForEach`, `SingleFlight`,
  and `suspendLazy`.
- From `flow`: everything except `throttleFirst`, `mapAsync`, `mapState`, and
  `combineStates`.

### Changed

- `ProgressFuture` is now a class that holds the operation as `deferred`,
  instead of extending `Deferred`. kotlinx-coroutines does not support
  inheriting `Deferred`. `await()` and `cancel()` work as before.
- `ProgressScope` is a sealed interface.
- Progress reports have no effect after the operation finishes, fails, or is
  cancelled. A late report from another thread can no longer move a finished bar.
- `runCatchingCancellable` and `retryWithBackoff` treat only the caller's own
  cancellation as cancellation. A `CancellationException` from inside the
  block, such as the timeout of a `withTimeout`, is now captured or retried.
  Before, it was rethrown and silently stopped the calling coroutine.
- `SingleFlight` shares a timeout inside the block with the joining callers,
  like any other failure. Before, the joining callers ran the block again.
- `parallelMap` and `parallelForEach` run a fixed pool of `concurrency`
  workers when the input is larger than `concurrency`, instead of starting one
  coroutine per element.
- `String.format` of very large and very small doubles is roughly 30 to 280
  times faster, depending on the target. The output is unchanged.
- `Platform.toString()` leaves out empty parts.
- The web fallback warning of `ioDispatcher` no longer points to `WebWorker`.

### Fixed

- `SingleFlight.run` and `SuspendLazy.get` waited forever when called again
  from inside their own block. They now fail with `IllegalStateException`.
- `Progress(-0f)` was equal to `Progress(0f)` but had a different hash code.
- On the iOS simulator, `Platform.current.deviceModel` was the CPU of the host
  (`arm64`). It is now the simulated device.
- On Apple targets, the device model lookup now handles an empty system value
  safely.
- On the JVM, a security manager that denies property reads no longer makes
  `Platform.current` fail.

### Migration

Most removed APIs have a direct replacement in the Kotlin standard library
(2.2 or later), in kotlinx-coroutines, or in a kept KiteCore API.

| Removed | Use instead |
| --- | --- |
| `toBase64`, `decodeBase64`, `toBase64Url`, `decodeBase64Url` | `kotlin.io.encoding.Base64`. For the unpadded URL-safe form, use `Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)`. |
| `toHex`, `decodeHex` | `toHexString()` and `hexToByteArray()` |
| `Flow.chunked(size)` | `chunked(size)` from kotlinx-coroutines. The two had the same signature, so a file that imported both packages did not compile. |
| `timeoutBetweenEmissions` | `Flow.timeout` |
| `flowFromSuspend` | `(suspend () -> T).asFlow()` |
| `firstOrDefault`, `lastOrDefault` | `firstOrNull() ?: default`, `lastOrNull() ?: default` |
| `Flow.mapIndexed`, `filterIndexed`, `onEachIndexed` | `withIndex()` |
| `startWith` | `onStart { emit(value) }` |
| `retry`, `retryForever` | `retryWithBackoff` with `factor = 1.0`. For `retryForever`, pass `times = Int.MAX_VALUE`. |
| `formatDecimals`, `formatGrouped`, `formatPercent` | `"%.2f".format(x)`, `"%,d".format(n)`, `"%.0f%%".format(x * 100)` |
| `formatHms` | `Duration.toString()` |
| `nextAlphanumeric` and the other random string helpers | `Uuid.random()` for identifiers |
| `tryOrNull`, `tryOrDefault` | `runCatching { }.getOrNull()` and `getOrDefault(...)` |
| `Counter`, `frequencies`, `countBy` | `groupingBy { }.eachCount()` |
| `ProgressFuture` used as a `Deferred` | `future.await()` and `future.cancel()` still work. For `awaitAll`, `select`, and other `Deferred` APIs, use `future.deferred`. |

`format` rounds the way the JVM formatter does. For example,
`"%.2f".format(1.005)` gives `1.01`, where `1.005.formatDecimals(2)` gave `1.00`.

## [0.1.0] - 2026-07-24

### Added

- Pure-common JVM-style string formatting through both
  `String.format(format, vararg args)` and `formatString.format(vararg args)`,
  including indexed arguments, flags, width, precision, numeric conversions,
  and deterministic ROOT-like punctuation without `expect`/`actual`.
- `ioDispatcher`: one IO dispatcher on every target. Resolves to `Dispatchers.IO`
  on JVM, Android, iOS, and macOS (public on Kotlin/Native since coroutines 1.7).
  On the web targets it resolves to the dispatcher installed via
  `installIoDispatcher(...)`, falling back to `Dispatchers.Default` with a
  one-time console warning.
- `WebWorker` and `runInWorker` on `js` and `wasmJs`: inline Blob-URL Web
  Worker offload. Protocol v2 uses request/reply correlation ids. A reply to a
  cancelled call is dropped rather than delivered to the next caller. Worker
  script load failures fail immediately instead of hanging. `close()` fails an
  in-flight call with `WebWorkerException`. Results are normalized so an
  `undefined` job result round-trips as `"undefined"` on both targets. Blob
  object URLs are revoked after Worker construction.
- `Platform.current`: platform identity (`name`, `osVersion`, `deviceModel`,
  `family`) resolved per target. Device models come from `sysctlbyname` on
  Apple. OS fields are populated on every target.
- Targets: `android`, `jvm`, `iosArm64`, `iosSimulatorArm64`, `iosX64`,
  `macosArm64`, `js(browser, nodejs)`, `wasmJs(browser, nodejs)`.
  `macosX64` is absent (deprecated for removal in Kotlin 2.4).
- Explicit API mode and a committed ABI dump guard the public surface.
- `WeakRef<T>`: weak references across targets. Backed by
  `java.lang.ref.WeakReference` on JVM and Android,
  `kotlin.native.ref.WeakReference` on Apple, and the ES2021 `WeakRef` global on
  JS. JS primitives are not valid `WeakRef` targets and fall back to a strong
  hold. Wasm has no weak primitive and always uses a strong-hold fallback.
  `WeakRef.isWeakSupported` reports whether the target holds weakly.
- Extension packages: 505 public utilities in ten common-code packages under
  `io.github.yuroyami.kitecore.*`, each with tests on every target.
  `text` (case conversion, truncation, masking, safe parsing), `collections`
  (positional access, list surgery, grouping, statistics), `flow` (throttling,
  windowing, bounded-concurrency mapping, backoff retry, high-arity combine,
  derived StateFlow views), `coroutines` (retry, cancellation-safe runCatching,
  racing, parallel collection operations, KeyedMutex, SingleFlight, Debouncer,
  Throttler, suspendLazy), `math` (decimal rounding and locale-free formatting,
  byte-size formatting, interpolation, integer math, bit flags), `encoding`
  (hex, base64, CRC32, FNV-1a, endian-explicit binary reads and writes),
  `structures` (LruCache, TtlCache, RingBuffer, Counter, ObjectPool, TypedMap,
  memoize), `time` (Stopwatch, Deadline, RateLimiter, duration formatting,
  polling helpers), `random` (string generation, Gaussian sampling, weighted
  choice), and `util` (conditional scope functions, Result composition,
  multi-resource use, weakLazy).
- `ProgressFuture<T>`, `asyncWithProgress { }`, and `Progress`: progress-reporting
  futures in commonMain. `ProgressFuture` delegates to `Deferred` and adds a
  conflated `StateFlow<Progress>` carrying a fraction, a sticky phase label,
  and indeterminate support. `slice(weight)` carves sequential sub-windows for
  multi-stage jobs. `report(done, total)` covers counter-style parallel work.
  Success completes progress to 100%. Failure and cancellation freeze it.
  Throttling, monotonic bars, and ETA are left to `Flow` operators at the
  consumer.

### Removed

- iOS framework binaries are no longer produced by the default build. Maven
  consumers compile against klibs; an XCFramework distribution channel is a
  separate future feature.

### Known gaps

- Node runs skip the `WebWorker` tests: Node has no Web `Worker` global, and
  `worker_threads` is a different API (future feature, not a test shim).
- Android host tests run `commonTest` against JVM stub values of
  `android.os.Build` (fields read as null/0 off-device); device-true values are
  exercised on real Android only.
