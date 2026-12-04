/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

private var installed: CoroutineDispatcher? = null

public actual fun installIoDispatcher(dispatcher: CoroutineDispatcher) {
    installed = dispatcher
}

public actual val ioDispatcher: CoroutineDispatcher
    get() = installed ?: Dispatchers.Default

/** Removes the installed dispatcher, so a test can restore the state that it found. */
internal fun resetIoDispatcherForTest() {
    installed = null
}
