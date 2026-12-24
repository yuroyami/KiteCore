/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalCoroutinesApi::class, DelicateCoroutinesApi::class) // TestScope.currentTime, isClosedForSend

package io.github.yuroyami.kitecore.flow

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.assertIs
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import kotlin.test.assertTrue

class FlowsTest {

    @Test
    fun throttleFirstEmitsThenDropsWithinWindow() = runTest {
        val source = flow {
            emit(1)
            delay(100.milliseconds); emit(2)
            delay(100.milliseconds); emit(3)
            delay(100.milliseconds); emit(4)
            delay(100.milliseconds); emit(5)
        }
        assertEquals(listOf(1, 4), source.throttleFirst(250.milliseconds).toList())
    }

    @Test
    fun throttleFirstPassesSlowSourcesUnchanged() = runTest {
        val source = flow {
            emit(1)
            delay(300.milliseconds); emit(2)
        }
        assertEquals(listOf(1, 2), source.throttleFirst(100.milliseconds).toList())
    }

    @Test
    fun mapAsyncPreservesOrderWhileRunningConcurrently() = runTest {
        val start = currentTime
        val result = flowOf(300, 100, 200)
            .mapAsync(concurrency = 3) { delay(it.milliseconds); it }
            .toList()
        assertEquals(listOf(300, 100, 200), result)
        assertEquals(300L, currentTime - start)
    }

    @Test
    fun mapAsyncLimitsConcurrency() = runTest {
        val start = currentTime
        val result = flowOf(100, 100, 100)
            .mapAsync(concurrency = 1) { delay(it.milliseconds); it }
            .toList()
        assertEquals(listOf(100, 100, 100), result)
        assertEquals(300L, currentTime - start)
    }

    @Test
    fun mapAsyncPropagatesTransformFailure() = runTest {
        assertFailsWith<IllegalStateException> {
            flowOf(1, 2)
                .mapAsync(concurrency = 2) { if (it == 2) throw IllegalStateException("boom") else it }
                .toList()
        }
    }

    @Test
    fun invalidArgumentsFailBeforeCollection() {
        assertFailsWith<IllegalArgumentException> { emptyFlow<Int>().throttleFirst(Duration.ZERO) }
        assertFailsWith<IllegalArgumentException> { emptyFlow<Int>().mapAsync(0) { it } }
    }

    @Test
    fun throttleFirstCompletesWithoutWaitingForTheOpenWindow() = runTest {
        val start = currentTime
        assertEquals(listOf(1), flowOf(1, 2, 3).throttleFirst(1.hours).toList())
        assertEquals(0L, currentTime - start)
    }

    @Test
    fun throttleFirstPropagatesUpstreamFailure() = runTest {
        val failure = assertFailsWith<IllegalStateException> {
            flow {
                emit(1)
                throw IllegalStateException("upstream")
            }.throttleFirst(100.milliseconds).toList()
        }
        assertEquals("upstream", failure.message)
    }

    @Test
    fun mapAsyncPropagatesUpstreamFailure() = runTest {
        val failure = assertFailsWith<IllegalStateException> {
            flow {
                emit(1)
                throw IllegalStateException("upstream")
            }.mapAsync(concurrency = 2) { it }.toList()
        }
        assertEquals("upstream", failure.message)
    }

    @Test
    fun mapAsyncCancelsInFlightTransformsWhenTheCollectorStops() = runTest {
        var running = 0
        var cancelled = 0
        val othersRunning = CompletableDeferred<Unit>()
        val first = flowOf(1, 2, 3)
            .mapAsync(concurrency = 3) { value ->
                if (value == 1) {
                    othersRunning.await()
                    return@mapAsync value
                }
                if (++running == 2) othersRunning.complete(Unit)
                try {
                    awaitCancellation()
                } catch (e: CancellationException) {
                    cancelled++
                    throw e
                }
            }
            .first()
        assertEquals(1, first)
        assertEquals(2, cancelled)
    }

    @Test
    fun mapAsyncDeliversTheEarlierResultsBeforeAnUpstreamFailure() = runTest {
        val out = ArrayList<Int>()
        val failure = assertFailsWith<IllegalStateException> {
            flow {
                emit(1)
                emit(2)
                throw IllegalStateException("up")
            }.mapAsync(4) { delay(100); it }.collect { out.add(it) }
        }
        assertEquals("up", failure.message)
        assertEquals(listOf(1, 2), out)
    }

    @Test
    fun throttleFirstPassesAValueAtTheEndOfTheWindow() = runTest {
        val source = flow { emit(1); delay(500); emit(2); delay(500); emit(3) }
        assertEquals(listOf(1, 2, 3), source.throttleFirst(500.milliseconds).toList())
    }

    @Test
    fun mapAsyncDeliversTheEarlierResultsBeforeAnUpstreamTimeout() = runTest {
        val out = mutableListOf<Int>()
        val failure = runCatching {
            flow { emit(1); emit(2); withTimeout(10) { delay(1000) } }
                .mapAsync(4) { delay(100); it }
                .collect { out.add(it) }
        }.exceptionOrNull()
        assertEquals(listOf(1, 2), out)
        assertIs<TimeoutCancellationException>(failure)
    }

    @Test
    fun mapAsyncFailsAtOnceWhenATransformTimesOut() = runTest {
        val out = mutableListOf<Int>()
        val start = currentTime
        val failure = runCatching {
            flowOf(1, 2).mapAsync(2) { v ->
                if (v == 1) { delay(5000); v } else withTimeout(10) { delay(1000); v }
            }.collect { out.add(it) }
        }.exceptionOrNull()
        assertEquals(emptyList(), out)
        assertIs<TimeoutCancellationException>(failure)
        assertEquals(10, currentTime - start)
    }

    @Test
    fun mapAsyncFailsAtOnceWhenATransformThrows() = runTest {
        val start = currentTime
        val failure = runCatching {
            flowOf(1, 2).mapAsync(2) { v ->
                if (v == 1) { delay(5000); v } else { delay(10); throw IllegalStateException("boom") }
            }.collect { }
        }.exceptionOrNull()
        assertIs<IllegalStateException>(failure)
        assertEquals(10, currentTime - start)
    }

    @Test
    fun mapAsyncClosesTheUpstreamWhenTheCollectorIsCancelledBeforeItStarts() = runTest {
        val channel = Channel<Int>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            channel.consumeAsFlow().mapAsync(2) { it }.collect { }
        }
        job.cancelAndJoin()
        assertTrue(channel.isClosedForSend, "the upstream channel is still open")
    }

    @Test
    fun mapAsyncReportsAFailureInTheCleanupOfTheUpstream() = runTest {
        val source = flow {
            try {
                emit(1)
                awaitCancellation()
            } finally {
                throw IllegalStateException("cleanup")
            }
        }
        val failure = assertFailsWith<IllegalStateException> { source.mapAsync(2) { it }.first() }
        assertEquals("cleanup", failure.message)
    }

    @Test
    fun mapAsyncReadsAValueOnlyWhenACallCanStart() = runTest {
        for (concurrency in 1..3) {
            var read = 0
            var emitted = 0
            var mostWaiting = 0
            flow { repeat(8) { read++; mostWaiting = maxOf(mostWaiting, read - emitted); emit(it) } }
                .mapAsync(concurrency) { delay(100); it }
                .collect { delay(10); emitted++ }
            assertEquals(8, emitted)
            assertEquals(concurrency, mostWaiting)
        }
    }

    @Test
    fun throttleFirstStartsTheWindowWhenTheCollectorHasFinished() = runTest {
        val source = flow {
            emit(1) // The collector needs 300 ms, so the window lasts from 300 to 400.
            delay(50); emit(2)
            delay(100); emit(3)
        }
        val out = mutableListOf<Int>()
        source.throttleFirst(100.milliseconds).collect { out.add(it); delay(300) }
        assertEquals(listOf(1, 3), out)
    }

    @Test
    fun throttleFirstRejectsANegativeWindow() {
        assertFailsWith<IllegalArgumentException> { emptyFlow<Int>().throttleFirst((-1).milliseconds) }
    }
}
