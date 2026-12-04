/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.flow

import kotlin.test.Test
import kotlin.test.assertEquals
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
}
