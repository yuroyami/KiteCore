/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalNativeApi::class)

package io.github.yuroyami.kitecore

import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.OsFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlatformAppleTest {

    @Test
    fun theValuesAreThoseOfTheDevice() {
        val platform = Platform.current
        val isMac = kotlin.native.Platform.osFamily == OsFamily.MACOSX
        assertEquals(if (isMac) "macOS" else "iOS", platform.name)
        assertEquals(if (isMac) PlatformFamily.MACOS else PlatformFamily.IOS, platform.family)
        assertTrue(Regex("""\d+\.\d+(\.\d+)?""").matches(platform.osVersion), "osVersion: $platform")
        // A model such as "Mac14,2" or "iPhone15,3".
        assertTrue(Regex("""[A-Za-z]+\d+,\d+""").matches(platform.deviceModel), "deviceModel: $platform")
    }
}
