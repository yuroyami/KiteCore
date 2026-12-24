/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

import android.os.Build
import kotlin.test.Test
import kotlin.test.assertEquals

class PlatformAndroidTest {

    // A host test has no device, so the values of Build can be null or 0.
    @Test
    fun theValuesComeFromTheBuildClass() {
        val platform = Platform.current
        assertEquals("Android", platform.name)
        assertEquals(PlatformFamily.ANDROID, platform.family)
        assertEquals("${Build.VERSION.RELEASE.orEmpty()} (API ${Build.VERSION.SDK_INT})".trim(), platform.osVersion)
        assertEquals("${Build.MANUFACTURER.orEmpty()} ${Build.MODEL.orEmpty()}".trim(), platform.deviceModel)
    }
}
