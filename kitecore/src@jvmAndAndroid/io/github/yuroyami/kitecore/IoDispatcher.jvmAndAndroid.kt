/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

// The JVM and the Android artifact must have the same class names, because Gradle can replace one
// with the other: code that was compiled against the JVM artifact also runs in Android apps.
@file:JvmName("IoDispatcherKt")

package io.github.yuroyami.kitecore

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

public actual val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

public actual fun installIoDispatcher(dispatcher: CoroutineDispatcher) {
    // No-op: the JVM and Android already have a real IO thread pool.
}
