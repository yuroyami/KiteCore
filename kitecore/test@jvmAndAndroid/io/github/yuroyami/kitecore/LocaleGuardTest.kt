/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

class LocaleGuardTest {

    // Kotlin code cannot call the guard, so this looks it up. The class name is part of the ABI.
    @Test
    fun theGuardFormatsWithTheLocale() {
        val guard = Class.forName("io.github.yuroyami.kitecore.text.Formatter_jvmKt")
            .getMethod("format", String::class.java, Locale::class.java, Array<Any>::class.java)
        assertEquals("1,50", guard.invoke(null, "%.2f", Locale.GERMANY, arrayOf<Any>(1.5)))
        assertEquals("1,50", String.format(Locale.GERMANY, "%.2f", 1.5))
    }
}
