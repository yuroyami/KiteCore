/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.text

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The number of rows of the table. */
internal const val TYPED_FORMAT_TABLE_SIZE: Int = 2_000

/**
 * Compares every conversion with a table from java.util.Formatter of JDK 21, on every target that
 * runs tests. Each row holds a pattern, one typed argument and the output. It has no `%s` or `%h`
 * of a floating-point number, and no `%x` or `%o` of a negative Byte or Short, because these
 * depend on the runtime. FloatFormatTableGeneratorJvmTest writes the table.
 */
class TypedFormatTableTest {

    @Test
    fun everyRowMatchesJava() {
        val rows = typedFormatTable.flatMap { it.lines() }.filter { it.isNotEmpty() }
        assertEquals(TYPED_FORMAT_TABLE_SIZE, rows.size)
        val mismatches = mutableListOf<String>()
        for (row in rows) {
            val (pattern, argument, bracketed) = row.split('\t')
            // The brackets keep an editor from removing spaces at the end of a line.
            val java = bracketed.removeSurrounding("[", "]")
            val kite = pattern.format(decodeTypedArgument(argument))
            if (kite != java) mismatches += "\"$pattern\" $argument: java=\"$java\" kite=\"$kite\""
        }
        assertTrue(mismatches.isEmpty(), "${mismatches.size} mismatches, first ones:\n" + mismatches.take(20).joinToString("\n"))
    }
}

/** Reads an argument of the table: the name of the type, a colon and the value. */
internal fun decodeTypedArgument(text: String): Any? {
    val value = text.substringAfter(':')
    return when (val type = text.substringBefore(':')) {
        "Byte" -> value.toByte()
        "Short" -> value.toShort()
        "Int" -> value.toInt()
        "Long" -> value.toLong()
        "Float" -> Float.fromBits(value.toUInt(16).toInt())
        "Double" -> Double.fromBits(value.toULong(16).toLong())
        "Char" -> value.toInt().toChar()
        "Boolean" -> value == "true"
        "String" -> value
        "null" -> null
        else -> error("unknown type $type")
    }
}
