/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The patterns of the table, in the order of its columns. */
internal val FLOAT_FORMAT_TABLE_PATTERNS: List<String> = listOf("%.16e", "%.17g", "%.3f", "%a")

/** The number of rows of the table. */
internal const val FLOAT_FORMAT_TABLE_SIZE: Int = 2_000

/**
 * Compares the floating-point conversions with a table from java.util.Formatter of JDK 21, on
 * every target that runs tests. The table holds random bit patterns, so it covers the whole
 * exponent range. FloatFormatTableGeneratorJvmTest writes it.
 */
class FloatFormatTableTest {

    @Test
    fun everyRowMatchesJava() {
        val rows = (floatFormatTable1 + floatFormatTable2).flatMap { it.lines() }.filter { it.isNotEmpty() }
        assertEquals(FLOAT_FORMAT_TABLE_SIZE, rows.size)
        val mismatches = mutableListOf<String>()
        for (row in rows) {
            val columns = row.split('\t')
            val value = Double.fromBits(columns[0].toULong(16).toLong())
            FLOAT_FORMAT_TABLE_PATTERNS.forEachIndexed { index, pattern ->
                val kite = pattern.format(value)
                if (kite != columns[index + 1]) mismatches += "0x${columns[0]} \"$pattern\": java=\"${columns[index + 1]}\" kite=\"$kite\""
            }
        }
        assertTrue(mismatches.isEmpty(), "${mismatches.size} mismatches, first ones:\n" + mismatches.take(20).joinToString("\n"))
    }
}
