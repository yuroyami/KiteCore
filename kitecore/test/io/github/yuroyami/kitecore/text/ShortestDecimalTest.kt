/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.text

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Doubles where the shortest-decimal search is most likely to go wrong. */
internal fun shortestDecimalEdgeCases(): List<Double> = buildList {
    fun addWithNeighbors(value: Double) {
        val bits = value.toBits()
        for (delta in -2L..2L) {
            val neighbor = Double.fromBits(bits + delta)
            if (neighbor.isFinite() && neighbor > 0.0) add(neighbor)
        }
    }
    // Every power of two, with its neighbors. Below a power of two the doubles are twice as dense.
    for (exponent in -1074..1023) {
        val bits = if (exponent >= -1022) (exponent + 1023).toLong() shl 52 else 1L shl (exponent + 1074)
        addWithNeighbors(Double.fromBits(bits))
    }
    // The smallest subnormals. Their range is wide compared with their value.
    for (significand in 1L..2000L) add(Double.fromBits(significand))
    // Every power of ten, with its neighbors.
    for (exponent in -323..308) addWithNeighbors("1e$exponent".toDouble())
    // Short decimals. The large ones are integers that a power of ten divides, so a scaled
    // midpoint or the scaled double is an integer although the table entry is rounded down.
    for (digits in 1..999) {
        for (exponent in -30..40 step 2) add("${digits}e$exponent".toDouble())
    }
    // Small integers and halves.
    for (integer in 1..5000) {
        add(integer.toDouble())
        add(integer + 0.5)
    }
    addWithNeighbors(Double.MAX_VALUE)
    addWithNeighbors(Double.fromBits(1L shl 52)) // the smallest normal double
    // A Float argument is widened to Double before it is formatted.
    val random = Random(11)
    repeat(2000) { add(random.nextFloat().toDouble()) }
    add(0.1f.toDouble())
}

class ShortestDecimalTest {

    @Test
    fun zeroHasOneDigit() {
        assertEquals(ExactDecimal("0", 0), shortestDecimal(0.0))
        assertEquals(ExactDecimal("0", 0), shortestDecimal(-0.0))
    }

    @Test
    fun knownValues() {
        assertEquals(ExactDecimal("20", 1), shortestDecimal(2.0))
        assertEquals(ExactDecimal("15", 1), shortestDecimal(1.5))
        assertEquals(ExactDecimal("10", -22), shortestDecimal(1e23))
        assertEquals(ExactDecimal("49", 325), shortestDecimal(Double.MIN_VALUE))
        assertEquals(ExactDecimal("17976931348623157", -292), shortestDecimal(Double.MAX_VALUE))
        // 0.1f widened to Double. Kotlin/JS keeps a Float at Double precision, so 0.1f.toDouble() is 0.1 there.
        assertEquals(ExactDecimal("10000000149011612", 17), shortestDecimal(Double.fromBits(0x3FB99999A0000000L)))
        assertEquals(ExactDecimal("15", 1), shortestDecimal(-1.5))
    }

    @Test
    fun theFastPathMatchesTheExactPathOnEdgeCases() {
        for (value in shortestDecimalEdgeCases()) assertSamePaths(value)
    }

    @Test
    fun theFastPathMatchesTheExactPathOnRandomDoubles() {
        val random = Random(7)
        repeat(20_000) {
            // Random bits give every binary exponent the same weight. Skip infinity and NaN.
            val bits = random.nextLong() and Long.MAX_VALUE
            if ((bits ushr 52) != 0x7ffL && bits != 0L) assertSamePaths(Double.fromBits(bits))
        }
        repeat(20_000) { assertSamePaths(random.nextDouble() * 1000) }
    }

    @Test
    fun theFastPathMatchesTheExactPathOnLargeIntegers() {
        // Doubles from 2^56 to 2^145 are integers, and the search divides them by 10^1 to 10^27.
        // A quotient that is an integer needs the extra rule of scaledFloor.
        val random = Random(13)
        repeat(20_000) {
            val exponentBits = (1023 + 56 + random.nextInt(90)).toLong()
            // Many zero bits at the end make the significand divisible by more powers of two and five.
            val significand = (random.nextLong() and 0x000f_ffff_ffff_ffffL) and (-1L shl random.nextInt(40))
            assertSamePaths(Double.fromBits((exponentBits shl 52) or significand))
        }
    }

    private fun assertSamePaths(value: Double) {
        if (value == 0.0) return
        val fast = shortestDecimalFast(value)
        assertNotNull(fast, "the fast path gave up for bits ${value.toBits().toString(16)}")
        assertEquals(shortestDecimalExact(value), fast, "bits ${value.toBits().toString(16)}")
    }
}
