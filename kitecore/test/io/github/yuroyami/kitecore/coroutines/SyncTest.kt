/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.yuroyami.kitecore.coroutines

import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext

class SyncTest {

    @Test
    fun singleFlightSharesOneExecutionAcrossConcurrentCallers() = runTest {
        val flight = SingleFlight<String, Int>()
        var executions = 0
        val first = async {
            flight.run("key") {
                executions++
                delay(50)
                42
            }
        }
        val second = async {
            flight.run("key") {
                executions++
                delay(50)
                43
            }
        }
        assertEquals(42, first.await())
        assertEquals(42, second.await())
        assertEquals(1, executions)
        assertEquals(0, flight.inFlightKeyCount())
    }

    @Test
    fun singleFlightSharesTheFailureAcrossConcurrentCallers() = runTest {
        supervisorScope {
            val flight = SingleFlight<String, Int>()
            var executions = 0
            val first = async {
                flight.run("key") {
                    executions++
                    delay(50)
                    throw IllegalStateException("boom")
                }
            }
            val second = async {
                flight.run("key") {
                    executions++
                    7
                }
            }
            val firstFailure = assertFailsWith<IllegalStateException> { first.await() }
            val secondFailure = assertFailsWith<IllegalStateException> { second.await() }
            // Identity is not asserted: JVM stack trace recovery may rethrow copies.
            assertEquals("boom", firstFailure.message)
            assertEquals("boom", secondFailure.message)
            assertEquals(1, executions)
            assertEquals(0, flight.inFlightKeyCount())
        }
    }

    @Test
    fun singleFlightRunsAgainAfterCompletion() = runTest {
        val flight = SingleFlight<String, Int>()
        var executions = 0
        assertEquals(1, flight.run("key") { executions++; 1 })
        assertEquals(2, flight.run("key") { executions++; 2 })
        assertEquals(2, executions)
    }

    @Test
    fun singleFlightReportsInFlightState() = runTest {
        val flight = SingleFlight<String, Int>()
        val runner = launch {
            flight.run("key") {
                delay(100)
                1
            }
        }
        runCurrent()
        assertTrue(flight.isInFlight("key"))
        assertFalse(flight.isInFlight("other"))
        assertEquals(1, flight.inFlightKeyCount())
        advanceUntilIdle()
        runner.join()
        assertFalse(flight.isInFlight("key"))
        assertEquals(0, flight.inFlightKeyCount())
    }

    @Test
    fun singleFlightWaiterSurvivesACancelledExecutorAndRetries() = runTest {
        val flight = SingleFlight<String, Int>()
        var executions = 0
        val executor = launch {
            flight.run("key") {
                executions++
                delay(100)
                1
            }
        }
        runCurrent()
        val waiter = async {
            flight.run("key") {
                executions++
                delay(10)
                2
            }
        }
        runCurrent()
        executor.cancel()
        assertEquals(2, waiter.await())
        assertTrue(executor.isCancelled)
        assertEquals(2, executions)
        assertEquals(0, flight.inFlightKeyCount())
    }

    @Test
    fun suspendLazyInitializesOnceAcrossConcurrentCallers() = runTest {
        var initializations = 0
        val lazyValue = suspendLazy {
            initializations++
            delay(100)
            "ready"
        }
        assertFalse(lazyValue.isInitialized)
        assertNull(lazyValue.valueOrNull())
        val first = async { lazyValue.get() }
        val second = async { lazyValue.get() }
        assertEquals("ready", first.await())
        assertEquals("ready", second.await())
        assertEquals(1, initializations)
        assertTrue(lazyValue.isInitialized)
        assertEquals("ready", lazyValue.valueOrNull())
    }

    @Test
    fun suspendLazyRetriesAfterAFailedInitialization() = runTest {
        var calls = 0
        val lazyValue = suspendLazy {
            calls++
            if (calls == 1) throw IllegalStateException("first fails")
            "ok"
        }
        val failure = assertFailsWith<IllegalStateException> { lazyValue.get() }
        assertEquals("first fails", failure.message)
        assertFalse(lazyValue.isInitialized)
        assertEquals("ok", lazyValue.get())
        assertTrue(lazyValue.isInitialized)
        assertEquals(2, calls)
    }

    @Test
    fun suspendLazyRetriesAfterACancelledInitialization() = runTest {
        var starts = 0
        val lazyValue = suspendLazy {
            starts++
            delay(100)
            42
        }
        val initializer = launch { lazyValue.get() }
        runCurrent()
        initializer.cancel()
        initializer.join()
        assertTrue(initializer.isCancelled)
        assertFalse(lazyValue.isInitialized)
        assertEquals(42, lazyValue.get())
        assertTrue(lazyValue.isInitialized)
        assertEquals(2, starts)
    }

    @Test
    fun suspendLazyFailureReachesOnlyTheInitializingCallerOnce() = runTest {
        var calls = 0
        val lazyValue = suspendLazy {
            calls++
            delay(50)
            if (calls == 1) throw IllegalStateException("boom") else calls
        }
        // Two concurrent callers: the initializer fails for the first while
        // the second retries the initialization itself.
        val outcome = supervisorScope {
            val first = async { lazyValue.get() }
            val second = async { lazyValue.get() }
            assertFailsWith<IllegalStateException> { first.await() }
            second.await()
        }
        assertEquals(2, outcome)
        assertEquals(2, calls)
        assertTrue(lazyValue.isInitialized)
    }

    @Test
    fun singleFlightSharesATimeoutInsideTheBlockInsteadOfRunningAgain() = runTest {
        val flight = SingleFlight<String, Int>()
        var executions = 0
        val gate = CompletableDeferred<Unit>()
        val owner = async {
            runCatching {
                flight.run("key") {
                    executions++
                    gate.await()
                    withTimeout(1.milliseconds) { awaitCancellation() }
                }
            }
        }
        runCurrent()
        val joiner = async {
            runCatching {
                flight.run("key") {
                    executions++
                    42
                }
            }
        }
        runCurrent()
        gate.complete(Unit)
        assertIs<TimeoutCancellationException>(owner.await().exceptionOrNull())
        assertIs<TimeoutCancellationException>(joiner.await().exceptionOrNull())
        assertEquals(1, executions)
        assertEquals(0, flight.inFlightKeyCount())
    }

    @Test
    fun singleFlightRejectsAReentrantCallForTheSameKey() = runTest {
        val flight = SingleFlight<String, Int>()
        val failure = assertFailsWith<IllegalStateException> {
            withTimeout(5.seconds) {
                flight.run("key") { flight.run("key") { 1 } }
            }
        }
        assertFalse(failure is CancellationException, "expected a fast failure, got $failure")
        assertEquals(0, flight.inFlightKeyCount())
    }

    @Test
    fun singleFlightRejectsAReentrantCallFromAChildCoroutine() = runTest {
        val flight = SingleFlight<String, Int>()
        val failure = assertFailsWith<IllegalStateException> {
            withTimeout(5.seconds) {
                flight.run("key") {
                    coroutineScope { async { flight.run("key") { 1 } }.await() }
                }
            }
        }
        assertFalse(failure is CancellationException, "expected a fast failure, got $failure")
    }

    @Test
    fun singleFlightAllowsOtherKeysFromInsideABlock() = runTest {
        val flight = SingleFlight<String, Int>()
        val value = flight.run("outer") { flight.run("inner") { 2 } + 1 }
        assertEquals(3, value)
    }

    @Test
    fun singleFlightHoldsUpUnderRealThreads() = runTest {
        val flight = SingleFlight<Int, Int>()
        val executions = MutableStateFlow(0)
        // Owners count in their block, joiners through the hook: 400 means every caller is in.
        val inFlight = MutableStateFlow(0)
        flight.onJoinForTest = { inFlight.update { it + 1 } }
        val release = CompletableDeferred<Unit>()
        val results = withContext(Dispatchers.Default) {
            val calls = (0 until 400).map { caller ->
                async {
                    val key = caller % 8
                    flight.run(key) {
                        executions.update { it + 1 }
                        inFlight.update { it + 1 }
                        // The first caller of each key holds its flight until every caller joined.
                        release.await()
                        key * 10
                    }
                }
            }
            inFlight.first { it == 400 }
            release.complete(Unit)
            calls.awaitAll()
        }
        assertEquals((0 until 400).map { (it % 8) * 10 }, results)
        assertEquals(8, executions.value)
        assertEquals(0, flight.inFlightKeyCount())
    }

    @Test
    fun suspendLazyRejectsAReentrantGet() = runTest {
        lateinit var lazyValue: SuspendLazy<Int>
        lazyValue = suspendLazy { lazyValue.get() + 1 }
        val failure = assertFailsWith<IllegalStateException> {
            withTimeout(5.seconds) { lazyValue.get() }
        }
        assertFalse(failure is CancellationException, "expected a fast failure, got $failure")
        assertFalse(lazyValue.isInitialized)
    }

    @Test
    fun suspendLazyRejectsAReentrantGetFromAChildCoroutine() = runTest {
        lateinit var lazyValue: SuspendLazy<Int>
        lazyValue = suspendLazy {
            coroutineScope { async { lazyValue.get() }.await() } + 1
        }
        val failure = assertFailsWith<IllegalStateException> {
            withTimeout(5.seconds) { lazyValue.get() }
        }
        assertFalse(failure is CancellationException, "expected a fast failure, got $failure")
    }

    @Test
    fun suspendLazyInitializesOnceUnderRealThreads() = runTest {
        val initializations = MutableStateFlow(0)
        val lazyValue = suspendLazy {
            initializations.update { it + 1 }
            yield()
            "value"
        }
        val values = withContext(Dispatchers.Default) {
            (0 until 200).map { async { lazyValue.get() } }.awaitAll()
        }
        assertTrue(values.all { it == "value" })
        assertEquals(1, initializations.value)
    }

    @Test
    fun suspendLazyLetsAChildWaitBesideItsParent() = runTest {
        var initializations = 0
        val lazyValue = suspendLazy { initializations++; delay(100); 7 }
        val sum = coroutineScope {
            val child = async { lazyValue.get() }
            lazyValue.get() + child.await()
        }
        assertEquals(14, sum)
        assertEquals(1, initializations)
    }

    @Test
    fun suspendLazyLetsAnEarlierChildWaitForItsParent() = runTest {
        val lazyValue = suspendLazy { delay(100); 7 }
        val sum = coroutineScope {
            val child = async { delay(10); lazyValue.get() }
            lazyValue.get() + child.await()
        }
        assertEquals(14, sum)
    }

    @Test
    fun suspendLazyRejectsAReentrantGetWithoutAJob() {
        lateinit var lazyValue: SuspendLazy<Int>
        lazyValue = suspendLazy { lazyValue.get() }
        var result: Result<Int>? = null
        suspend { lazyValue.get() }.startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
        assertIs<IllegalStateException>(assertNotNull(result, "get() waits for itself").exceptionOrNull())
    }

    @Test
    fun suspendLazyRejectsAReentrantGetInsideNonCancellable() = runTest {
        lateinit var lazyValue: SuspendLazy<Int>
        lazyValue = suspendLazy { withContext(NonCancellable) { lazyValue.get() } }
        val failure = assertFailsWith<IllegalStateException> {
            withTimeout(5.seconds) { lazyValue.get() }
        }
        assertFalse(failure is CancellationException, "expected a fast failure, got $failure")
    }

    @Test
    fun singleFlightLetsAChildJoinBesideItsParent() = runTest {
        val flights = SingleFlight<String, Int>()
        var executions = 0
        val sum = coroutineScope {
            val child = async { flights.run("k") { executions++; delay(100); 1 } }
            flights.run("k") { executions++; delay(100); 1 } + child.await()
        }
        assertEquals(2, sum)
        assertEquals(1, executions)
    }

    @Test
    fun singleFlightRejectsAReentrantCallWithoutAJob() {
        val flights = SingleFlight<String, Int>()
        var result: Result<Int>? = null
        suspend { flights.run("k") { flights.run("k") { 1 } } }
            .startCoroutine(Continuation(EmptyCoroutineContext) { result = it })
        assertIs<IllegalStateException>(assertNotNull(result, "run waits for itself").exceptionOrNull())
    }

    @Test
    fun singleFlightRejectsAReentrantCallInsideNonCancellable() = runTest {
        val flights = SingleFlight<String, Int>()
        val failure = assertFailsWith<IllegalStateException> {
            withTimeout(5.seconds) {
                flights.run("k") { withContext(NonCancellable) { flights.run("k") { 1 } } }
            }
        }
        assertFalse(failure is CancellationException, "expected a fast failure, got $failure")
        assertEquals(0, flights.inFlightKeyCount())
    }

    @Test
    fun singleFlightLetsACancelledJoinerLeaveWithoutStoppingTheFlight() = runTest {
        val flight = SingleFlight<String, Int>()
        var executions = 0
        val gate = CompletableDeferred<Unit>()
        val owner = async { flight.run("k") { executions++; gate.await(); 1 } }
        runCurrent()
        val joiner = launch { flight.run("k") { executions++; 2 } }
        runCurrent()
        joiner.cancel()
        joiner.join()
        assertTrue(joiner.isCancelled)
        assertTrue(flight.isInFlight("k"))
        gate.complete(Unit)
        assertEquals(1, owner.await())
        assertEquals(1, executions)
        assertEquals(0, flight.inFlightKeyCount())
    }

    @Test
    fun suspendLazyLetsACancelledWaiterLeaveWithoutStoppingTheInitializer() = runTest {
        var starts = 0
        val gate = CompletableDeferred<Unit>()
        val lazyValue = suspendLazy { starts++; gate.await(); 5 }
        val first = async { lazyValue.get() }
        runCurrent()
        val waiter = launch { lazyValue.get() }
        runCurrent()
        waiter.cancel()
        waiter.join()
        assertTrue(waiter.isCancelled)
        gate.complete(Unit)
        assertEquals(5, first.await())
        assertEquals(1, starts)
        assertTrue(lazyValue.isInitialized)
    }

    @Test
    fun suspendLazyKeepsAValueThatFinishesAfterItsCallerWasCancelled() = runTest {
        var opened = 0
        val lazyValue = suspendLazy { withContext(NonCancellable) { delay(100); opened++; "db#$opened" } }
        val caller = launch { lazyValue.get() }
        runCurrent()
        caller.cancelAndJoin()
        assertTrue(lazyValue.isInitialized)
        assertEquals("db#1", lazyValue.get())
        assertEquals(1, opened)
    }

    @Test
    fun singleFlightSharesAValueThatFinishesAfterItsCallerWasCancelled() = runTest {
        val flights = SingleFlight<String, String>()
        var refreshes = 0
        val refresh: suspend () -> String = { withContext(NonCancellable) { delay(100); refreshes++; "token#$refreshes" } }
        val owner = launch { flights.run("k", refresh) }
        runCurrent()
        val joiner = async { flights.run("k", refresh) }
        runCurrent()
        owner.cancel()
        assertEquals("token#1", joiner.await())
        assertEquals(1, refreshes)
        assertEquals(0, flights.inFlightKeyCount())
    }

    @Test
    fun suspendLazyLetsACoroutineOfAFailedRunCallGet() = runTest {
        lateinit var lazyValue: SuspendLazy<Int>
        lateinit var leftover: Deferred<Int>
        var runs = 0
        lazyValue = suspendLazy {
            if (++runs == 1) {
                // It inherits the context of the initializer, but belongs to the test.
                val context = currentCoroutineContext().minusKey(Job)
                leftover = backgroundScope.async(context) { delay(1.seconds); lazyValue.get() }
                error("the first run fails")
            }
            7
        }
        assertFailsWith<IllegalStateException> { lazyValue.get() }
        assertEquals(7, leftover.await())
        assertEquals(2, runs)
    }

    @Test
    fun singleFlightRejectsAReentrantCallThroughAnotherKey() = runTest {
        val flights = SingleFlight<String, Int>()
        val failure = assertFailsWith<IllegalStateException> {
            withTimeout(5.seconds) {
                flights.run("a") { flights.run("b") { flights.run("a") { 1 } } }
            }
        }
        assertFalse(failure is CancellationException, "expected a fast failure, got $failure")
        assertEquals(0, flights.inFlightKeyCount())
    }

    @Test
    fun aFailureOfACoroutineThatTheBlockStartedCounts() = runTest {
        val block: suspend () -> Int = {
            CoroutineScope(currentCoroutineContext()).launch { delay(10); error("child") }
            1
        }
        val flights = SingleFlight<String, Int>()
        assertEquals("child", supervisorScope { runCatching { flights.run("k", block) } }.exceptionOrNull()?.message)
        val lazyValue = suspendLazy(block)
        assertEquals("child", supervisorScope { runCatching { lazyValue.get() } }.exceptionOrNull()?.message)
        assertFalse(lazyValue.isInitialized)
    }

    @Test
    fun suspendLazyStoresTheValueAfterTheCoroutinesOfTheInitializerEnd() = runTest {
        val lazyValue = suspendLazy {
            CoroutineScope(currentCoroutineContext()).launch { delay(100) }
            1
        }
        val first = async { lazyValue.get() }
        delay(50)
        assertFalse(lazyValue.isInitialized)
        assertEquals(1, first.await())
        assertEquals(1, lazyValue.valueOrNull())
    }

    @Test
    fun aCancelledCallerDoesNotContinueWithTheValue() = runTest {
        val flights = SingleFlight<String, Int>()
        val lazyValue = suspendLazy { withContext(NonCancellable) { delay(100); 1 } }
        var continued = 0
        val jobs = listOf(
            launch { flights.run("k") { withContext(NonCancellable) { delay(100); 1 } }; continued++ },
            launch { lazyValue.get(); continued++ },
        )
        delay(50)
        jobs.forEach { it.cancel() }
        jobs.forEach { it.join() }
        assertEquals(0, continued)
        assertEquals(1, lazyValue.valueOrNull())
    }

    @Test
    fun aValueIsNotKeptWhenTheCancellationStopsACoroutineOfTheBlock() = runTest {
        var migrations = 0
        val open: suspend () -> String = {
            CoroutineScope(currentCoroutineContext()).launch { delay(100); migrations++ }
            "db"
        }
        val lazyValue = suspendLazy(open)
        val first = launch { lazyValue.get() }
        delay(50)
        first.cancel()
        first.join()
        assertFalse(lazyValue.isInitialized)
        assertEquals("db", lazyValue.get())
        assertEquals(1, migrations)

        val flights = SingleFlight<String, String>()
        val owner = launch { flights.run("k", open) }
        runCurrent()
        val joiner = async { flights.run("k", open) }
        delay(50)
        owner.cancel()
        assertEquals("db", joiner.await())
        assertEquals(2, migrations)
    }
}
