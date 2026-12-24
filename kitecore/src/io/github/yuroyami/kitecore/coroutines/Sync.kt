/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.coroutines

import kotlin.concurrent.Volatile
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Makes callers that ask for the same key at the same time share one run of the work.
 *
 * A flight is one run of the block for one key. The first caller for a key starts a
 * flight. Callers that arrive while it runs join it: they wait and get the same result
 * or the same failure. The name comes from Go's `singleflight` package.
 *
 * ### Example
 * ```kotlin
 * val tokenFlights = SingleFlight<String, Token>()
 *
 * suspend fun token(): Token =
 *     tokenFlights.run("session") { api.refreshToken() }
 *
 * // Three screens call token() at the same time. refreshToken()
 * // runs once, and all three get the same Token.
 * ```
 *
 * ### Compared with a cache
 * `SingleFlight` keeps nothing after a flight ends. The next call for the key starts
 * a new flight. To keep a value, put a cache in front of it, or use [suspendLazy]
 * for a single value.
 *
 * ### Threading
 * All members are safe to call from any coroutine and any thread.
 *
 * @param K the key type. Keys match by `equals`.
 * @param T the result type of the work.
 */
public class SingleFlight<K, T> {

    private class Flight<T> {
        val outcome = CompletableDeferred<Result<T>>()
    }

    private val mapLock = Mutex()
    private val flights = HashMap<K, Flight<T>>()

    // Called each time a caller joins a running flight. Tests use it to wait for every joiner.
    internal var onJoinForTest: (() -> Unit)? = null

    /**
     * Runs [block] for [key], or joins the flight that already runs for an equal key.
     *
     * The caller that starts the flight runs [block] in its own coroutine context.
     * A joining caller only waits. Every caller gets the same value, or the same
     * exception. In the debug mode of kotlinx.coroutines on the JVM, it can be a copy of the
     * exception that [block] threw. A timeout of a `withTimeout` inside [block] is such a
     * shared exception.
     *
     * **Cancellation.** When the caller that runs [block] is cancelled, the flight
     * stops. The joining callers do not get that cancellation: they start a new flight
     * instead. When [block] still completes, for example in `NonCancellable`, every
     * joining caller gets its value, and the cancelled caller gets its cancellation. When a
     * joining caller is cancelled, only its own wait stops. A cancelled flight always frees
     * its key.
     *
     * **Watch out.** [block] must not wait for its own flight. A call from a coroutine that
     * does not inherit the context of [block] is not detected and hangs: a coroutine of
     * another scope, or `runBlocking`. Two blocks that wait for each other also hang.
     * Start coroutines in [block] with `coroutineScope { }`. Otherwise a cancelled caller can
     * leave a value whose coroutines did not finish.
     *
     * @throws IllegalStateException if [block], or a coroutine that inherits its context,
     *   calls [run] with an equal key. That call would wait for itself forever.
     */
    public suspend fun run(key: K, block: suspend () -> T): T {
        while (true) {
            var owner = false
            val flight = mapLock.withLock {
                flights.getOrPut(key) {
                    owner = true
                    Flight()
                }
            }
            if (owner) return execute(key, flight, block)
            onJoinForTest?.invoke()
            check(!isInsideBlockOf(flight)) {
                "SingleFlight.run was called for key $key from inside its own block, so it would wait for itself forever."
            }
            val outcome = try {
                flight.outcome.await()
            } catch (cause: CancellationException) {
                currentCoroutineContext().ensureActive()
                // The executing caller was cancelled; race for a fresh execution.
                continue
            }
            return outcome.getOrThrow()
        }
    }

    private suspend fun execute(key: K, flight: Flight<T>, block: suspend () -> T): T {
        try {
            // runMarked throws away the value of a finished block when the caller was cancelled
            // in the meantime. The block did its work, so the value must still reach the joiners.
            var finished: Result<T>? = null
            val outcome = try {
                Result.success(runMarked(flight) { block().also { if (hasNoChildren()) finished = Result.success(it) } })
            } catch (cause: Throwable) {
                // Only for the cancellation of the caller. A coroutine that the block started can
                // also fail after the block returned, and that failure counts.
                val callerWasCancelled = cause is CancellationException && !currentCoroutineContext().isActive
                finished?.takeIf { callerWasCancelled } ?: Result.failure(cause)
            }
            // Release the key before resolving the flight, so a joiner that retries starts a fresh one.
            withContext(NonCancellable) {
                mapLock.withLock { flights.remove(key) }
            }
            // A failure of a cancelled executor is its cancellation, which joiners must not share.
            if (outcome.isFailure) currentCoroutineContext().ensureActive()
            flight.outcome.complete(outcome)
            // The joiners have the value now. A cancelled executor stops here, as after withContext.
            currentCoroutineContext().ensureActive()
            return outcome.getOrThrow()
        } finally {
            // No effect after complete; otherwise joiners retry instead of waiting forever.
            flight.outcome.cancel()
        }
    }

    /**
     * Stops `run { ... }` without a key, which would call the `run` of the standard library and
     * share nothing. Pass a key: `run(key) { ... }`.
     */
    @Deprecated("Pass a key: run(key) { ... }", level = DeprecationLevel.ERROR)
    public fun <R> run(block: SingleFlight<K, T>.() -> R): Nothing =
        throw UnsupportedOperationException("SingleFlight.run needs a key")

    /** Returns `true` while a flight runs for [key]. The flight can end right after this returns. */
    public suspend fun isInFlight(key: K): Boolean = mapLock.withLock { flights.containsKey(key) }

    /** Returns the number of keys with a running flight, for example for logs or tests. */
    public suspend fun inFlightKeyCount(): Int = mapLock.withLock { flights.size }
}

private object UninitializedValue

/**
 * `false` when the block started a coroutine in its own context that still runs. A cancellation of
 * the caller stops that coroutine too, so the work is not done and the value must not be kept.
 */
private suspend fun hasNoChildren(): Boolean = currentCoroutineContext().job.children.none()

/**
 * A lazy value whose initializer can suspend. Create one with [suspendLazy].
 *
 * The first [get] runs the initializer. Callers that call [get] at the same time
 * wait for that one run. After a success, [get] returns the value without suspending.
 * After a failure, each waiting caller runs the initializer again, one at a time.
 *
 * ### Compared with `lazy`
 * - The initializer is a suspend function, and [get] is a suspend function.
 * - A failure is not stored. The caller gets the exception, and the next [get] runs
 *   the initializer again. A caller that waited runs it too, as with `lazy`. Use
 *   [SingleFlight] when concurrent callers should share a failure.
 *
 * ### Threading
 * All members are safe to call from any coroutine and any thread. [isInitialized]
 * and [valueOrNull] never suspend.
 */
public class SuspendLazy<T> internal constructor(initializer: suspend () -> T) {

    private val lock = Mutex()
    private var initializer: (suspend () -> T)? = initializer

    @Volatile
    private var stored: Any? = UninitializedValue

    // The token of the initializer run that is active now. Each run has its own token, so a
    // coroutine that outlives a failed run can call get() again.
    @Volatile
    private var activeRun: Any? = null

    /** `true` after the initializer succeeded. */
    public val isInitialized: Boolean get() = stored !== UninitializedValue

    /**
     * Returns the value if the initializer already succeeded, else `null`. It never starts
     * the initializer.
     *
     * When [T] is nullable, a stored `null` looks the same as "not initialized".
     * Check [isInitialized] to tell them apart.
     */
    public fun valueOrNull(): T? {
        val value = stored
        @Suppress("UNCHECKED_CAST")
        return if (value === UninitializedValue) null else value as T
    }

    /**
     * Returns the value. The first call runs the initializer, in the coroutine context of
     * that caller.
     *
     * **Cancellation.** When the caller that runs the initializer is cancelled, the
     * initializer stops and the value stays uninitialized. The next [get] runs it again.
     * When the initializer still completes, for example in `NonCancellable`, the value is stored.
     * When a waiting caller is cancelled, only its own wait stops.
     *
     * @throws IllegalStateException if the initializer, or a coroutine that inherits its
     *   context, calls [get] on this instance. That call would wait for itself forever.
     */
    public suspend fun get(): T {
        val fast = stored
        @Suppress("UNCHECKED_CAST")
        if (fast !== UninitializedValue) return fast as T
        // A tail call, so get() needs no state machine and allocates nothing once the value exists.
        return initializeOrWait()
    }

    private fun store(value: Any?) {
        stored = value
        initializer = null
    }

    private suspend fun initializeOrWait(): T {
        val run = activeRun
        check(run == null || !isInsideBlockOf(run)) {
            "SuspendLazy.get() was called from inside its own initializer, so it would wait for itself forever."
        }
        lock.withLock {
            val seen = stored
            if (seen !== UninitializedValue) {
                @Suppress("UNCHECKED_CAST")
                return seen as T
            }
            val initialize = checkNotNull(initializer) { "initializer is absent before initialization" }
            val token = Any()
            activeRun = token
            var finished: Any? = UninitializedValue
            try {
                return runMarked(token) { initialize().also { if (hasNoChildren()) finished = it } }.also { store(it) }
            } catch (cause: CancellationException) {
                // runMarked throws away the value of a finished initializer when the caller was
                // cancelled in the meantime. Without this, the initializer would run twice.
                if (finished !== UninitializedValue && !currentCoroutineContext().isActive) store(finished)
                throw cause
            } finally {
                activeRun = null
            }
        }
    }
}

/**
 * Like [lazy], but the [initializer] can suspend. Read the value with [SuspendLazy.get].
 *
 * ### Example
 * ```kotlin
 * val database = suspendLazy { openDatabase("app.db") }
 *
 * suspend fun records(): List<Record> = database.get().queryAll()
 * // The first get() opens the database.
 * // Every later get() returns it at once.
 * ```
 *
 * ### Watch out
 * - A failure is not stored. The next [SuspendLazy.get] runs [initializer] again.
 * - [initializer] must not call [SuspendLazy.get] on the same instance. That call
 *   throws [IllegalStateException], because it would wait for itself forever.
 * - Such a call is not detected, and hangs, when it comes from a coroutine that does not
 *   inherit the context of [initializer]: a coroutine of another scope, or `runBlocking`.
 *   Two initializers that wait for each other also hang.
 * - Start coroutines in [initializer] with `coroutineScope { }`. Otherwise a cancelled caller
 *   can leave a value whose coroutines did not finish.
 *
 * @param initializer the code that makes the value. It runs again after each failure,
 *   and never again after the first success.
 */
public fun <T> suspendLazy(initializer: suspend () -> T): SuspendLazy<T> = SuspendLazy(initializer)

/**
 * Marks the coroutines that run a block: a flight of [SingleFlight], or the initializer of
 * [SuspendLazy]. Only coroutines that the block starts inherit it, and it needs no [kotlinx.coroutines.Job].
 */
private class RunningMarker(val token: Any, val outer: RunningMarker?) :
    AbstractCoroutineContextElement(RunningMarker) {
    companion object Key : CoroutineContext.Key<RunningMarker>
}

/** Returns `true` when the caller runs inside the block that [token] names, so a wait for it never ends. */
private suspend fun isInsideBlockOf(token: Any): Boolean {
    var marker = currentCoroutineContext()[RunningMarker]
    while (marker != null) {
        if (marker.token === token) return true
        marker = marker.outer
    }
    return false
}

/** Runs [block] with a [RunningMarker] for [token]. The dispatcher stays the same, so nothing is dispatched. */
private suspend fun <T> runMarked(token: Any, block: suspend () -> T): T {
    val outer = currentCoroutineContext()[RunningMarker]
    return withContext(RunningMarker(token, outer)) { block() }
}
