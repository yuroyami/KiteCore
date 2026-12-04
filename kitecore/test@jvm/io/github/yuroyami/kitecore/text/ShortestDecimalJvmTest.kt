/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.text

import io.github.yuroyami.kitecore.text.format as kiteFormat
import java.util.Locale
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** Compares the shortest decimal with the JVM formatter. `%.16e` prints all 17 digits. */
class ShortestDecimalJvmTest {

    private fun assertSameAsJava(value: Double) {
        val java = String.format(Locale.ROOT, "%.16e", value)
        assertEquals(java, "%.16e".kiteFormat(value), "bits ${value.toBits().toString(16)}")
    }

    @Test
    fun edgeCasesPrintTheDigitsOfTheJvmFormatter() {
        for (value in shortestDecimalEdgeCases()) assertSameAsJava(value)
    }

    @Test
    fun randomDoublesPrintTheDigitsOfTheJvmFormatter() {
        val random = Random(2026)
        repeat(200_000) {
            val bits = random.nextLong()
            if (((bits ushr 52) and 0x7ffL) != 0x7ffL) assertSameAsJava(Double.fromBits(bits))
        }
        repeat(100_000) { assertSameAsJava(random.nextDouble() * 1000) }
    }
}
