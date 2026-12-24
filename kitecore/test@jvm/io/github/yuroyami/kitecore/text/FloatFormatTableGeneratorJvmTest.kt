/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.text.consumer

import io.github.yuroyami.kitecore.text.FLOAT_FORMAT_TABLE_PATTERNS
import io.github.yuroyami.kitecore.text.FLOAT_FORMAT_TABLE_SIZE
import io.github.yuroyami.kitecore.text.TYPED_FORMAT_TABLE_SIZE
import io.github.yuroyami.kitecore.text.decodeTypedArgument
import java.io.File
import java.util.Locale
import kotlin.math.pow
import kotlin.random.Random
import kotlin.test.Test

/**
 * Writes the tables of FloatFormatTableTest and TypedFormatTableTest from java.util.Formatter. It runs only when the
 * environment variable KITECORE_WRITE_FORMAT_TABLE is set, and it must run on JDK 21 or later:
 *
 * ```
 * KITECORE_WRITE_FORMAT_TABLE=1 ./kotlin test -p jvm --include-module kitecore \
 *     --include-classes='io.github.yuroyami.kitecore.text.consumer.FloatFormatTableGeneratorJvmTest'
 * ```
 */
class FloatFormatTableGeneratorJvmTest {

    @Test
    fun writeTable() {
        if (System.getenv("KITECORE_WRITE_FORMAT_TABLE") == null) return
        val random = Random(42)
        val rows = ArrayList<String>(FLOAT_FORMAT_TABLE_SIZE)
        while (rows.size < FLOAT_FORMAT_TABLE_SIZE) {
            val bits = random.nextLong()
            val value = Double.fromBits(bits)
            if (value.isNaN()) continue
            val outputs = FLOAT_FORMAT_TABLE_PATTERNS.map { String.format(Locale.ROOT, it, value) }
            check(outputs.none { '\t' in it || '\n' in it || '"' in it || '$' in it || '\\' in it })
            rows += (listOf(bits.toULong().toString(16)) + outputs).joinToString("\t")
        }
        rows.chunked(FLOAT_FORMAT_TABLE_SIZE / 2).forEachIndexed { index, part ->
            directory.resolve("FloatFormatTable${index + 1}.kt").writeText(
                tableFile("floatFormatTable${index + 1}", "the bits of the double in hexadecimal, then the output of each pattern", part),
            )
        }
    }

    @Test
    fun writeTypedTable() {
        if (System.getenv("KITECORE_WRITE_FORMAT_TABLE") == null) return
        val random = Random(78)
        val rows = LinkedHashSet<String>()
        while (rows.size < TYPED_FORMAT_TABLE_SIZE) {
            val conversion = "bBhHsScCdddoxXeEfffgGaA"[random.nextInt(23)]
            val pattern = typedPattern(conversion, random)
            val argument = typedArgument(conversion, random)
            val output = String.format(Locale.ROOT, pattern, decodeTypedArgument(argument))
            val row = "$pattern\t$argument\t[$output]"
            // These would need an escape in the raw string literals of the table.
            if (row.none { it == '"' || it == '$' }) rows += row
        }
        directory.resolve("TypedFormatTable.kt").writeText(
            tableFile("typedFormatTable", "a pattern, one argument with its type, then the output", rows.toList()),
        )
    }

    private fun typedPattern(conversion: Char, random: Random): String {
        val allowedFlags = when (conversion.lowercaseChar()) {
            'd' -> "-+ 0,("
            'o', 'x' -> "-#0"
            'e' -> "-#+ 0("
            'f' -> "-#+ 0,("
            'g' -> "-+ 0,("
            'a' -> "-#+ 0"
            else -> "-"
        }
        val flags = buildSet { repeat(random.nextInt(3)) { add(allowedFlags.random(random)) } }.toMutableSet()
        if ('-' in flags) flags -= '0'
        if ('+' in flags) flags -= ' '
        return buildString {
            append('%')
            flags.forEach { append(it) }
            if ('-' in flags || '0' in flags || random.nextInt(3) == 0) append(1 + random.nextInt(20))
            if (random.nextInt(3) > 0 && conversion !in "dxXocC") append('.').append(random.nextInt(8))
            append(conversion)
        }
    }

    private fun typedArgument(conversion: Char, random: Random): String {
        if (random.nextInt(25) == 0) return "null:"
        val bits = random.nextLong()
        val integral = listOf(
            "Byte:${bits.toByte()}", "Short:${bits.toShort()}", "Int:${bits.toInt()}", "Long:$bits",
            "Int:${random.nextInt(-20, 21)}", "Int:0", "Long:0", "Long:${Long.MIN_VALUE}", "Int:${Int.MIN_VALUE}",
        )
        val text = listOf("String:", "String:kite", "String:Hello World", "String:stra\u00dfe", "Boolean:true", "Boolean:false", "Int:${bits.toInt()}")
        return when (conversion.lowercaseChar()) {
            'd' -> integral.random(random)
            'o', 'x' -> integral.filterNot { it.startsWith("Byte:-") || it.startsWith("Short:-") }.random(random)
            'c' -> listOf("Char:${random.nextInt(33, 127)}", "Int:${random.nextInt(97, 123)}", "Int:128578").random(random)
            'b', 's', 'h' -> text.random(random)
            else -> {
                val value = (random.nextDouble() - 0.5) * 10.0.pow(random.nextInt(-6, 12))
                val double = listOf(value, value, value, Math.rint(value * 8) / 8, 0.0, -0.0, 0.5, 9.9995, Double.NEGATIVE_INFINITY, Double.NaN).random(random)
                if (random.nextInt(3) == 0) {
                    "Float:" + double.toFloat().toRawBits().toUInt().toString(16)
                } else {
                    "Double:" + double.toRawBits().toULong().toString(16)
                }
            }
        }
    }

    // The working directory is the repository root or the module folder.
    private val directory: File
        get() = listOf("kitecore/test/io/github/yuroyami/kitecore/text", "test/io/github/yuroyami/kitecore/text")
            .map(::File).first { it.isDirectory }

    private fun tableFile(name: String, columns: String, rows: List<String>): String = buildString {
        append("/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */\n\n")
        append("// Generated by FloatFormatTableGeneratorJvmTest from java.util.Formatter of JDK 21. Do not edit.\n\n")
        append("package io.github.yuroyami.kitecore.text\n\n")
        append("// One row per line: $columns.\n")
        append("internal val $name: List<String> = listOf(\n")
        // Each literal stays far below the 64 KB limit of one JVM string constant.
        rows.chunked(100).forEach { chunk ->
            append("    \"\"\"\n")
            chunk.forEach { append(it).append('\n') }
            append("\"\"\",\n")
        }
        append(")\n")
    }
}
