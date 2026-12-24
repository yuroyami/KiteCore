/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

// The class that held ioDispatcher in the JVM artifact up to 0.3.1. Code that was compiled
// against those versions still calls it.
@file:JvmName("IoDispatcher_jvmKt")

package io.github.yuroyami.kitecore

import kotlinx.coroutines.CoroutineDispatcher

@Deprecated("Only for code that was compiled against KiteCore 0.3.1 or older.", level = DeprecationLevel.HIDDEN)
@JvmName("getIoDispatcher")
public fun ioDispatcherOfJvmArtifact(): CoroutineDispatcher = ioDispatcher

@Deprecated("Only for code that was compiled against KiteCore 0.3.1 or older.", level = DeprecationLevel.HIDDEN)
@JvmName("installIoDispatcher")
public fun installIoDispatcherOfJvmArtifact(dispatcher: CoroutineDispatcher): Unit = installIoDispatcher(dispatcher)
