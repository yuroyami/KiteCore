/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.text.consumer

import io.github.yuroyami.kitecore.text.format as kiteFormat
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Compares every power of two with java.util.Formatter. Random bit patterns almost never give
 * a power of two, so the fuzz test cannot find a difference here.
 */
class StringFormatPowerOfTwoJvmTest {

    @Test
    fun everyPowerOfTwoMatchesJava() {
        val patterns = listOf("%.16e", "%.17g", "%.14e", "%.0f", "%.30f")
        val mismatches = mutableListOf<String>()
        for (exponent in -1074..1023) {
            val value = Math.scalb(1.0, exponent)
            for (pattern in patterns) {
                val java = String.format(Locale.ROOT, pattern, value)
                val kite = pattern.kiteFormat(value)
                if (java != kite) mismatches += "2^$exponent \"$pattern\": java=\"$java\" kite=\"$kite\""
            }
        }
        assertTrue(
            mismatches.isEmpty(),
            "${mismatches.size} mismatches with java.util.Formatter, first ones:\n" + mismatches.take(20).joinToString("\n"),
        )
    }
}
