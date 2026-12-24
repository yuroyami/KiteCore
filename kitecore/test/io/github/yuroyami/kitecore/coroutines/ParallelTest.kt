/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.yuroyami.kitecore.coroutines

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

class ParallelTest {

    @Test
    fun parallelMapPreservesInputOrder() = runTest {
        val input = (1..20).toList()
        // Later elements finish first, so completion order is the reverse of input order.
        val output = input.parallelMap { element ->
            delay((21 - element).milliseconds)
            element * 2
        }
        assertEquals(input.map { it * 2 }, output)
    }

    @Test
    fun parallelMapRunsElementsConcurrently() = runTest {
        val start = currentTime
        (1..4).toList().parallelMap { element ->
            delay(100)
            element
        }
        assertEquals(100, currentTime - start)
    }

    @Test
    fun parallelMapHonorsTheConcurrencyLimit() = runTest {
        var active = 0
        var maxActive = 0
        val start = currentTime
        (1..4).toList().parallelMap(concurrency = 2) { element ->
            active++
            maxActive = maxOf(maxActive, active)
            delay(100)
            active--
            element
        }
        assertEquals(200, currentTime - start)
        assertEquals(2, maxActive)
    }

    @Test
    fun parallelMapFailureCancelsSiblingsAndRethrows() = runTest {
        var siblingCancelled = false
        val failure = assertFailsWith<IllegalStateException> {
            listOf(1, 2).parallelMap { element ->
                if (element == 1) {
                    delay(10)
                    throw IllegalStateException("boom")
                }
                try {
                    delay(1000)
                    element
                } catch (cause: CancellationException) {
                    siblingCancelled = true
                    throw cause
                }
            }
        }
        assertEquals("boom", failure.message)
        assertTrue(siblingCancelled)
    }

    @Test
    fun parallelMapValidatesConcurrency() = runTest {
        assertFailsWith<IllegalArgumentException> {
            listOf(1).parallelMap(concurrency = 0) { it }
        }
    }

    @Test
    fun parallelForEachVisitsEveryElementConcurrently() = runTest {
        val visited = mutableSetOf<Int>()
        val start = currentTime
        (1..5).toList().parallelForEach { element ->
            delay(100)
            visited += element
        }
        assertEquals(setOf(1, 2, 3, 4, 5), visited)
        assertEquals(100, currentTime - start)
    }

    @Test
    fun parallelForEachHonorsTheConcurrencyLimit() = runTest {
        val start = currentTime
        (1..4).toList().parallelForEach(concurrency = 1) {
            delay(50)
        }
        assertEquals(200, currentTime - start)
    }

    @Test
    fun parallelMapHandlesAnEmptyInputAndMoreWorkersThanElements() = runTest {
        assertEquals(emptyList(), emptyList<Int>().parallelMap(concurrency = 4) { it })
        assertEquals(listOf(2, 4), listOf(1, 2).parallelMap(concurrency = 64) { it * 2 })
        var visited = 0
        emptyList<Int>().parallelForEach(concurrency = 4) { visited++ }
        assertEquals(0, visited)
    }

    @Test
    fun parallelMapProcessesALargeInputWithASmallPool() = runTest {
        val input = (0 until 20_000).toList()
        val output = input.parallelMap(concurrency = 4) { element ->
            if (element % 1_000 == 0) yield()
            element + 1
        }
        assertEquals(input.map { it + 1 }, output)
    }

    @Test
    fun parallelMapKeepsTheLimitUnderRealThreads() = runTest {
        val active = MutableStateFlow(0)
        val maxActive = MutableStateFlow(0)
        val output = withContext(Dispatchers.Default) {
            (1..200).toList().parallelMap(concurrency = 3) { element ->
                val now = active.updateAndGet { it + 1 }
                maxActive.update { maxOf(it, now) }
                yield()
                active.update { it - 1 }
                element
            }
        }
        assertEquals((1..200).toList(), output)
        assertTrue(maxActive.value in 1..3, "maxActive = ${maxActive.value}")
    }

    @Test
    fun parallelForEachKeepsTheLimitUnderRealThreads() = runTest {
        val active = MutableStateFlow(0)
        val maxActive = MutableStateFlow(0)
        val visited = MutableStateFlow(0)
        withContext(Dispatchers.Default) {
            (1..200).toList().parallelForEach(concurrency = 3) {
                val now = active.updateAndGet { it + 1 }
                maxActive.update { maxOf(it, now) }
                yield()
                active.update { it - 1 }
                visited.update { it + 1 }
            }
        }
        assertEquals(200, visited.value)
        assertTrue(maxActive.value in 1..3, "maxActive = ${maxActive.value}")
    }

    @Test
    fun parallelMapFailsWhenACallTimesOutWithFewWorkers() = runTest {
        assertFailsFastWithTimeout {
            listOf(1, 2, 3).parallelMap(concurrency = 2) {
                if (it == 1) withTimeout(10.milliseconds) { awaitCancellation() } else it
            }
        }
        assertFailsFastWithTimeout {
            listOf(1, 2).parallelMap(concurrency = 1) {
                withTimeout(10.milliseconds) { awaitCancellation() }
            }
        }
    }

    @Test
    fun parallelMapFailsWhenACallTimesOutWithOneCoroutinePerElement() = runTest {
        assertFailsFastWithTimeout {
            listOf(1, 2, 3).parallelMap {
                if (it == 1) withTimeout(10.milliseconds) { awaitCancellation() } else it
            }
        }
    }

    @Test
    fun parallelForEachFailsWhenACallTimesOutWithFewWorkers() = runTest {
        assertFailsFastWithTimeout {
            listOf(1, 2, 3).parallelForEach(concurrency = 2) {
                if (it == 1) withTimeout(10.milliseconds) { awaitCancellation() }
            }
        }
        assertFailsFastWithTimeout {
            listOf(1, 2).parallelForEach(concurrency = 1) {
                withTimeout(10.milliseconds) { awaitCancellation() }
            }
        }
    }

    @Test
    fun parallelForEachFailsWhenACallTimesOutWithOneCoroutinePerElement() = runTest {
        var done = 0
        assertFailsFastWithTimeout {
            listOf(1, 2).parallelForEach {
                withTimeout(10.milliseconds) { awaitCancellation() }
                done++
            }
        }
        assertEquals(0, done)
    }

    /**
     * Asserts that [block] throws the TimeoutCancellationException of a call inside it, and that
     * it does so at once. A call that hangs reaches the guard after 5 s of virtual time instead.
     */
    private suspend fun TestScope.assertFailsFastWithTimeout(block: suspend () -> Unit) {
        val start = currentTime
        assertFailsWith<TimeoutCancellationException> {
            withTimeout(5.seconds) { block() }
        }
        assertTrue(currentTime - start < 1_000, "the call hung for ${currentTime - start} ms")
    }

    @Test
    fun parallelForEachFailureCancelsSiblingsAndRethrows() = runTest {
        for (concurrency in listOf(1, 2, Int.MAX_VALUE)) {
            var siblingCancelled = false
            val failure = assertFailsWith<IllegalStateException> {
                listOf(1, 2, 3).parallelForEach(concurrency) { element ->
                    if (element == 1) {
                        delay(10)
                        throw IllegalStateException("boom")
                    }
                    try {
                        delay(1000)
                    } catch (cause: CancellationException) {
                        siblingCancelled = true
                        throw cause
                    }
                }
            }
            assertEquals("boom", failure.message)
            // With one worker, element 1 fails before another element starts.
            assertEquals(concurrency > 1, siblingCancelled, "concurrency = $concurrency")
        }
    }

    @Test
    fun cancellingTheCallerCancelsEveryRunningCallFirst() = runTest {
        for (useMap in listOf(true, false)) {
            for (concurrency in listOf(2, Int.MAX_VALUE)) {
                var started = 0
                var cancelled = 0
                var cancelledWhenThrown = -1
                val block: suspend (Int) -> Unit = {
                    started++
                    try {
                        awaitCancellation()
                    } catch (cause: CancellationException) {
                        cancelled++
                        throw cause
                    }
                }
                val caller = launch {
                    try {
                        if (useMap) (1..4).toList().parallelMap(concurrency) { block(it) }
                        else (1..4).toList().parallelForEach(concurrency) { block(it) }
                    } catch (cause: CancellationException) {
                        cancelledWhenThrown = cancelled
                        throw cause
                    }
                }
                runCurrent()
                val running = minOf(concurrency, 4)
                assertEquals(running, started)
                caller.cancel()
                caller.join()
                assertTrue(caller.isCancelled)
                assertEquals(running, cancelledWhenThrown, "map = $useMap, concurrency = $concurrency")
            }
        }
    }

    @Test
    fun parallelCallsWorkOnACopyOfTheInput() = runTest {
        for (concurrency in listOf(1, Int.MAX_VALUE)) {
            val input = mutableListOf(1, 2, 3)
            val output = input.parallelMap(concurrency) { input.clear(); yield(); it * 10 }
            assertEquals(listOf(10, 20, 30), output)

            val other = mutableListOf(1, 2, 3)
            var sum = 0
            other.parallelForEach(concurrency) { other.clear(); yield(); sum += it }
            assertEquals(6, sum)
        }
    }

    @Test
    fun parallelForEachValidatesConcurrency() = runTest {
        assertFailsWith<IllegalArgumentException> { listOf(1).parallelForEach(concurrency = 0) { } }
        assertFailsWith<IllegalArgumentException> { emptyList<Int>().parallelForEach(concurrency = -1) { } }
    }
}
