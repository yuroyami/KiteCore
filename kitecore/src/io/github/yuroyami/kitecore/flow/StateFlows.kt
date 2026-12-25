/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.flow

import kotlin.concurrent.Volatile
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Like [map][kotlinx.coroutines.flow.map] for a [StateFlow], but the result is still a
 * `StateFlow`, and no `CoroutineScope` is needed.
 *
 * ### Example
 * ```kotlin
 * val items = MutableStateFlow(listOf(Item(price = 3), Item(price = 4)))
 * val total: StateFlow<Int> = items.mapState { it.sumOf { item -> item.price } }
 * total.value   // 7
 * ```
 *
 * ### Compared with `map` and `stateIn`
 * `map` returns a plain `Flow`, which has no `value`. `map(...).stateIn(scope, ...)`
 * needs a scope and starts a coroutine. `mapState` computes the value when you read
 * it, so it needs neither and is never out of date.
 *
 * ### Watch out
 * - [transform] must depend only on the source value. The result is stored until the
 *   source changes. Keep [transform] fast, and free of side effects.
 * - Collectors get a new value only when the result changes by `equals`. As with every
 *   `StateFlow`, a slow collector skips the values in between and gets the latest one.
 *   [transform] still runs for the values that it skips.
 * - Nothing runs until something collects. Then each collector runs its own copy of the
 *   pipeline in one child coroutine, which ends with the collector. When many collectors share a
 *   derived value, use `map(...).stateIn(scope, SharingStarted.WhileSubscribed(5_000), initial)`.
 * - The result is KiteCore's own `StateFlow` class. It is tested with kotlinx-coroutines 1.12.0-rc01.
 *
 * @see combineStates
 */
public fun <T, R> StateFlow<T>.mapState(transform: (T) -> R): StateFlow<R> {
    val source = this
    @Suppress("UNCHECKED_CAST")
    return DerivedStateFlow(
        sources = arrayOf(source),
        transform = { inputs -> transform(inputs[0] as T) },
        pipeline = { derived -> source.map { derived.outputFor(arrayOf(it)) } },
    )
}

/**
 * Like [combine][kotlinx.coroutines.flow.combine] for two [StateFlow]s, but the result is
 * a `StateFlow`, and no `CoroutineScope` is needed.
 *
 * ```kotlin
 * val canPay: StateFlow<Boolean> =
 *     combineStates(total, balance) { t, b -> b >= t }
 * ```
 *
 * The rules are the same as for [mapState]: [transform] must depend only on the source
 * values, and the result is stored until a source changes. Each collector runs its own copy
 * of the pipeline in child coroutines: one, and one more for each source.
 * When many collectors share a derived value, use
 * `combine(...).stateIn(scope, SharingStarted.WhileSubscribed(5_000), initial)`. There are
 * overloads for three and four sources.
 *
 * On several threads, a collector can see a new value of one source together with an old value
 * of another, as with [combine][kotlinx.coroutines.flow.combine]. When both values come from
 * the same source, make them in one [mapState].
 *
 * The result is KiteCore's own `StateFlow` class. It is tested with kotlinx-coroutines 1.12.0-rc01.
 */
@Suppress("UNCHECKED_CAST")
public fun <A, B, R> combineStates(
    a: StateFlow<A>,
    b: StateFlow<B>,
    transform: (A, B) -> R,
): StateFlow<R> =
    DerivedStateFlow(
        sources = arrayOf(a, b),
        transform = { inputs -> transform(inputs[0] as A, inputs[1] as B) },
        pipeline = { derived -> combine(a, b) { x, y -> derived.outputFor(arrayOf(x, y)) } },
    )

/** The three-source form of [combineStates]. The same rules apply. */
@Suppress("UNCHECKED_CAST")
public fun <A, B, C, R> combineStates(
    a: StateFlow<A>,
    b: StateFlow<B>,
    c: StateFlow<C>,
    transform: (A, B, C) -> R,
): StateFlow<R> =
    DerivedStateFlow(
        sources = arrayOf(a, b, c),
        transform = { inputs -> transform(inputs[0] as A, inputs[1] as B, inputs[2] as C) },
        pipeline = { derived -> combine(a, b, c) { x, y, z -> derived.outputFor(arrayOf(x, y, z)) } },
    )

/** The four-source form of [combineStates]. The same rules apply. */
@Suppress("UNCHECKED_CAST")
public fun <A, B, C, D, R> combineStates(
    a: StateFlow<A>,
    b: StateFlow<B>,
    c: StateFlow<C>,
    d: StateFlow<D>,
    transform: (A, B, C, D) -> R,
): StateFlow<R> =
    DerivedStateFlow(
        sources = arrayOf(a, b, c, d),
        transform = { inputs -> transform(inputs[0] as A, inputs[1] as B, inputs[2] as C, inputs[3] as D) },
        pipeline = { derived -> combine(a, b, c, d) { w, x, y, z -> derived.outputFor(arrayOf(w, x, y, z)) } },
    )

// StateFlow needs an opt-in to implement. The opt-in stays on this private class.
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
private class DerivedStateFlow<T>(
    private val sources: Array<StateFlow<*>>,
    private val transform: (Array<Any?>) -> T,
    // Builds the source flow of one collector. It sends each new input through outputFor.
    private val pipeline: (DerivedStateFlow<T>) -> Flow<T>,
) : StateFlow<T> {

    /** The last inputs and the output that [transform] made from them. */
    private class Memo<T>(val inputs: Array<Any?>, val output: T)

    @Volatile
    private var memo: Memo<T>? = null

    /**
     * Returns the stored output when every input equals the last one, else runs
     * [transform]. A race can run it twice for one change, which is safe for a pure transform.
     */
    fun outputFor(inputs: Array<Any?>): T {
        val last = memo
        if (last != null && last.inputs.size == inputs.size && inputs.indices.all { last.inputs[it] == inputs[it] }) {
            return last.output
        }
        val output = transform(inputs)
        memo = Memo(inputs, output)
        return output
    }

    override val value: T get() = outputFor(Array(sources.size) { sources[it].value })
    override val replayCache: List<T> get() = listOf(value)

    // Each collector gets its own MutableStateFlow, which a child coroutine feeds. So a slow
    // collector skips old values, equal values are dropped, and onSubscription works.
    override suspend fun collect(collector: FlowCollector<T>): Nothing = coroutineScope {
        val latest = MutableStateFlow(value)
        launch(start = CoroutineStart.UNDISPATCHED) {
            pipeline(this@DerivedStateFlow).collect { latest.value = it }
        }
        latest.collect(collector)
    }
}
