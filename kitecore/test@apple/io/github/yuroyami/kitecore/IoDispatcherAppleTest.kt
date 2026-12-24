/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

import kotlin.test.Test
import kotlin.test.assertSame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO

class IoDispatcherAppleTest {

    @Test
    fun ioDispatcherIsDispatchersIo() {
        assertSame(Dispatchers.IO, ioDispatcher)
    }

    @Test
    fun installIoDispatcherDoesNothing() {
        installIoDispatcher(Dispatchers.Unconfined)
        assertSame(Dispatchers.IO, ioDispatcher)
    }
}
