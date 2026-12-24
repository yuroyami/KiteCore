/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.coroutines

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class SyncJvmTest {

    /** A key whose hash code waits, so its caller holds the lock of the flight map for that long. */
    private class SlowKey(val reached: CountDownLatch, val release: CountDownLatch) {
        override fun hashCode(): Int {
            reached.countDown()
            release.await(10, TimeUnit.SECONDS)
            return 1
        }

        override fun equals(other: Any?): Boolean = other === this
    }

    @Test
    fun aCancelledFlightFreesItsKeyWhenTheMapIsBusy() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        val flights = SingleFlight<Any, Unit>()
        val started = CountDownLatch(1)
        val reached = CountDownLatch(1)
        val release = CountDownLatch(1)
        try {
            val owner = scope.launch { flights.run("k") { started.countDown(); awaitCancellation() } }
            assertTrue(started.await(10, TimeUnit.SECONDS))
            val busy = scope.launch { flights.isInFlight(SlowKey(reached, release)) }
            assertTrue(reached.await(10, TimeUnit.SECONDS))
            // The owner must now wait for the lock, although it is cancelled.
            owner.cancel()
            delay(200)
            release.countDown()
            owner.cancelAndJoin()
            busy.join()
            assertEquals(0, flights.inFlightKeyCount())
        } finally {
            release.countDown()
            scope.cancel()
        }
    }
}
