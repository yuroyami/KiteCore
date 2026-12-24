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

// Node defines a global navigator since version 21, so the navigator comes last. Bun and Deno also
// define process.versions.node, so they come before Node. Internal, so that a test can fake a runtime.
internal fun wasmOsVersion(): String = js(
    """(typeof Deno !== 'undefined' && Deno && Deno.version && Deno.version.deno) ? 'Deno v' + Deno.version.deno
    : (typeof process !== 'undefined' && process && process.versions && process.versions.bun) ? 'Bun v' + process.versions.bun
    : (typeof process !== 'undefined' && process && process.versions && process.versions.node) ? 'Node ' + process.version
    : (typeof navigator !== 'undefined' && navigator && navigator.userAgent) ? navigator.userAgent
    : ''"""
)

internal fun wasmDeviceModel(): String = js(
    """(typeof process !== 'undefined' && process && process.versions && process.versions.node) ? (process.platform + ' ' + process.arch)
    : (typeof navigator !== 'undefined' && navigator && navigator.userAgentData && navigator.userAgentData.platform) ? navigator.userAgentData.platform
    : (typeof navigator !== 'undefined' && navigator && navigator.platform) ? navigator.platform
    : ''"""
)
