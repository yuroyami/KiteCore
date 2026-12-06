/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore.text

/**
 * Thrown by [format] when the pattern is invalid or an argument does not fit it.
 *
 * Typical causes: an unknown conversion such as `%q`, a missing argument, a flag that
 * the conversion does not accept, a `%t` date conversion, or a value of the wrong type,
 * such as a `String` for `%d`. Fix the pattern or the argument. The message names the
 * problem and the part of the pattern that causes it.
 *
 * On the JVM, `java.util.Formatter` throws many `IllegalFormatException` subclasses.
 * Those types do not exist in common code, so KiteCore uses this one type.
 */
public class StringFormatException public constructor(message: String) : IllegalArgumentException(message)

/**
 * Formats [args] into this pattern, with Java's `String.format` syntax, on every target.
 *
 * The output is the output of `java.util.Formatter` of JDK 21 and later with
 * `Locale.ROOT`: `.` as the decimal point, `,` for grouping, and never the device locale.
 * On older JDKs and on Android, the formatter of the platform can differ from KiteCore
 * in the last digits of rare floating-point values.
 *
 * ### Example
 * ```kotlin
 * import io.github.yuroyami.kitecore.text.format
 *
 * "%.1f%%".format(82.75)                  // "82.8%"
 * "%-6s|%,d".format("total", 1234567)     // "total |1,234,567"
 * "%2\$s: %1\$08X".format(255, "mask")    // "mask: 000000FF"
 * ```
 *
 * ### Supported syntax
 * | Conversion | Accepts |
 * | --- | --- |
 * | `%s` `%S`, `%b` `%B`, `%h` `%H` | any value |
 * | `%c` `%C` | `Char`, or a code point as `Byte`, `Short` or `Int` |
 * | `%d` `%o` `%x` `%X` | `Byte`, `Short`, `Int`, `Long` |
 * | `%e` `%E` `%f` `%g` `%G` `%a` `%A` | `Float`, `Double` |
 * | `%%`, `%n` | no argument: a `%`, and a line feed |
 *
 * Flags, width, precision, argument indexes (`%2$s`) and "same argument again"
 * (`%<s`) work as on the JVM. A `null` argument prints `null`, or `false` for `%b`.
 *
 * ### Compared with the JVM `String.format`
 * - `%n` is always `"\n"`, also on Windows.
 * - There are no date and time conversions (`%t`), and no `BigInteger`,
 *   `BigDecimal` or `Formattable` arguments.
 * - `%s` and `%h` use the value's Kotlin `toString` and `hashCode`.
 * - JS loses the difference between `Int`, `Float` and `Double` in a
 *   `vararg Any?`. There the conversion decides: `%x` treats a small number as
 *   `Int`, and `%f` treats a number as `Double`. Pass a `Long` when you need 64 bits.
 *
 * ### Watch out
 * - Import `io.github.yuroyami.kitecore.text.format`. Without the import, common code
 *   does not compile, and JVM code silently uses the JVM version, which follows the
 *   device locale.
 * - In a file with this import, `format(Locale, ...)` does not call the JVM function. For a
 *   locale, call `java.lang.String.format(locale, pattern, ...)`. On the JVM and Android,
 *   such a call does not compile. A `Locale?` argument still compiles and prints as the
 *   first value.
 * - `%S` and the other upper-case conversions use the Unicode data of the runtime.
 *   A very new character can differ between runtimes.
 *
 * @receiver the pattern, in `java.util.Formatter` syntax.
 * @param args the values for the conversions, in order.
 * @throws StringFormatException if the pattern is invalid, an argument is missing,
 *   or an argument has the wrong type for its conversion.
 */
public fun String.format(vararg args: Any?): String = PortableStringFormatter(this, args).format()

/**
 * Formats [args] into the pattern [format]: the `String.format(pattern, args)` call shape.
 *
 * ```kotlin
 * String.format("%2\$s: %1\$08X", 255, "mask")   // "mask: 000000FF"
 * ```
 *
 * It gives the same output as `format.format(*args)`. The syntax, the differences from
 * the JVM and the import are on [String.format].
 *
 * @throws StringFormatException if the pattern is invalid, an argument is missing,
 *   or an argument has the wrong type for its conversion.
 */
public fun String.Companion.format(format: String, vararg args: Any?): String = format.format(*args)

private const val FORMAT_FLAGS: String = "-#+ 0,(<"
private const val DIGIT_CHARS: String = "0123456789abcdef"

/*
 * Kotlin/JS can report an integer-valued Float or Double as Int after it enters
 * Any, while other runtimes may erase only the small integral tags. Keep the
 * probes independent so each runtime loses only the distinctions it actually
 * cannot observe.
 */
private val SMALL_INTEGRAL_TYPES_ARE_ERASED: Boolean =
    (1.toByte() as Any)::class == (1 as Any)::class ||
        (1.toShort() as Any)::class == (1 as Any)::class
private val FLOATING_TYPES_ARE_ERASED: Boolean =
    (1.5f as Any)::class == (1.5 as Any)::class
private val INTEGRAL_AND_FLOATING_TYPES_OVERLAP: Boolean =
    (1 as Any)::class == (1.0 as Any)::class

private class PortableStringFormatter(
    private val pattern: String,
    private val arguments: Array<out Any?>,
) {
    private val output: StringBuilder = StringBuilder(pattern.length + arguments.size * 8)
    private var ordinaryArgumentIndex: Int = 0
    private var previousArgumentIndex: Int = -1

    fun format(): String {
        var index = 0
        var literalStart = 0
        while (index < pattern.length) {
            if (pattern[index] != '%') {
                index++
                continue
            }
            appendOutput(pattern, literalStart, index)
            val parsed = parseSpecifier(index)
            appendOutput(formatSpecifier(parsed.specifier))
            index = parsed.endIndex
            literalStart = index
        }
        appendOutput(pattern, literalStart, pattern.length)
        return output.toString()
    }

    private fun parseSpecifier(percentIndex: Int): ParsedSpecifier {
        var index = percentIndex + 1
        if (index >= pattern.length) fail("Incomplete format specifier at index $percentIndex.")

        var explicitArgumentIndex: Int? = null
        val possibleIndexStart = index
        while (index < pattern.length && pattern[index].isAsciiDigit()) index++
        if (index > possibleIndexStart && index < pattern.length && pattern[index] == '$') {
            explicitArgumentIndex = parsePositiveNumber(
                pattern.substring(possibleIndexStart, index),
                "argument index",
            )
            index++
        } else {
            index = possibleIndexStart
        }

        val flags = StringBuilder()
        while (index < pattern.length && pattern[index] in FORMAT_FLAGS) {
            val flag = pattern[index++]
            if (flags.indexOf(flag.toString()) >= 0) {
                fail("Duplicate format flag '$flag' in specifier starting at index $percentIndex.")
            }
            flags.append(flag)
        }

        val widthStart = index
        while (index < pattern.length && pattern[index].isAsciiDigit()) index++
        val width = if (index > widthStart) {
            parseNonNegativeNumber(pattern.substring(widthStart, index), "width")
        } else {
            null
        }

        var precision: Int? = null
        if (index < pattern.length && pattern[index] == '.') {
            index++
            val precisionStart = index
            while (index < pattern.length && pattern[index].isAsciiDigit()) index++
            if (index == precisionStart) fail("Missing precision at index $precisionStart.")
            precision = parseNonNegativeNumber(pattern.substring(precisionStart, index), "precision")
        }

        if (index >= pattern.length) fail("Incomplete format specifier at index $percentIndex.")
        val conversion = pattern[index++]
        if (conversion == 't' || conversion == 'T') {
            if (index < pattern.length) index++
            fail("Date/time conversion '$conversion' is not supported by the common formatter.")
        }
        if (conversion !in "bBhHsScCdoxXeEfgGaA%n") {
            fail("Unknown format conversion '$conversion'.")
        }

        val source = pattern.substring(percentIndex, index)
        return ParsedSpecifier(
            FormatSpecifier(
                source = source,
                explicitArgumentIndex = explicitArgumentIndex,
                flags = flags.toString(),
                width = width,
                precision = precision,
                conversion = conversion,
            ),
            index,
        )
    }

    private fun formatSpecifier(specifier: FormatSpecifier): String {
        validateSpecifier(specifier)
        if (specifier.conversion == '%') {
            return padText("%", specifier.width, specifier.hasFlag('-'))
        }
        if (specifier.conversion == 'n') return "\n"

        val argumentIndex = when {
            specifier.hasFlag('<') -> previousArgumentIndex
            specifier.explicitArgumentIndex != null -> specifier.explicitArgumentIndex - 1
            else -> ordinaryArgumentIndex++
        }
        if (argumentIndex !in arguments.indices) {
            fail("Missing argument for format specifier '${specifier.source}'.")
        }
        previousArgumentIndex = argumentIndex

        val argument = arguments[argumentIndex]
        if (argument == null) return formatNull(specifier)
        return when (specifier.conversion.lowercaseChar()) {
            'b' -> formatBoolean(specifier, argument)
            'h' -> formatHash(specifier, argument)
            's' -> formatStringValue(specifier, argument)
            'c' -> formatCharacter(specifier, argument)
            'd', 'o', 'x' -> formatIntegral(specifier, argument)
            'e', 'f', 'g', 'a' -> formatFloatingPoint(specifier, argument)
            else -> fail("Unknown format conversion '${specifier.conversion}'.")
        }
    }

    private fun validateSpecifier(specifier: FormatSpecifier) {
        val conversion = specifier.conversion.lowercaseChar()
        val flagsWithoutReuse = specifier.flags.filterNot { it == '<' }
        if (specifier.hasFlag('<') && conversion in "%n") {
            fail("Flag '<' is incompatible with conversion '${specifier.conversion}'.")
        }
        if ('+' in flagsWithoutReuse && ' ' in flagsWithoutReuse) {
            fail("Flags '+' and ' ' cannot be combined in '${specifier.source}'.")
        }
        if ('-' in flagsWithoutReuse && '0' in flagsWithoutReuse) {
            fail("Flags '-' and '0' cannot be combined in '${specifier.source}'.")
        }
        if (('-' in flagsWithoutReuse || '0' in flagsWithoutReuse) && specifier.width == null) {
            fail("A width is required by the flags in '${specifier.source}'.")
        }

        val allowedFlags = when (conversion) {
            'b', 'h', 's', 'c' -> "-"
            'd' -> "-+ 0,("
            'o', 'x' -> "-#+ 0("
            'e' -> "-#+ 0("
            'f' -> "-#+ 0,("
            'g' -> "-+ 0,("
            'a' -> "-#+ 0"
            '%' -> "-"
            'n' -> ""
            else -> ""
        }
        for (flag in flagsWithoutReuse) {
            if (flag !in allowedFlags) {
                fail("Flag '$flag' is incompatible with conversion '${specifier.conversion}'.")
            }
        }

        when (conversion) {
            'c', 'd', 'o', 'x', '%', 'n' -> {
                if (specifier.precision != null) {
                    fail("Precision is not supported by conversion '${specifier.conversion}'.")
                }
            }
        }
        if (conversion == 'n') {
            if (specifier.flags.isNotEmpty()) fail("Flags are not supported by conversion 'n'.")
            if (specifier.width != null) fail("Width is not supported by conversion 'n'.")
        }
    }

    private fun formatNull(specifier: FormatSpecifier): String {
        var value = if (specifier.conversion.lowercaseChar() == 'b') "false" else "null"
        if (specifier.precision != null && value.length > specifier.precision) {
            value = value.substring(0, specifier.precision)
        }
        if (specifier.conversion.isUpperCase()) value = value.uppercase()
        return padText(value, specifier.width, specifier.hasFlag('-'))
    }

    private fun formatBoolean(specifier: FormatSpecifier, argument: Any): String {
        val value = if (argument is Boolean) argument.toString() else "true"
        return formatGeneralText(specifier, value)
    }

    private fun formatHash(specifier: FormatSpecifier, argument: Any): String {
        val hash = argument.hashCode()
        val value = unsignedBitsToString(hash.toLong(), 32, 4)
        return formatGeneralText(specifier, value)
    }

    private fun formatStringValue(specifier: FormatSpecifier, argument: Any): String =
        formatGeneralText(specifier, argument.toString())

    private fun formatGeneralText(specifier: FormatSpecifier, rawValue: String): String {
        var value = if (specifier.precision != null && rawValue.length > specifier.precision) {
            rawValue.substring(0, specifier.precision)
        } else {
            rawValue
        }
        if (specifier.conversion.isUpperCase()) value = value.uppercase()
        return padText(value, specifier.width, specifier.hasFlag('-'))
    }

    private fun formatCharacter(specifier: FormatSpecifier, argument: Any): String {
        var value = when {
            argument is Char -> argument.toString()
            else -> characterCodePoint(argument)?.let(::codePointToString)
        } ?: fail(
            "Conversion '${specifier.conversion}' requires Char, Byte, Short, or Int, " +
                "but received ${portableTypeName(argument)}.",
        )
        if (specifier.conversion.isUpperCase()) value = value.uppercase()
        return padText(value, specifier.width, specifier.hasFlag('-'))
    }

    private fun formatIntegral(specifier: FormatSpecifier, argument: Any): String {
        if (
            specifier.conversion.lowercaseChar() in "ox" &&
            specifier.flags.any { it == '+' || it == ' ' || it == '(' }
        ) {
            fail(
                "Flags '+', ' ', and '(' are unsupported for non-null " +
                    "${specifier.conversion} arguments.",
            )
        }
        val integral = integralArgument(argument)
            ?: fail(
                "Conversion '${specifier.conversion}' requires Byte, Short, Int, or Long, " +
                    "but received ${portableTypeName(argument)}.",
            )
        return when (specifier.conversion.lowercaseChar()) {
            'd' -> formatDecimalIntegral(specifier, integral.value)
            'o' -> {
                val digits = if (integral.value < 0L) {
                    unsignedBitsToString(integral.value, integral.bitWidth, 3)
                } else {
                    integral.value.toString(8)
                }
                val prefix = if (specifier.hasFlag('#')) "0" else ""
                formatNumeric(specifier, negative = false, prefix = prefix, magnitude = digits)
            }
            'x' -> {
                var digits = if (integral.value < 0L) {
                    unsignedBitsToString(integral.value, integral.bitWidth, 4)
                } else {
                    integral.value.toString(16)
                }
                var prefix = if (specifier.hasFlag('#')) "0x" else ""
                if (specifier.conversion.isUpperCase()) {
                    digits = digits.uppercase()
                    prefix = prefix.uppercase()
                }
                formatNumeric(specifier, negative = false, prefix = prefix, magnitude = digits)
            }
            else -> fail("Unknown integral conversion '${specifier.conversion}'.")
        }
    }

    private fun formatDecimalIntegral(specifier: FormatSpecifier, value: Long): String {
        val text = value.toString()
        var magnitude = if (value < 0L) text.substring(1) else text
        if (specifier.hasFlag(',')) magnitude = groupDecimalDigits(magnitude)
        return formatNumeric(specifier, negative = value < 0L, magnitude = magnitude)
    }

    private fun formatFloatingPoint(specifier: FormatSpecifier, argument: Any): String {
        val floating = floatingArgument(argument)
            ?: fail(
                "Conversion '${specifier.conversion}' requires Float or Double, " +
                    "but received ${portableTypeName(argument)}.",
            )
        val value = floating.value
        val negative = floating.isNegative
        val lowerConversion = specifier.conversion.lowercaseChar()

        if (value.isNaN()) {
            var result = "NaN"
            if (specifier.conversion.isUpperCase()) result = result.uppercase()
            return padText(result, specifier.width, specifier.hasFlag('-'))
        }
        if (value.isInfinite()) {
            var magnitude = "Infinity"
            if (specifier.conversion.isUpperCase()) magnitude = magnitude.uppercase()
            return formatNumeric(
                specifier,
                negative = negative,
                magnitude = magnitude,
                zeroPad = false,
            )
        }

        val precision = specifier.precision
        // The digits after the point, plus up to about 340 before it, must fit in one String.
        // A larger precision would overflow the length arithmetic below.
        if (precision != null && precision > MAX_FLOATING_PRECISION) fail("Format precision is too large.")
        var prefix = ""
        var hexZeroPaddingIgnoredDigits = 0
        var magnitude = when (lowerConversion) {
            'f' -> {
                val fractionDigits = precision ?: 6
                var body = fixedDecimalMagnitude(value, fractionDigits, specifier.hasFlag('#'))
                if (specifier.hasFlag(',')) body = groupFixedDecimal(body)
                body
            }
            'e' -> scientificDecimalMagnitude(value, precision ?: 6, specifier.hasFlag('#'))
            'g' -> {
                val significantDigits = if (precision == null) 6 else maxOf(precision, 1)
                generalDecimalMagnitude(
                    value,
                    significantDigits,
                    grouping = specifier.hasFlag(','),
                )
            }
            'a' -> {
                val hexadecimal = hexadecimalMagnitude(floating, precision)
                prefix = "0x"
                hexZeroPaddingIgnoredDigits = hexadecimal.zeroPaddingIgnoredDigits
                hexadecimal.text
            }
            else -> fail("Unknown floating-point conversion '${specifier.conversion}'.")
        }
        if (specifier.conversion.isUpperCase()) {
            prefix = prefix.uppercase()
            magnitude = magnitude.uppercase()
        }
        return formatNumeric(
            specifier,
            negative = negative,
            prefix = prefix,
            magnitude = magnitude,
            hexZeroPaddingIgnoredDigits = hexZeroPaddingIgnoredDigits,
        )
    }

    private fun formatNumeric(
        specifier: FormatSpecifier,
        negative: Boolean,
        prefix: String = "",
        magnitude: String,
        zeroPad: Boolean = specifier.hasFlag('0'),
        hexZeroPaddingIgnoredDigits: Int = 0,
    ): String {
        val parentheses = negative && specifier.hasFlag('(')
        val leading = when {
            parentheses -> "("
            negative -> "-"
            specifier.hasFlag('+') -> "+"
            specifier.hasFlag(' ') -> " "
            else -> ""
        }
        val trailing = if (parentheses) ")" else ""
        val baseLength = leading.length + prefix.length + magnitude.length + trailing.length
        val width = specifier.width ?: 0
        val effectiveBaseLength = if (hexZeroPaddingIgnoredDigits > 0 && zeroPad) {
            /*
             * java.util.Formatter calculates hexadecimal zero padding as if
             * the fraction ended at its last meaningful hexadecimal digit,
             * then appends any precision-only trailing zeroes.
             */
            baseLength - hexZeroPaddingIgnoredDigits
        } else {
            baseLength
        }
        if (width <= effectiveBaseLength) return leading + prefix + magnitude + trailing

        val paddingCount = width - effectiveBaseLength
        if (paddingCount <= 0) return leading + prefix + magnitude + trailing
        val padding = if (zeroPad && !specifier.hasFlag('-')) {
            "0".repeat(paddingCount)
        } else {
            " ".repeat(paddingCount)
        }
        return when {
            specifier.hasFlag('-') -> leading + prefix + magnitude + trailing + padding
            zeroPad -> leading + prefix + padding + magnitude + trailing
            else -> padding + leading + prefix + magnitude + trailing
        }
    }

    private fun appendOutput(value: String) {
        output.append(value)
    }

    private fun appendOutput(value: String, startIndex: Int, endIndex: Int) {
        output.append(value, startIndex, endIndex)
    }
}

private data class ParsedSpecifier(
    val specifier: FormatSpecifier,
    val endIndex: Int,
)

private data class FormatSpecifier(
    val source: String,
    val explicitArgumentIndex: Int?,
    val flags: String,
    val width: Int?,
    val precision: Int?,
    val conversion: Char,
) {
    fun hasFlag(flag: Char): Boolean = flag in flags
}

private data class IntegralArgument(
    val value: Long,
    val bitWidth: Int,
)

private data class FloatingArgument(
    val value: Double,
    val isFloat: Boolean,
    val isNegative: Boolean,
)

private enum class NumericKind {
    BYTE,
    SHORT,
    INT,
    LONG,
    FLOAT,
    DOUBLE,
}

private fun numericKind(value: Any): NumericKind? {
    val type = value::class
    return when (type) {
        Byte::class -> NumericKind.BYTE
        Short::class -> NumericKind.SHORT
        Int::class -> NumericKind.INT
        Long::class -> NumericKind.LONG
        Float::class -> NumericKind.FLOAT
        Double::class -> NumericKind.DOUBLE
        else -> null
    }
}

private fun characterCodePoint(value: Any): Int? {
    val kind = numericKind(value)
    val number = value as? Number ?: return null
    if (INTEGRAL_AND_FLOATING_TYPES_OVERLAP) {
        if (kind == NumericKind.LONG || kind == null) return null
        return integralAsInt(number)?.value?.toInt()
    }
    return when (kind) {
        NumericKind.BYTE -> if (SMALL_INTEGRAL_TYPES_ARE_ERASED) number.toInt() else number.toByte().toInt()
        NumericKind.SHORT -> if (SMALL_INTEGRAL_TYPES_ARE_ERASED) number.toInt() else number.toShort().toInt()
        NumericKind.INT -> number.toInt()
        else -> null
    }
}

private fun integralArgument(value: Any): IntegralArgument? {
    val kind = numericKind(value)
    val number = value as? Number ?: return null
    if (INTEGRAL_AND_FLOATING_TYPES_OVERLAP) {
        if (kind == NumericKind.LONG || kind == null) {
            return if (kind == NumericKind.LONG) IntegralArgument(number.toLong(), 64) else null
        }
        return integralAsInt(number)
    }
    return when (kind) {
        NumericKind.BYTE -> if (SMALL_INTEGRAL_TYPES_ARE_ERASED) {
            IntegralArgument(number.toInt().toLong(), 32)
        } else {
            IntegralArgument(number.toByte().toLong(), 8)
        }
        NumericKind.SHORT -> if (SMALL_INTEGRAL_TYPES_ARE_ERASED) {
            IntegralArgument(number.toInt().toLong(), 32)
        } else {
            IntegralArgument(number.toShort().toLong(), 16)
        }
        NumericKind.INT -> IntegralArgument(number.toInt().toLong(), 32)
        NumericKind.LONG -> IntegralArgument(number.toLong(), 64)
        else -> null
    }
}

private fun integralAsInt(value: Number): IntegralArgument? {
    val number = value.toDouble()
    if (
        !number.isFinite() ||
        number % 1.0 != 0.0 ||
        number < Int.MIN_VALUE ||
        number > Int.MAX_VALUE
    ) {
        return null
    }
    return IntegralArgument(number.toInt().toLong(), 32)
}

private fun floatingArgument(value: Any): FloatingArgument? {
    val kind = numericKind(value)
    if (!INTEGRAL_AND_FLOATING_TYPES_OVERLAP && !FLOATING_TYPES_ARE_ERASED) {
        if (kind == NumericKind.FLOAT) {
            val number = (value as Number).toFloat()
            return FloatingArgument(
                value = number.toDouble(),
                isFloat = true,
                isNegative = number.toBits() < 0,
            )
        }
        if (kind != NumericKind.DOUBLE) return null
    } else if (
        kind == NumericKind.LONG ||
        kind == null ||
        (!INTEGRAL_AND_FLOATING_TYPES_OVERLAP && kind !in listOf(NumericKind.FLOAT, NumericKind.DOUBLE))
    ) {
        return null
    }
    if (!FLOATING_TYPES_ARE_ERASED && kind == NumericKind.FLOAT) {
        val number = (value as Number).toFloat()
        return FloatingArgument(
            value = number.toDouble(),
            isFloat = true,
            isNegative = number.toBits() < 0,
        )
    }
    val number = (value as Number).toDouble()
    return FloatingArgument(
        value = number,
        isFloat = false,
        isNegative = number.toBits() < 0L,
    )
}

private fun fixedDecimalMagnitude(value: Double, fractionDigits: Int, alternate: Boolean): String =
    fixedDecimalMagnitude(shortestDecimal(value), fractionDigits, alternate)

private fun fixedDecimalMagnitude(decimal: ExactDecimal, fractionDigits: Int, alternate: Boolean): String {
    val units = roundedDecimalUnits(decimal, fractionDigits)
    if (fractionDigits == 0) return if (alternate) "$units." else units
    val padded = units.padStart(fractionDigits + 1, '0')
    val point = padded.length - fractionDigits
    return padded.substring(0, point) + "." + padded.substring(point)
}

private fun scientificDecimalMagnitude(value: Double, fractionDigits: Int, alternate: Boolean): String {
    val significantDigits = fractionDigits + 1
    val rounded = roundedSignificant(shortestDecimal(value), significantDigits)
    val digits = rounded.digits.padEnd(significantDigits, '0')
    val significand = buildString(significantDigits + 1) {
        append(digits[0])
        if (fractionDigits > 0 || alternate) {
            append('.')
            if (fractionDigits > 0) append(digits, 1, significantDigits)
        }
    }
    return significand + decimalExponent(rounded.exponent)
}

private fun generalDecimalMagnitude(value: Double, significantDigits: Int, grouping: Boolean): String {
    val decimal = shortestDecimal(value)
    val rounded = roundedSignificant(decimal, significantDigits)
    return if (rounded.exponent < -4 || rounded.exponent >= significantDigits) {
        val digits = rounded.digits.padEnd(significantDigits, '0')
        buildString(significantDigits + 7) {
            append(digits[0])
            if (significantDigits > 1) {
                append('.')
                append(digits, 1, significantDigits)
            }
            append(decimalExponent(rounded.exponent))
        }
    } else {
        val fractionDigits = significantDigits - rounded.exponent - 1
        // Reuse the shortest decimal from above instead of computing it again.
        var fixed = fixedDecimalMagnitude(decimal, fractionDigits, alternate = false)
        if (grouping) fixed = groupFixedDecimal(fixed)
        fixed
    }
}

/** The decimal number `digits * 10^-scale`. */
internal data class ExactDecimal(
    val digits: String,
    val scale: Int,
)

private data class RoundedSignificant(
    val digits: String,
    val exponent: Int,
)

/**
 * The exact path of [shortestDecimal]: it writes out every digit of the double and of the two
 * midpoints, then searches the shortest decimal between them. It is slow. [shortestDecimal] uses
 * it when the fast path cannot decide, and the tests use it as the reference for the fast path.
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
        val rounded = roundedSignificant(exact, significantDigits, tiesToEven = true)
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

/*
 * java.util.Formatter starts from the shortest decimal that identifies the
 * Double, rather than from every digit of its exact binary value. The exact
 * representation below is used to derive that shortest round-tripping decimal
 * without delegating formatting to a platform API.
 */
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

private fun roundedDecimalUnits(decimal: ExactDecimal, fractionDigits: Int): String {
    val shift = fractionDigits - decimal.scale
    if (shift >= 0) return decimal.digits + "0".repeat(shift)
    val discarded = -shift
    if (discarded > decimal.digits.length) return "0"
    if (discarded == decimal.digits.length) {
        return if (decimal.digits[0] >= '5') "1" else "0"
    }
    val keepLength = decimal.digits.length - discarded
    var kept = decimal.digits.substring(0, keepLength)
    if (decimal.digits[keepLength] >= '5') kept = incrementDecimalString(kept)
    return kept
}

private fun roundedSignificant(
    decimal: ExactDecimal,
    significantDigits: Int,
    tiesToEven: Boolean = false,
): RoundedSignificant {
    if (decimal.digits == "0") {
        return RoundedSignificant("0".repeat(significantDigits), 0)
    }
    var exponent = decimal.digits.length - decimal.scale - 1
    var digits = if (decimal.digits.length <= significantDigits) {
        decimal.digits.padEnd(significantDigits, '0')
    } else {
        var kept = decimal.digits.substring(0, significantDigits)
        if (shouldRoundUp(decimal.digits, significantDigits, tiesToEven)) {
            kept = incrementDecimalString(kept)
        }
        if (kept.length > significantDigits) {
            exponent++
            kept = "1" + "0".repeat(significantDigits - 1)
        }
        kept
    }
    if (digits.length < significantDigits) digits = digits.padEnd(significantDigits, '0')
    return RoundedSignificant(digits, exponent)
}

private fun shouldRoundUp(digits: String, keepLength: Int, tiesToEven: Boolean): Boolean {
    val firstDiscarded = digits[keepLength]
    if (firstDiscarded != '5') return firstDiscarded > '5'
    if (!tiesToEven) return true
    for (index in keepLength + 1 until digits.length) {
        if (digits[index] != '0') return true
    }
    return (digits[keepLength - 1] - '0') % 2 != 0
}

private data class HexadecimalMagnitude(
    val text: String,
    val zeroPaddingIgnoredDigits: Int,
)

private fun hexadecimalMagnitude(
    argument: FloatingArgument,
    requestedPrecision: Int?,
): HexadecimalMagnitude {
    val value = argument.value
    if (value == 0.0) {
        val digits = if (requestedPrecision == null) 1 else maxOf(requestedPrecision, 1)
        return HexadecimalMagnitude(
            text = "0." + "0".repeat(digits) + "p0",
            zeroPaddingIgnoredDigits = if (requestedPrecision == null) 0 else digits - 1,
        )
    }

    val normalized = normalizedHexadecimal(argument)
    if (
        normalized.denormalizedDoubleFraction != null &&
        (requestedPrecision == null || requestedPrecision >= 13)
    ) {
        val fullFraction = normalized.denormalizedDoubleFraction.toString(16).padStart(13, '0')
        var fraction = fullFraction
        fraction = if (requestedPrecision == null) {
            fraction.trimEnd('0').ifEmpty { "0" }
        } else {
            fraction + "0".repeat(requestedPrecision - 13)
        }
        return HexadecimalMagnitude(
            text = "0.${fraction}p-1022",
            zeroPaddingIgnoredDigits = if (requestedPrecision == null) {
                0
            } else {
                precisionOnlyTrailingZeroCount(fraction)
            },
        )
    }

    val precision = requestedPrecision?.let { maxOf(it, 1) }
    if (precision == null) {
        val fraction = normalized.fractionBits
            .toString(16)
            .padStart(13, '0')
            .trimEnd('0')
            .ifEmpty { "0" }
        return HexadecimalMagnitude(
            text = "1.${fraction}p${normalized.exponent}",
            zeroPaddingIgnoredDigits = 0,
        )
    }

    var exponent = normalized.exponent
    val fraction: String
    if (precision >= 13) {
        fraction = normalized.fractionBits
            .toString(16)
            .padStart(13, '0') + "0".repeat(precision - 13)
    } else {
        val shift = 52 - precision * 4
        val significand = (1L shl 52) or normalized.fractionBits
        var kept = significand ushr shift
        val remainderMask = (1L shl shift) - 1L
        val remainder = significand and remainderMask
        val halfway = 1L shl (shift - 1)
        if (remainder > halfway || (remainder == halfway && kept and 1L != 0L)) kept++
        val carryLimit = 2L shl (precision * 4)
        if (kept == carryLimit) {
            exponent++
            kept = 1L shl (precision * 4)
        }
        val fractionMask = (1L shl (precision * 4)) - 1L
        fraction = (kept and fractionMask).toString(16).padStart(precision, '0')
    }
    return HexadecimalMagnitude(
        text = "1.${fraction}p$exponent",
        zeroPaddingIgnoredDigits = precisionOnlyTrailingZeroCount(fraction),
    )
}

private fun precisionOnlyTrailingZeroCount(fraction: String): Int {
    val meaningfulDigits = maxOf(fraction.trimEnd('0').length, 1)
    return fraction.length - meaningfulDigits
}

private data class NormalizedHexadecimal(
    val exponent: Int,
    val fractionBits: Long,
    val denormalizedDoubleFraction: Long?,
)

private fun normalizedHexadecimal(argument: FloatingArgument): NormalizedHexadecimal {
    if (argument.isFloat) {
        val bits = argument.value.toFloat().toBits() and Int.MAX_VALUE
        val exponentBits = (bits ushr 23) and 0xff
        val fraction = bits and 0x007f_ffff
        if (exponentBits != 0) {
            return NormalizedHexadecimal(
                exponent = exponentBits - 127,
                fractionBits = fraction.toLong() shl 29,
                denormalizedDoubleFraction = null,
            )
        }
        val highest = highestSetBit(fraction.toLong())
        val leading = 1L shl highest
        val remainder = fraction.toLong() xor leading
        return NormalizedHexadecimal(
            exponent = highest - 149,
            fractionBits = remainder shl (52 - highest),
            denormalizedDoubleFraction = null,
        )
    }

    val bits = argument.value.toBits() and Long.MAX_VALUE
    val exponentBits = ((bits ushr 52) and 0x7ffL).toInt()
    val fraction = bits and 0x000f_ffff_ffff_ffffL
    if (exponentBits != 0) {
        return NormalizedHexadecimal(
            exponent = exponentBits - 1023,
            fractionBits = fraction,
            denormalizedDoubleFraction = null,
        )
    }
    val highest = highestSetBit(fraction)
    val leading = 1L shl highest
    val remainder = fraction xor leading
    return NormalizedHexadecimal(
        exponent = highest - 1074,
        fractionBits = remainder shl (52 - highest),
        denormalizedDoubleFraction = fraction,
    )
}

private fun highestSetBit(value: Long): Int {
    var bit = 63
    while (bit > 0 && (value and (1L shl bit)) == 0L) bit--
    return bit
}

private fun incrementDecimalString(value: String): String {
    val chars = value.toCharArray()
    var index = chars.lastIndex
    while (index >= 0 && chars[index] == '9') {
        chars[index] = '0'
        index--
    }
    if (index < 0) return "1" + chars.concatToString()
    chars[index]++
    return chars.concatToString()
}

private fun decimalExponent(exponent: Int): String {
    val sign = if (exponent < 0) '-' else '+'
    val digits = absoluteInt(exponent).toString().padStart(2, '0')
    return "e$sign$digits"
}

private fun groupDecimalDigits(value: String): String = buildString(value.length + value.length / 3) {
    for (index in value.indices) {
        if (index > 0 && (value.length - index) % 3 == 0) append(',')
        append(value[index])
    }
}

private fun groupFixedDecimal(value: String): String {
    val point = value.indexOf('.')
    val integerEnd = if (point >= 0) point else value.length
    val integer = groupDecimalDigits(value.substring(0, integerEnd))
    return if (point >= 0) integer + value.substring(point) else integer
}

private fun unsignedBitsToString(value: Long, bitWidth: Int, bitsPerDigit: Int): String {
    val digitCount = (bitWidth + bitsPerDigit - 1) / bitsPerDigit
    val mask = (1L shl bitsPerDigit) - 1L
    var bits = if (bitWidth == 64) value else value and ((1L shl bitWidth) - 1L)
    val chars = CharArray(digitCount)
    for (index in digitCount - 1 downTo 0) {
        chars[index] = DIGIT_CHARS[(bits and mask).toInt()]
        bits = bits ushr bitsPerDigit
    }
    var start = 0
    while (start < chars.lastIndex && chars[start] == '0') start++
    return chars.concatToString(start, chars.size)
}

private fun codePointToString(codePoint: Int): String {
    if (codePoint < 0 || codePoint > 0x10ffff) {
        fail("Invalid Unicode code point 0x${codePoint.toUInt().toString(16)}.")
    }
    if (codePoint <= 0xffff) return codePoint.toChar().toString()
    val adjusted = codePoint - 0x10000
    val high = ((adjusted ushr 10) + 0xd800).toChar()
    val low = ((adjusted and 0x3ff) + 0xdc00).toChar()
    return "$high$low"
}

private fun padText(value: String, width: Int?, leftJustify: Boolean): String {
    if (width == null || width <= value.length) return value
    val padding = " ".repeat(width - value.length)
    return if (leftJustify) value + padding else padding + value
}

private fun parsePositiveNumber(value: String, label: String): Int {
    val parsed = parseNonNegativeNumber(value, label)
    if (parsed == 0) fail("Format $label must be positive.")
    return parsed
}

private fun parseNonNegativeNumber(value: String, label: String): Int {
    var result = 0
    for (character in value) {
        val digit = character - '0'
        if (result > (Int.MAX_VALUE - digit) / 10) fail("Format $label is too large.")
        result = result * 10 + digit
    }
    return result
}

private fun portableTypeName(value: Any): String = value::class.simpleName ?: "unknown type"

private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

private fun absoluteInt(value: Int): Int = if (value < 0) -value else value

private fun fail(message: String): Nothing = throw StringFormatException(message)

// Leaves room for the integer digits, the sign and the exponent of a floating result.
private const val MAX_FLOATING_PRECISION = Int.MAX_VALUE - 1024
