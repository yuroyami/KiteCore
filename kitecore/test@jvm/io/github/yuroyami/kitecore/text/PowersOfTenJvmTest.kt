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
}
