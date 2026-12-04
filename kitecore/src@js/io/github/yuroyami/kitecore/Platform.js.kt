/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

internal actual val currentPlatform: Platform = Platform(
    name = "JS",
    osVersion = jsOsVersion(),
    deviceModel = jsDeviceModel(),
    family = PlatformFamily.JS,
)

// Node defines a global navigator since version 21, so the Node check comes first.
private fun jsOsVersion(): String = js(
    """(typeof process !== 'undefined' && process.versions && process.versions.node) ? 'Node ' + process.version
    : (typeof navigator !== 'undefined' && navigator.userAgent) ? navigator.userAgent
    : ''"""
)

private fun jsDeviceModel(): String = js(
    """(typeof process !== 'undefined' && process.versions && process.versions.node) ? (process.platform + ' ' + process.arch)
    : (typeof navigator !== 'undefined' && navigator.userAgentData && navigator.userAgentData.platform) ? navigator.userAgentData.platform
    : (typeof navigator !== 'undefined' && navigator.platform) ? navigator.platform
    : ''"""
)
