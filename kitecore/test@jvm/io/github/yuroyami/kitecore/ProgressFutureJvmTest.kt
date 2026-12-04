/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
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
                    while (ticks < seen + 2) Thread.onSpinWait()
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
        // await() of the Deferred can return before the completion handler runs on its own thread.
        val scope = CoroutineScope(Dispatchers.Default)
        var belowFull = 0
        try {
            runBlocking {
                repeat(30_000) {
                    val future = scope.asyncWithProgress { report(0.5f) }
                    future.await()
                    if (future.progress.value.fraction != 1f) belowFull++
                }
            }
        } finally {
            scope.cancel()
        }
        assertEquals(0, belowFull, "operations below 100% right after await()")
    }
}
