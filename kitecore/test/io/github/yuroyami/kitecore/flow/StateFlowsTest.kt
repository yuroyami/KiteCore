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

        repeat(1000) { doubled.value }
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
        repeat(100) { chain.value }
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
        repeat(10) { derived.value }
        assertEquals(1, runs)
    }
}
