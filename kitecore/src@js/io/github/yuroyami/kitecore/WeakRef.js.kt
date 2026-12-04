/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

// Kotlin/JS objects are JS objects, so the ES2021 `WeakRef` holds them directly.
// Feature-detect it; on a pre-ES2021 runtime fall back to a strong hold and
// report isWeakSupported = false. JS primitives (strings, numbers, booleans) are not
// valid WeakRef targets, so the type test below falls back to a strong hold for
// those referents.
private val hasWeakRef: Boolean = js("typeof WeakRef !== 'undefined'")

private fun newWeakRefOrNull(o: Any): dynamic =
    js("(typeof o === 'object' || typeof o === 'function') ? new WeakRef(o) : null")

public actual class WeakRef<T : Any> actual constructor(referred: T) {

    private var cleared = false
    private val ref: dynamic = if (hasWeakRef) newWeakRefOrNull(referred) else null
    private var strong: T? = if (ref == null) referred else null

    public actual fun get(): T? {
        if (cleared) return null
        strong?.let { return it }
        // deref() returns undefined after a collection. `== null` is true for undefined too.
        val value: dynamic = ref.deref()
        @Suppress("UNCHECKED_CAST")
        return if (value == null) null else value as T
    }

    public actual fun clear() {
        cleared = true
        strong = null
    }

    public actual companion object {
        public actual val isWeakSupported: Boolean = hasWeakRef
    }
}
