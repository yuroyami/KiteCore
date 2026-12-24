/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.text

/**
 * The reference for [shortestDecimal]: it writes out every digit of the double and of the two
 * midpoints, then searches the shortest decimal between them. It is slow, but simple to check.
 */
internal fun shortestDecimalExact(value: Double): ExactDecimal {
    if (value == 0.0) return ExactDecimal("0", 0)
    val absoluteBits = value.toBits() and Long.MAX_VALUE
    val exponentBits = (absoluteBits ushr 52).toInt()
    val fraction = absoluteBits and 0x000f_ffff_ffff_ffffL
    val significand = if (exponentBits == 0) fraction else (1L shl 52) or fraction
    val binaryExponent = if (exponentBits == 0) -1074 else exponentBits - 1075
    val exact = exactDecimalOf(significand, binaryExponent)

    // The decimals that a correct parser rounds to this double lie between the two midpoints to
    // its neighbors. Below a power of two the doubles are twice as dense, so the lower midpoint
    // is closer. A decimal on a midpoint rounds to the even significand.
    val isPowerOfTwo = fraction == 0L && exponentBits > 1
    val upper = exactDecimalOf(2 * significand + 1, binaryExponent - 1)
    val lower = if (isPowerOfTwo) {
        exactDecimalOf(4 * significand - 1, binaryExponent - 2)
    } else {
        exactDecimalOf(2 * significand - 1, binaryExponent - 1)
    }
    val boundsInclusive = significand % 2L == 0L
    fun RoundedSignificant.roundsToValue(): Boolean {
        val toLower = compareDecimal(digits, exponent, lower)
        val toUpper = compareDecimal(digits, exponent, upper)
        return (toLower > 0 || (boundsInclusive && toLower == 0)) &&
            (toUpper < 0 || (boundsInclusive && toUpper == 0))
    }

    for (significantDigits in 2..17) {
        val rounded = roundedToEven(exact, significantDigits)
        if (rounded.roundsToValue()) return rounded.toExactDecimal()
        // The nearest candidate can miss the closer lower midpoint while the candidate on the
        // other side of the value is still inside.
        if (isPowerOfTwo && exact.digits.length > significantDigits) {
            val neighbor = otherNeighbor(exact, significantDigits, rounded)
            if (neighbor.roundsToValue()) return neighbor.toExactDecimal()
        }
    }
    return exact
}

/** Compares the positive decimal `digits * 10^(exponent - digits.length + 1)` with [other]. */
private fun compareDecimal(digits: String, exponent: Int, other: ExactDecimal): Int {
    val otherExponent = other.digits.length - other.scale - 1
    if (exponent != otherExponent) return exponent.compareTo(otherExponent)
    val length = maxOf(digits.length, other.digits.length)
    for (index in 0 until length) {
        val a = if (index < digits.length) digits[index] else '0'
        val b = if (index < other.digits.length) other.digits[index] else '0'
        if (a != b) return a.compareTo(b)
    }
    return 0
}

private fun RoundedSignificant.toExactDecimal(): ExactDecimal =
    ExactDecimal(digits = digits, scale = digits.length - exponent - 1)

/**
 * Returns the candidate with [significantDigits] digits on the other side of [exact] from
 * [rounded]. The two candidates are the truncated digits and the truncated digits plus one unit
 * in the last place.
 */
private fun otherNeighbor(exact: ExactDecimal, significantDigits: Int, rounded: RoundedSignificant): RoundedSignificant {
    val exponent = exact.digits.length - exact.scale - 1
    val truncated = exact.digits.substring(0, significantDigits)
    if (rounded.digits != truncated || rounded.exponent != exponent) return RoundedSignificant(truncated, exponent)
    val up = incrementDecimalString(truncated)
    return if (up.length > significantDigits) {
        RoundedSignificant("1" + "0".repeat(significantDigits - 1), exponent + 1)
    } else {
        RoundedSignificant(up, exponent)
    }
}

/** Returns the exact decimal value of `significand * 2^binaryExponent`. */
private fun exactDecimalOf(significand: Long, binaryExponent: Int): ExactDecimal {
    // significand * 2^e is an integer for e >= 0. For e < 0 it equals significand * 5^-e / 10^-e,
    // so both cases multiply an integer by a power of 2 or 5.
    val number = DecimalLimbs(significand)
    var scale = 0
    if (binaryExponent >= 0) {
        number.multiplyByPower(base = 2, exponent = binaryExponent)
    } else {
        scale = -binaryExponent
        number.multiplyByPower(base = 5, exponent = scale)
    }
    val digits = number.toDecimalString()
    var end = digits.length
    while (scale > 0 && end > 1 && digits[end - 1] == '0') {
        end--
        scale--
    }
    return ExactDecimal(if (end == digits.length) digits else digits.substring(0, end), scale)
}

private const val LIMB_BASE: Int = 10_000

/*
 * A non-negative integer as little-endian base-10000 limbs. The limbs stay small
 * enough that every step is Int arithmetic, which is fast on every target;
 * Kotlin/JS emulates Long.
 */
private class DecimalLimbs(initial: Long) {
    private var limbs = IntArray(8)
    private var size = 0

    init {
        var remaining = initial
        while (remaining > 0L) {
            append((remaining % LIMB_BASE).toInt())
            remaining /= LIMB_BASE
        }
    }

    fun multiplyByPower(base: Int, exponent: Int) {
        // The largest factors that keep limb * factor + carry below Int.MAX_VALUE: 2^17 and 5^7.
        val chunkExponent = if (base == 2) 17 else 7
        val chunkFactor = pow(base, chunkExponent)
        var remaining = exponent
        while (remaining >= chunkExponent) {
            multiply(chunkFactor)
            remaining -= chunkExponent
        }
        if (remaining > 0) multiply(pow(base, remaining))
    }

    fun toDecimalString(): String {
        if (size == 0) return "0"
        val builder = StringBuilder(size * 4)
        builder.append(limbs[size - 1])
        for (index in size - 2 downTo 0) {
            val limb = limbs[index]
            if (limb < 1000) builder.append('0')
            if (limb < 100) builder.append('0')
            if (limb < 10) builder.append('0')
            builder.append(limb)
        }
        return builder.toString()
    }

    private fun multiply(factor: Int) {
        var carry = 0
        for (index in 0 until size) {
            val product = limbs[index] * factor + carry
            limbs[index] = product % LIMB_BASE
            carry = product / LIMB_BASE
        }
        while (carry > 0) {
            append(carry % LIMB_BASE)
            carry /= LIMB_BASE
        }
    }

    private fun append(limb: Int) {
        if (size == limbs.size) limbs = limbs.copyOf(size * 2)
        limbs[size++] = limb
    }

    private fun pow(base: Int, exponent: Int): Int {
        var result = 1
        repeat(exponent) { result *= base }
        return result
    }
}

private class RoundedSignificant(val digits: String, val exponent: Int)

/** Rounds [decimal] to [significantDigits] digits. A tie goes to the even last digit. */
private fun roundedToEven(decimal: ExactDecimal, significantDigits: Int): RoundedSignificant {
    val exponent = decimal.digits.length - decimal.scale - 1
    if (decimal.digits.length <= significantDigits) {
        return RoundedSignificant(decimal.digits.padEnd(significantDigits, '0'), exponent)
    }
    val truncated = decimal.digits.substring(0, significantDigits)
    val rest = decimal.digits.substring(significantDigits)
    val isTie = rest[0] == '5' && rest.drop(1).all { it == '0' }
    val roundUp = if (isTie) (truncated.last() - '0') % 2 != 0 else rest[0] >= '5'
    if (!roundUp) return RoundedSignificant(truncated, exponent)
    val up = incrementDecimalString(truncated)
    return if (up.length > significantDigits) {
        RoundedSignificant("1" + "0".repeat(significantDigits - 1), exponent + 1)
    } else {
        RoundedSignificant(up, exponent)
    }
}

private fun incrementDecimalString(value: String): String {
    val kept = value.trimEnd('9')
    val nines = value.length - kept.length
    if (kept.isEmpty()) return "1" + "0".repeat(nines)
    return kept.dropLast(1) + (kept.last() + 1) + "0".repeat(nines)
}
