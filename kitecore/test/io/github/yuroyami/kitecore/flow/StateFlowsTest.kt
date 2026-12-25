/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.flow

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onSubscription

@OptIn(ExperimentalCoroutinesApi::class)
class StateFlowsTest {

    @Test
    fun mapStateReflectsSourceValueAndEmissions() = runTest {
        val source = MutableStateFlow(2)
        val doubled = source.mapState { it * 2 }
        assertEquals(4, doubled.value)
        source.value = 5
        assertEquals(10, doubled.value)
        assertEquals(listOf(10), doubled.replayCache)
    }

    @Test
    fun combineStatesTwoThreeAndFourSources() = runTest {
        val a = MutableStateFlow(1)
        val b = MutableStateFlow(10)
        val c = MutableStateFlow(100)
        val d = MutableStateFlow(1000)
        assertEquals(11, combineStates(a, b) { x, y -> x + y }.value)
        assertEquals(111, combineStates(a, b, c) { x, y, z -> x + y + z }.value)
        assertEquals(1111, combineStates(a, b, c, d) { x, y, z, w -> x + y + z + w }.value)
        a.value = 2
        assertEquals(12, combineStates(a, b) { x, y -> x + y }.value)
    }

    @Test
    fun mapStateRunsTheTransformOncePerChange() = runTest {
        var calls = 0
        val source = MutableStateFlow(0)
        val doubled = source.mapState { calls++; it * 2 }

        repeat(1000) { val _ = doubled.value }
        assertEquals(1, calls)

        repeat(5) { backgroundScope.launch { doubled.collect { } } }
        runCurrent()
        assertEquals(1, calls)
        repeat(10) {
            source.value = it + 1
            runCurrent()
        }
        assertEquals(11, calls)
    }

    @Test
    fun combineStatesRunsTheTransformOncePerChange() = runTest {
        var calls = 0
        val a = MutableStateFlow(1)
        val b = MutableStateFlow(10)
        val sum = combineStates(a, b) { x, y -> calls++; x + y }
        repeat(3) { backgroundScope.launch { sum.collect { } } }
        runCurrent()
        assertEquals(1, calls)
        a.value = 2
        runCurrent()
        assertEquals(2, calls)
        repeat(100) { assertEquals(12, sum.value) }
        assertEquals(2, calls)
    }

    @Test
    fun aChainOfMapStateReadsWithoutRunningTheTransforms() = runTest {
        var calls = 0
        val source = MutableStateFlow(1)
        val chain = source.mapState { calls++; it + 1 }.mapState { calls++; it + 1 }.mapState { calls++; it + 1 }
        assertEquals(4, chain.value)
        assertEquals(3, calls)
        repeat(100) { val _ = chain.value }
        assertEquals(3, calls)
    }

    @Test
    fun mapStateCollectsTheFirstValueAndEachChange() = runTest {
        val source = MutableStateFlow(1)
        val doubled = source.mapState { it * 2 }
        val seen = mutableListOf<Int>()
        val collector = backgroundScope.launch { doubled.collect { seen += it } }
        runCurrent()
        assertEquals(listOf(2), seen)
        source.value = 3
        runCurrent()
        assertEquals(listOf(2, 6), seen)
        assertTrue(collector.isActive)
    }

    @Test
    fun mapStateEmitsNothingForAnEqualResult() = runTest {
        val source = MutableStateFlow(1)
        val parity = source.mapState { it % 2 }
        val seen = mutableListOf<Int>()
        val collector = backgroundScope.launch { parity.collect { seen += it } }
        runCurrent()
        source.value = 3
        runCurrent()
        assertEquals(listOf(1), seen)
        source.value = 4
        runCurrent()
        assertEquals(listOf(1, 0), seen)
        assertTrue(collector.isActive)
    }

    @Test
    fun combineStatesCollectsAChangeOfEachSource() = runTest {
        val a = MutableStateFlow(1)
        val b = MutableStateFlow(10)
        val c = MutableStateFlow(100)
        val d = MutableStateFlow(1000)
        val two = mutableListOf<Int>()
        val three = mutableListOf<Int>()
        val four = mutableListOf<Int>()
        val collectors = listOf(
            backgroundScope.launch { combineStates(a, b) { x, y -> x + y }.collect { two += it } },
            backgroundScope.launch { combineStates(a, b, c) { x, y, z -> x + y + z }.collect { three += it } },
            backgroundScope.launch { combineStates(a, b, c, d) { x, y, z, w -> x + y + z + w }.collect { four += it } },
        )
        runCurrent()
        assertEquals(listOf(11), two)
        assertEquals(listOf(111), three)
        assertEquals(listOf(1111), four)
        a.value = 2
        runCurrent()
        b.value = 20
        runCurrent()
        c.value = 200
        runCurrent()
        d.value = 2000
        runCurrent()
        assertEquals(listOf(11, 12, 22), two)
        assertEquals(listOf(111, 112, 122, 222), three)
        assertEquals(listOf(1111, 1112, 1122, 1222, 2222), four)
        assertTrue(collectors.all { it.isActive })
    }

    @Test
    fun combineStatesEmitsNothingForAnEqualResult() = runTest {
        val a = MutableStateFlow(1)
        val b = MutableStateFlow(5)
        val largest = combineStates(a, b) { x, y -> maxOf(x, y) }
        val seen = mutableListOf<Int>()
        val collector = backgroundScope.launch { largest.collect { seen += it } }
        runCurrent()
        a.value = 2
        runCurrent()
        assertEquals(listOf(5), seen)
        a.value = 7
        runCurrent()
        assertEquals(listOf(5, 7), seen)
        assertTrue(collector.isActive)
    }

    @Test
    fun mapStateSeesAChangeFromZeroToNegativeZero() {
        val source = MutableStateFlow(0.0)
        val derived = source.mapState { 1.0 / it }
        assertEquals(Double.POSITIVE_INFINITY, derived.value)
        source.value = -0.0
        assertEquals(Double.NEGATIVE_INFINITY, derived.value)
    }

    @Test
    fun mapStateStoresTheResultForANaNSource() {
        var runs = 0
        val derived = MutableStateFlow(Double.NaN).mapState { runs++; it }
        repeat(10) { val _ = derived.value }
        assertEquals(1, runs)
    }

    @Test
    fun onSubscriptionRunsForEveryDerivedState() = runTest {
        val a = MutableStateFlow(1)
        val b = MutableStateFlow(10)
        val states = listOf(a.mapState { it }, combineStates(a, b) { x, _ -> x }, combineStates(a, b, b) { x, _, _ -> x })
        for (state in states) {
            val seen = mutableListOf<Int>()
            val job = launch { state.onSubscription { emit(-1) }.collect { seen += it } }
            runCurrent()
            job.cancel()
            assertEquals(listOf(-1, 1), seen)
        }
    }

    @Test
    fun aSlowCollectorSkipsOldValues() = runTest {
        val source = MutableStateFlow(0)
        val other = MutableStateFlow(0)
        val states = listOf(
            source.mapState { it },
            combineStates(source, other) { x, _ -> x },
            combineStates(source, other, other) { x, _, _ -> x },
            combineStates(source, other, other, other) { x, _, _, _ -> x },
        )
        val seen = states.map { mutableListOf<Int>() }
        val jobs = states.mapIndexed { index, state -> launch { state.collect { seen[index] += it; delay(100) } } }
        runCurrent()
        repeat(35) { delay(10); source.value++ }
        delay(1000)
        jobs.forEach { it.cancel() }
        // The value is read once each 100 ms, right before or after the change at the same moment.
        for (values in seen) {
            assertEquals(5, values.size, "$values")
            assertEquals(35, values.last())
            values.dropLast(1).forEachIndexed { index, value -> assertTrue(value in index * 10 - 1..index * 10, "$values") }
        }
    }

    @Test
    fun aFailingTransformFailsTheCollector() = runTest {
        val source = MutableStateFlow(1)
        val state = combineStates(source, MutableStateFlow(0)) { x, _ -> check(x < 2) { "boom" }; x }
        val outcome = async { runCatching { state.collect { } } }
        runCurrent()
        source.value = 2
        assertEquals("boom", outcome.await().exceptionOrNull()?.message)
    }

    @Test
    fun combineStatesDoesNotKeepAValueThatASourceTookBack() = runTest {
        val loading = MutableStateFlow(false)
        val items = MutableStateFlow(0)
        val states = listOf(
            combineStates(loading, items) { l, i -> "$l $i" },
            combineStates(loading, items, items) { l, i, _ -> "$l $i" },
            combineStates(loading, items, items, items) { l, i, _, _ -> "$l $i" },
        )
        val last = arrayOfNulls<String>(states.size)
        val jobs = states.mapIndexed { index, state -> launch { state.collect { last[index] = it } } }
        runCurrent()
        items.value = 1
        // The pipeline runs between the two changes, before it was told about the first one.
        launch {
            launch { loading.value = false }
            loading.value = true
        }
        runCurrent()
        jobs.forEach { it.cancel() }
        assertEquals(List(states.size) { "false 1" }, last.toList())
    }
}
