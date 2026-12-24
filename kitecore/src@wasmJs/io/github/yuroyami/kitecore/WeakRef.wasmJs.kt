/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.yuroyami.kitecore

import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.js
import kotlin.js.toJsReference

/*
 * A Kotlin object is a WebAssembly GC object. JavaScript sees it as an opaque object with a stable
 * identity, and its garbage collector manages it. So the ES2021 WeakRef can hold it weakly.
 */

/** Returns `null` when the runtime has no `WeakRef`, or has one that does not take a Wasm object. */
private fun newWeakRefOrNull(o: JsAny): JsAny? =
    js("{ try { return new WeakRef(o); } catch (e) { return null; } }")

// deref() returns undefined after a collection.
private fun deref(ref: JsAny): JsAny? =
    js("{ const value = ref.deref(); return value === undefined ? null : value; }")

public actual class WeakRef<T : Any> actual constructor(referred: T) {

    private var ref: JsAny? = newWeakRefOrNull(referred.toJsReference())
    private var strong: T? = if (ref == null) referred else null

    // toJsReference() gives a Kotlin object itself, but unwraps a JavaScript object such as an
    // HTMLElement. As Any, both come back as they were. JsReference.get() rejects the second kind.
    @Suppress("UNCHECKED_CAST")
    public actual fun get(): T? = strong ?: (ref?.let { deref(it) } as Any?) as T?

    public actual fun clear() {
        ref = null
        strong = null
    }

    public actual companion object {
        public actual val isWeakSupported: Boolean = newWeakRefOrNull(Any().toJsReference()) != null
    }
}
