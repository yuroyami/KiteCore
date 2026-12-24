/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

import kotlin.test.Test
import kotlin.test.assertSame
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

class IoDispatcherJvmAndAndroidTest {

    @Test
    fun ioDispatcherIsDispatchersIo() {
        assertSame(Dispatchers.IO, ioDispatcher)
    }

    @Test
    fun installIoDispatcherDoesNothing() {
        installIoDispatcher(Dispatchers.Unconfined)
        assertSame(Dispatchers.IO, ioDispatcher)
    }

    // Code that was compiled against one artifact can run with the other one, for example a JVM
    // library in an Android app. So both artifacts have the class names of both.
    @Test
    fun bothArtifactsHaveTheClassesOfBoth() {
        for (name in listOf("IoDispatcherKt", "IoDispatcher_jvmKt", "IoDispatcher_androidKt")) {
            val type = Class.forName("io.github.yuroyami.kitecore.$name")
            assertSame(Dispatchers.IO, type.getMethod("getIoDispatcher").invoke(null), name)
            type.getMethod("installIoDispatcher", CoroutineDispatcher::class.java).invoke(null, Dispatchers.Unconfined)
            assertSame(Dispatchers.IO, ioDispatcher, name)
        }
    }
}
