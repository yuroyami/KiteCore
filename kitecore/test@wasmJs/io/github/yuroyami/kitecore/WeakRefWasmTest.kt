/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.yuroyami.kitecore

import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.js
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

class WeakRefWasmTest {

    // tools/js-tests starts Node with --expose-gc. A browser gives a page no way to collect.
    @Test
    fun theCollectorFreesAReferentWithoutStrongReferences() = runTest {
        assertTrue(WeakRef.isWeakSupported)
        assertEquals(isNode(), canCollect(), "Node must run with --expose-gc")
        if (!canCollect()) return@runTest
        val held = Payload(1)
        val weakToHeld = WeakRef(held)
        val weak = weakRefToGarbage()
        repeat(10) {
            // A JavaScript WeakRef keeps its referent until the current job ends, so wait for a new job.
            withContext(Dispatchers.Default) { delay(5) }
            collect()
        }
        assertNull(weak.get(), "the referent was still reachable after 10 collections")
        assertSame(held, weakToHeld.get())
        assertEquals(1, held.id)
    }

    @Test
    fun aJavaScriptObjectIsHeldWeaklyAndComesBackAsItself() = runTest {
        val held = newElement()
        val weakToHeld = WeakRef(held)
        assertSame(held, weakToHeld.get())
        assertEquals(7, weakToHeld.get()?.a)
        if (!canCollect()) return@runTest
        val weak = weakRefToGarbageElement()
        repeat(10) {
            withContext(Dispatchers.Default) { delay(5) }
            collect()
        }
        assertNull(weak.get(), "the referent was still reachable after 10 collections")
        assertSame(held, weakToHeld.get())
    }

    private fun weakRefToGarbageElement(): WeakRef<Element> = WeakRef(newElement())

    // A separate function, so no local variable of the test keeps the referent alive.
    private fun weakRefToGarbage(): WeakRef<Payload> = WeakRef(Payload(2))

    private class Payload(val id: Int)
}

private external interface Element : JsAny {
    val a: Int
}

private fun newElement(): Element = js("({ a: 7 })")

private fun isNode(): Boolean = js("typeof process !== 'undefined' && !!(process.versions && process.versions.node)")

private fun canCollect(): Boolean = js("typeof gc === 'function'")

private fun collect() {
    js("gc()")
}
