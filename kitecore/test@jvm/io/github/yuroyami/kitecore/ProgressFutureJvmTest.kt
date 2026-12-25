/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking

class ProgressFutureJvmTest {

    @Volatile private var current: ProgressScope? = null
    @Volatile private var ticks = 0L
    @Volatile private var stop = false

    @Test
    fun aLateReportFromAnotherThreadCannotMoveAFinishedBar() {
        // A plain thread reports 0.3f on the scope of the running block, in a loop.
        val reporter = thread {
            while (!stop) {
                current?.report(0.3f)
                ticks++
            }
        }
        val scope = CoroutineScope(Dispatchers.Default)
        var belowFull = 0
        try {
            runBlocking {
                repeat(3_000) {
                    val future = scope.asyncWithProgress { current = this; report(1f) }
                    future.await()
                    current = null
                    // Let a report that is still running finish before the bar is read.
                    val seen = ticks
                    while (ticks < seen + 2) Thread.yield()
                    if (future.progress.value.fraction != 1f) belowFull++
                }
            }
        } finally {
            stop = true
            reporter.join()
            scope.cancel()
        }
        assertEquals(0, belowFull, "operations that ended below 100%")
    }

    @Test
    fun theBarIsFullWhenAwaitReturns() {
        // await() of the Deferred can return before the completion handlers have run. The block
        // starts undispatched and adds a handler of its own before asyncWithProgress adds the one
        // that fills the bar. While that first handler waits, the bar is not full yet.
        val scope = CoroutineScope(Dispatchers.Default)
        val gate = CompletableDeferred<Unit>()
        val handlerRuns = CountDownLatch(1)
        val releaseHandler = CountDownLatch(1)
        try {
            val future = scope.asyncWithProgress(start = CoroutineStart.UNDISPATCHED) {
                val _ = coroutineContext.job.invokeOnCompletion {
                    handlerRuns.countDown()
                    releaseHandler.await(10, TimeUnit.SECONDS)
                }
                report(0.5f)
                gate.await()
            }
            gate.complete(Unit)
            assertTrue(handlerRuns.await(10, TimeUnit.SECONDS))
            assertEquals(0.5f, future.progress.value.fraction)
            runBlocking { future.await() }
            assertEquals(1f, future.progress.value.fraction)
        } finally {
            releaseHandler.countDown()
            scope.cancel()
        }
    }
}
