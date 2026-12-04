/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.text

/*
 * The shortest decimal of a Double, as java.util.Formatter of JDK 21 and later defines it:
 *
 * 1. Take the decimals that a correct parser rounds to the double. They lie between the midpoints
 *    to the two neighbor doubles. The midpoints belong to the range when the significand is even.
 * 2. Of these, take the decimals with the fewest digits. A decimal counts as two digits at least.
 * 3. Of these, take the decimal closest to the double. On a tie, take the even last digit.
 *
 * The search follows the Schubfach method (Raffaello Giulietti, "The Schubfach way to render
 * doubles", 2020). For the double c * 2^q, take k = floor(log10(2^q)). The range is then narrower
 * than 10^(k+1) and at least as wide as 10^k. So it holds at most one multiple of 10^(k+1) and at
 * least one multiple of 10^k, and four candidates decide: the multiples of 10^(k+1) and of 10^k
 * directly below and above the double.
 *
 * The double and the two midpoints are multiplied by 10^-k with the 126-bit powers of
 * POWERS_OF_TEN_126. A power that the table rounds down gives a product that is a little too
 * small. scaledFloor notices when that error could change the integer part. It then either knows
 * the true product (see there) or gives up, and shortestDecimal takes the exact path. So no
 * result depends on an error bound of the table.
 */

private const val FRACTION_MASK: Long = 0x000f_ffff_ffff_ffffL
private const val LOW_32_BITS: Long = 0xffff_ffffL
private const val LOW_63_BITS: Long = Long.MAX_VALUE

// For a division by 10^k with k up to 27, a quotient that is not an integer is at least 5^-27
// away from every integer. That is more than the 2^-64 that scaledFloor can resolve.
private const val MAX_DIVISOR_EXPONENT: Int = 27

/** Returns the shortest decimal of [value], which is finite. The sign is ignored. */
internal fun shortestDecimal(value: Double): ExactDecimal {
    if (value == 0.0) return ExactDecimal("0", 0)
    return shortestDecimalFast(value) ?: shortestDecimalExact(value)
}

/**
 * Returns the shortest decimal of a finite, non-zero [value] with 64-bit arithmetic, or `null`
 * when only the exact path can decide.
 */
internal fun shortestDecimalFast(value: Double): ExactDecimal? {
    val bits = value.toBits() and Long.MAX_VALUE
    val exponentBits = (bits ushr 52).toInt()
    val fraction = bits and FRACTION_MASK
    val c: Long
    val q: Int
    if (exponentBits == 0) {
        // The range of the two smallest doubles holds decimals with one digit. Rule 2 then asks
        // for the closest decimal with two digits: 4.9e-324 and 9.9e-324.
        if (fraction == 1L) return ExactDecimal("49", 325)
        if (fraction == 2L) return ExactDecimal("99", 325)
        c = fraction
        q = -1074
    } else {
        c = fraction or (1L shl 52)
        q = exponentBits - 1075
    }

    // Below a power of two the doubles are twice as dense, so the lower midpoint is closer.
    val closerLowerMidpoint = fraction == 0L && exponentBits > 1
    val k = if (closerLowerMidpoint) floorLog10ThreeQuartersPow2(q) else floorLog10Pow2(q)
    val p = -k
    val index = (p - POWER_OF_TEN_MIN_EXPONENT) * 2
    val g1 = POWERS_OF_TEN_126[index]
    val g0 = POWERS_OF_TEN_126[index + 1]
    val exactPower = p in 0..POWER_OF_TEN_MAX_EXACT_EXPONENT
    val nearIntegerIsInteger = p in -MAX_DIVISOR_EXPONENT..-1
    // With this shift, scaledFloor(x) is 4 * x * 2^q * 10^p for x = c and for the midpoints.
    val shift = q + floorLog2Pow10(p) + 2
    val fourC = c shl 2
    val scaledValue = scaledFloor(g1, g0, fourC shl shift, exactPower, nearIntegerIsInteger)
    val scaledLower = scaledFloor(g1, g0, (if (closerLowerMidpoint) fourC - 1 else fourC - 2) shl shift, exactPower, nearIntegerIsInteger)
    val scaledUpper = scaledFloor(g1, g0, (fourC + 2) shl shift, exactPower, nearIntegerIsInteger)
    if ((scaledValue or scaledLower or scaledUpper) < 0L) return null

    val midpointsIncluded = (c and 1L) == 0L
    val valueFloor = scaledValue ushr 1
    val lowerFloor = scaledLower ushr 1
    val lowerIsInteger = (scaledLower and 1L) == 0L
    val upperFloor = scaledUpper ushr 1
    val upperIsInteger = (scaledUpper and 1L) == 0L

    // A candidate d stands for d * 10^k. The scaled numbers carry a factor of 4.
    fun isAboveLower(d: Long): Boolean =
        if (midpointsIncluded && lowerIsInteger) (d shl 2) >= lowerFloor else (d shl 2) > lowerFloor
    fun isBelowUpper(d: Long): Boolean =
        if (midpointsIncluded || !upperIsInteger) (d shl 2) <= upperFloor else (d shl 2) < upperFloor

    val below = valueFloor ushr 2
    if (below >= 100L) {
        // One digit less: the multiples of 10^(k+1) around the double.
        val shortBelow = below / 10L * 10L
        val shortAbove = shortBelow + 10L
        val belowFits = isAboveLower(shortBelow)
        val aboveFits = isBelowUpper(shortAbove)
        if (belowFits != aboveFits) return decimalOf(if (belowFits) shortBelow else shortAbove, k)
        if (belowFits) return null // Both cannot fit. Let the exact path decide.
    }
    val above = below + 1L
    val belowFits = isAboveLower(below)
    val aboveFits = isBelowUpper(above)
    val chosen = when {
        belowFits && aboveFits -> {
            // Compare the double with the middle of the two candidates, which is 4 * below + 2.
            val quarter = valueFloor and 3L
            val valueIsInteger = (scaledValue and 1L) == 0L
            val isTie = quarter == 2L && valueIsInteger
            if (quarter < 2L || (isTie && (below and 1L) == 0L)) below else above
        }
        belowFits -> below
        aboveFits -> above
        else -> return null // One of them always fits. Let the exact path decide.
    }
    return decimalOf(chosen, k)
}

/** Returns [units] * 10^[k] without trailing zeros, but with two digits at least. */
private fun decimalOf(units: Long, k: Int): ExactDecimal {
    var digits = units
    var exponent = k
    while (digits >= 100L && digits % 10L == 0L) {
        digits /= 10L
        exponent++
    }
    return ExactDecimal(digits.toString(), -exponent)
}

/**
 * Multiplies [factor] by the power of ten `g1 * 2^63 + g0` and divides by 2^127.
 *
 * Returns twice the integer part of the true product, plus 1 when the true product is not an
 * integer. Returns -1 when it cannot tell.
 *
 * [factor] is below 2^61, and [g1] and [g0] are below 2^63. [exactPower] says that the table
 * entry is exact. [nearIntegerIsInteger] says that the power is 10^-k with k from 1 to 27.
 */
private fun scaledFloor(g1: Long, g0: Long, factor: Long, exactPower: Boolean, nearIntegerIsInteger: Boolean): Long {
    // product / 2^127 = highA + (lowA + 2 * highB + lowB / 2^63) / 2^64
    val highA = multiplyHigh(g1, factor)
    val lowA = g1 * factor
    val highB = multiplyHigh(g0, factor)
    val lowB = g0 * factor
    val sum = lowA + (highB shl 1) + (lowB ushr 63)
    // The added part is below 2^62, so the sum wrapped around exactly when it is below lowA as unsigned.
    val carry = if ((sum xor Long.MIN_VALUE) < (lowA xor Long.MIN_VALUE)) 1L else 0L
    val integerPart = highA + carry
    if (exactPower) {
        val isInteger = sum == 0L && (lowB and LOW_63_BITS) == 0L
        return (integerPart shl 1) or (if (isInteger) 0L else 1L)
    }
    // The true power is larger than the table entry by less than one unit. That adds less than
    // 2^-66 to the product, so the integer part can only change when every bit of `sum` is set.
    if (sum != -1L) return (integerPart shl 1) or 1L
    // The true product is now within 2^-64 of the next integer. A division by 10^k with k up
    // to 27 cannot come that close without being that integer.
    if (nearIntegerIsInteger) return (integerPart + 1L) shl 1
    return -1L
}

/** Returns the high 64 bits of x * y, for x and y from 0 to Long.MAX_VALUE. */
private fun multiplyHigh(x: Long, y: Long): Long {
    val x0 = x and LOW_32_BITS
    val x1 = x ushr 32
    val y0 = y and LOW_32_BITS
    val y1 = y ushr 32
    val low = x0 * y0
    val middle1 = x1 * y0 + (low ushr 32)
    val middle2 = (middle1 and LOW_32_BITS) + x0 * y1
    return x1 * y1 + (middle1 ushr 32) + (middle2 ushr 32)
}

// The three functions below use integer multiplication for a logarithm. Each one was compared
// with exact arithmetic for every exponent that a Double can produce, and PowersOfTenJvmTest
// compares them again.

/** Returns floor(log10(2^[q])). */
internal fun floorLog10Pow2(q: Int): Int = ((q * 661_971_961_083L) shr 41).toInt()

/** Returns floor(log10(3/4 * 2^[q])). */
internal fun floorLog10ThreeQuartersPow2(q: Int): Int = ((q * 661_971_961_083L - 274_743_187_320L) shr 41).toInt()

/** Returns floor(log2(10^[p])). */
internal fun floorLog2Pow10(p: Int): Int = ((p * 913_124_641_741L) shr 38).toInt()
