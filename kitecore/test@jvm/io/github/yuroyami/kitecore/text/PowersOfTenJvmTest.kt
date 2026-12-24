/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.text

import java.math.BigInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Computes the constants of the shortest-decimal search again with exact arithmetic. */
class PowersOfTenJvmTest {

    private val two = BigInteger.TWO
    private val ten = BigInteger.TEN
    private val low63 = BigInteger.ONE.shiftLeft(63) - BigInteger.ONE

    /** floor(log2(10^p)), exact. */
    private fun exactLog2Pow10(p: Int): Int =
        if (p >= 0) ten.pow(p).bitLength() - 1 else -ten.pow(-p).bitLength()

    /** `true` when `numerator * 10^k <= denominator * 2^q`. */
    private fun powerOfTenFits(k: Int, q: Int, numerator: Long, denominator: Long): Boolean {
        val left = BigInteger.valueOf(numerator) * ten.pow(maxOf(k, 0)) * two.pow(maxOf(-q, 0))
        val right = BigInteger.valueOf(denominator) * ten.pow(maxOf(-k, 0)) * two.pow(maxOf(q, 0))
        return left <= right
    }

    @Test
    fun everyTableEntryMatchesBigInteger() {
        assertEquals((POWER_OF_TEN_MAX_EXPONENT - POWER_OF_TEN_MIN_EXPONENT + 1) * 2, POWERS_OF_TEN_126.size)
        for (p in POWER_OF_TEN_MIN_EXPONENT..POWER_OF_TEN_MAX_EXPONENT) {
            val r = exactLog2Pow10(p) - 125
            val g: BigInteger
            val exact: Boolean
            if (p >= 0) {
                val power = ten.pow(p)
                if (r <= 0) {
                    g = power.shiftLeft(-r)
                    exact = true
                } else {
                    g = power.shiftRight(r)
                    exact = power.and(BigInteger.ONE.shiftLeft(r) - BigInteger.ONE).signum() == 0
                }
            } else {
                val power = ten.pow(-p)
                val numerator = BigInteger.ONE.shiftLeft(-r)
                g = numerator / power
                exact = numerator.mod(power).signum() == 0
            }
            assertEquals(126, g.bitLength(), "10^$p")
            val index = (p - POWER_OF_TEN_MIN_EXPONENT) * 2
            assertEquals(g.shiftRight(63).toLong(), POWERS_OF_TEN_126[index], "high part of 10^$p")
            assertEquals(g.and(low63).toLong(), POWERS_OF_TEN_126[index + 1], "low part of 10^$p")
            assertEquals(exact, p in 0..POWER_OF_TEN_MAX_EXACT_EXPONENT, "exactness of 10^$p")
        }
    }

    @Test
    fun theLogarithmFormulasMatchBigInteger() {
        for (p in POWER_OF_TEN_MIN_EXPONENT - 5..POWER_OF_TEN_MAX_EXPONENT + 5) {
            assertEquals(exactLog2Pow10(p), floorLog2Pow10(p), "floor(log2(10^$p))")
        }
        for (q in -1104..1000) {
            val k = floorLog10Pow2(q)
            assertTrue(powerOfTenFits(k, q, 1, 1) && !powerOfTenFits(k + 1, q, 1, 1), "floor(log10(2^$q))")
            val k34 = floorLog10ThreeQuartersPow2(q)
            assertTrue(powerOfTenFits(k34, q, 4, 3) && !powerOfTenFits(k34 + 1, q, 4, 3), "floor(log10(3/4 * 2^$q))")
        }
    }

    @Test
    fun everyDoubleExponentHasATableEntryAndASmallShift() {
        for (q in -1074..971) {
            val exponents = if (q > -1074) listOf(floorLog10Pow2(q), floorLog10ThreeQuartersPow2(q)) else listOf(floorLog10Pow2(q))
            for (k in exponents) {
                assertTrue(-k in POWER_OF_TEN_MIN_EXPONENT..POWER_OF_TEN_MAX_EXPONENT, "q=$q k=$k")
                // (4c + 2) shl shift must stay below 2^61.
                assertTrue(q + floorLog2Pow10(-k) + 2 in 2..5, "q=$q k=$k")
            }
        }
    }

    /**
     * scaledFloor needs a product `g * factor` whose lowest 127 bits are not within 2^63 of the
     * top, except for an exact power and for a division by 10^1 to 10^27. The test searches such
     * a product among all doubles and their midpoints. It uses exact arithmetic and skips no value.
     */
    @Test
    fun noProductIsTooCloseToAnInteger() {
        val modulus = BigInteger.ONE.shiftLeft(127)
        val gap = BigInteger.ONE.shiftLeft(63)
        fun search(k: Int, q: Int, significands: LongRange, offsets: List<Int>) {
            val p = -k
            if (p in 0..POWER_OF_TEN_MAX_EXACT_EXPONENT || p in -27..-1) return
            val index = (p - POWER_OF_TEN_MIN_EXPONENT) * 2
            val g = BigInteger.valueOf(POWERS_OF_TEN_126[index]).shiftLeft(63) + BigInteger.valueOf(POWERS_OF_TEN_126[index + 1])
            val scaled = g.shiftLeft(q + floorLog2Pow10(p) + 2)
            val step = scaled.shiftLeft(2).mod(modulus)
            for (offset in offsets) {
                // The product for the significand first + x is start + step * x.
                val start = scaled * (BigInteger.valueOf(significands.first).shiftLeft(2) + BigInteger.valueOf(offset.toLong()))
                val low = (modulus - gap - start).mod(modulus)
                val high = (modulus - BigInteger.ONE - start).mod(modulus)
                val ranges = if (low <= high) listOf(low to high) else listOf(low to modulus - BigInteger.ONE, BigInteger.ZERO to high)
                for ((from, to) in ranges) {
                    val x = firstMultipleInRange(step, modulus, from, to) ?: continue
                    val count = BigInteger.valueOf(significands.last - significands.first)
                    assertTrue(x > count, "q=$q significand=${significands.first} + $x offset=$offset")
                }
            }
        }
        val hidden = 1L shl 52
        search(floorLog10Pow2(-1074), -1074, 1L until hidden, listOf(0, -2, 2)) // subnormal
        for (q in -1074..971) {
            search(floorLog10Pow2(q), q, hidden until 2 * hidden, listOf(0, -2, 2))
            if (q > -1074) search(floorLog10ThreeQuartersPow2(q), q, hidden..hidden, listOf(0, -1, 2))
        }
    }

    @Test
    fun theSearchForAMultipleMatchesBruteForce() {
        for (modulus in 2..24) for (step in 0 until modulus) for (from in 0 until modulus) for (to in from until modulus) {
            val expected = (0 until modulus).firstOrNull { step * it % modulus in from..to }
            val actual = firstMultipleInRange(step.toBigInteger(), modulus.toBigInteger(), from.toBigInteger(), to.toBigInteger())
            assertEquals(expected, actual?.toInt(), "step=$step modulus=$modulus range=$from..$to")
        }
    }

    /** Returns the smallest x >= 0 with `step * x mod modulus` in [from]..[to], or `null`. */
    private fun firstMultipleInRange(step: BigInteger, modulus: BigInteger, from: BigInteger, to: BigInteger): BigInteger? {
        fun divideUp(a: BigInteger, b: BigInteger) = (a + b - BigInteger.ONE) / b
        if (from.signum() == 0) return BigInteger.ZERO
        if (step.signum() == 0) return null
        val direct = divideUp(from, step)
        if (step * direct <= to) return direct
        // No multiple before the first wrap. The number of wraps is a smaller problem of this kind.
        val wraps = firstMultipleInRange(modulus.mod(step), step, to.negate().mod(step), from.negate().mod(step)) ?: return null
        return divideUp(from + modulus * wraps, step)
    }
}
