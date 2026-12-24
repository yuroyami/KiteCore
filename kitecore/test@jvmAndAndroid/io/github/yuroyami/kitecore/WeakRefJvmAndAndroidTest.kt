/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

import kotlin.test.Test
import kotlin.test.fail

class WeakRefJvmAndAndroidTest {

    @Test
    fun theCollectorFreesAReferentWithoutStrongReferences() {
        val weak = weakRefToGarbage()
        // System.gc() is a request, so ask a bounded number of times.
        repeat(50) {
            if (weak.get() == null) return
            System.gc()
            Thread.sleep(20)
        }
        fail("the referent was still reachable after 50 collections")
    }

    // A separate function, so no local variable of the test keeps the referent alive.
    private fun weakRefToGarbage(): WeakRef<ByteArray> = WeakRef(ByteArray(1024))
}
