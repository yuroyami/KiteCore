/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.yuroyami.kitecore

import kotlin.js.ExperimentalWasmJsInterop

internal actual val currentPlatform: Platform = Platform(
    name = "Wasm",
    osVersion = wasmOsVersion(),
    deviceModel = wasmDeviceModel(),
    family = PlatformFamily.WASM,
)

// Node defines a global navigator since version 21, so the Node check comes first.
private fun wasmOsVersion(): String = js(
    """(typeof process !== 'undefined' && process.versions && process.versions.node) ? 'Node ' + process.version
    : (typeof navigator !== 'undefined' && navigator.userAgent) ? navigator.userAgent
    : ''"""
)

private fun wasmDeviceModel(): String = js(
    """(typeof process !== 'undefined' && process.versions && process.versions.node) ? (process.platform + ' ' + process.arch)
    : (typeof navigator !== 'undefined' && navigator.userAgentData && navigator.userAgentData.platform) ? navigator.userAgentData.platform
    : (typeof navigator !== 'undefined' && navigator.platform) ? navigator.platform
    : ''"""
)
