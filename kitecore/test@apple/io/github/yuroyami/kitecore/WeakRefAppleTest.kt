/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(NativeRuntimeApi::class)

package io.github.yuroyami.kitecore

import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.fail

class WeakRefAppleTest {

    @Test
    fun theCollectorFreesAReferentWithoutStrongReferences() {
        val weak = weakRefToGarbage()
        repeat(10) {
            if (isCleared(weak)) return
            GC.collect()
        }
        fail("the referent was still reachable after 10 collections")
    }

    // A debug build keeps the result of get() in a stack slot until the function returns.
    // Reading it in its own function keeps that slot out of the frame of the test.
    private fun isCleared(weak: WeakRef<ByteArray>): Boolean = weak.get() == null

    // A separate function, so no local variable of the test keeps the referent alive.
    private fun weakRefToGarbage(): WeakRef<ByteArray> = WeakRef(ByteArray(1024))
}
