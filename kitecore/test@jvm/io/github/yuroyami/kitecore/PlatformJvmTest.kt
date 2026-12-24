/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

import kotlin.test.Test
import kotlin.test.assertEquals

class PlatformJvmTest {

    @Test
    fun theValuesComeFromTheSystemProperties() {
        val platform = Platform.current
        assertEquals("JVM", platform.name)
        assertEquals(PlatformFamily.JVM, platform.family)
        assertEquals(System.getProperty("os.name") + " " + System.getProperty("os.version"), platform.osVersion)
        assertEquals(System.getProperty("os.arch"), platform.deviceModel)
    }
}
