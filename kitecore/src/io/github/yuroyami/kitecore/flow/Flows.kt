/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.flow

import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore

/**
 * Emits a value, then ignores new values until [window] has passed. For taps and other bursts.
 *
 * The first value passes at once. Values that arrive in the next [window] are dropped.
 * After the window, the next value passes and starts a new window.
 *
 * ### Example
 * ```kotlin
 * buttonClicks.throttleFirst(500.milliseconds).collect { submitOrder() }
 * // Taps at 0 ms, 100 ms and 700 ms submit twice: at 0 ms and at 700 ms.
 * ```
 *
 * ### Compared with `debounce` and `sample`
 * `debounce` waits for a quiet period and then emits the last value. `sample` emits the
 * latest value once per period. `throttleFirst` emits the first value at once.
 *
 * ### Watch out
 * - Dropped values are lost. After the window, the next new value passes, not the
 *   last dropped value.
 * - The window starts when the collector has finished with the emitted value. A slow
 *   collector makes the effective window longer.
 * - The timer of the window needs a free thread. When the upstream blocks the only thread,
 *   only the first value passes. The `sample` operator has the same limit.
 * - Java code cannot call it, because of its `Duration` parameter.
 *
 * @param window how long to drop values after each emitted value. Must be positive.
 * @throws IllegalArgumentException if [window] is zero or negative.
 */
public fun <T> Flow<T>.throttleFirst(window: Duration): Flow<T> {
    require(window > Duration.ZERO) { "window must be positive but was $window" }
    val upstream = this
    return flow {
        coroutineScope {
            val gate = MutableStateFlow(true)
            var timer: Job? = null
            upstream.collect { value ->
                if (gate.compareAndSet(expect = true, update = false)) {
                    emit(value)
                    // UNDISPATCHED: the window starts now, not after a dispatch.
                    timer = launch(start = CoroutineStart.UNDISPATCHED) {
                        delay(window)
                        gate.value = true
                    }
                }
            }
            timer?.cancel()
        }
    }
}

/**
 * Like [map][kotlinx.coroutines.flow.map], but runs up to [concurrency] calls of
 * [transform] at the same time. The output keeps the input order.
 *
 * ```kotlin
 * urls.asFlow()
 *     .mapAsync(concurrency = 4) { download(it) }
 *     .collect { save(it) }
 * // Four downloads run at a time. The files arrive in the order of urls.
 * ```
 *
 * ### Compared with `flatMapMerge`
 * `flatMapMerge` emits each result when it is ready, in any order. `mapAsync` keeps
 * the order, so one slow call holds back the results after it.
 *
 * ### How it runs
 * - `mapAsync` reads the next upstream value only when fewer than [concurrency] calls
 *   are waiting. So at most [concurrency] results are in memory, and `emit` in the upstream
 *   returns only when the next call can start.
 * - A failure in [transform] cancels the running calls, and the flow fails with that
 *   exception. A failure in the upstream fails the flow after the results of the earlier
 *   values, as with `map`.
 *
 * @param concurrency the largest number of calls that run at the same time. At least 1.
 * @throws IllegalArgumentException if [concurrency] is less than 1.
 * @see io.github.yuroyami.kitecore.coroutines.parallelMap
 */
@OptIn(DelicateCoroutinesApi::class) // For CoroutineStart.ATOMIC.
public fun <T, R> Flow<T>.mapAsync(concurrency: Int, transform: suspend (T) -> R): Flow<R> {
    require(concurrency >= 1) { "concurrency must be at least 1 but was $concurrency" }
    val upstream = this
    return flow {
        coroutineScope {
            val flowScope = this
            val semaphore = Semaphore(concurrency)
            val results = Channel<Deferred<R>>(capacity = concurrency)
            // ATOMIC starts the producer even when the collector is already cancelled. The upstream
            // can then release what it holds, for example the channel of consumeAsFlow.
            launch(start = CoroutineStart.ATOMIC) {
                try {
                    // The permit for a value is taken before the upstream makes the value.
                    semaphore.acquire()
                    upstream.collect { value ->
                        results.send(
                            async {
                                try {
                                    transform(value)
                                } catch (e: CancellationException) {
                                    // A timeout inside transform is a failure of this call, not a
                                    // cancellation of the flow: stop the running calls at once.
                                    ensureActive()
                                    flowScope.cancel(e)
                                    throw e
                                }
                            },
                        )
                        semaphore.acquire()
                    }
                    results.close()
                } catch (t: Throwable) {
                    results.close(t)
                    // The collector stopped, and then the cleanup of the upstream failed. Nobody
                    // reads the channel any more, so throw the failure here.
                    if (t !is CancellationException && !isActive) throw t
                    // Rethrow only the producer's own cancellation. A CancellationException from
                    // the upstream code is an upstream failure: the earlier results still arrive.
                    ensureActive()
                }
            }
            while (true) {
                val next = results.receiveCatching()
                if (next.isClosed) {
                    next.exceptionOrNull()?.let { throw it }
                    break
                }
                emit(next.getOrThrow().await())
                semaphore.release()
            }
        }
    }
}
