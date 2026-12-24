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
 *   The last digits of a `Float` or a `Double` in `%s` can differ from the JVM.
 * - JS loses the difference between `Byte`, `Short`, `Int`, `Float` and `Double` in a
 *   `vararg Any?`. There the conversion decides: `%d` and `%x` treat a whole number as
 *   `Int`, and `%f` treats every number as `Double`. Pass a `Long` when you need 64 bits.
 *
 * ### Watch out
 * - Import `io.github.yuroyami.kitecore.text.format`. Without the import, common code
 *   does not compile, and JVM code silently uses the JVM version, which follows the
 *   device locale.
 * - In a file with this import, `pattern.format(locale, ...)` does not call the JVM function.
 *   On the JVM and Android it does not compile, except with a `Locale?`, which prints as the
 *   first value. For a locale, call `String.format(locale, pattern, ...)`, which is still the
 *   function of the JVM.
 * - `%S` and the other upper-case conversions use the Unicode data of the runtime.
 *   A rare character can stay in lower case on a runtime with older data.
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

// Kotlin/JS has one number type at run time, so Byte, Short, Int, Float and Double look the same after
// they enter Any. Only Long stays different. Every other target keeps all the types.
private val NUMBER_TYPES_ARE_ERASED: Boolean = (1 as Any)::class == (1.0 as Any)::class

private class PortableStringFormatter(
    private val pattern: String,
    private val arguments: Array<out Any?>,
) {
    private val output: StringBuilder = StringBuilder(pattern.length + arguments.size * 8)
    private var ordinaryArgumentIndex: Int = 0
    private var previousArgumentIndex: Int = -1

    fun format(): String {
        // The whole pattern is checked before the first argument is used, as in Java.
        val specifiers = parseSpecifiers()
        var literalStart = 0
        for (specifier in specifiers) {
            output.append(pattern, literalStart, specifier.startIndex)
            output.append(formatSpecifier(specifier))
            literalStart = specifier.startIndex + specifier.source.length
        }
        output.append(pattern, literalStart, pattern.length)
        return output.toString()
    }

    private fun parseSpecifiers(): List<FormatSpecifier> {
        val specifiers = ArrayList<FormatSpecifier>()
        var index = pattern.indexOf('%')
        while (index >= 0) {
            val specifier = parseSpecifier(index)
            validateSpecifier(specifier)
            specifiers.add(specifier)
            index = pattern.indexOf('%', index + specifier.source.length)
        }
        return specifiers
    }

    private fun parseSpecifier(percentIndex: Int): FormatSpecifier {
        var index = percentIndex + 1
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
            fail("Date and time conversions such as '%$conversion' are not supported.")
        }
        if (conversion !in "bBhHsScCdoxXeEfgGaA%n") {
            fail("Unknown format conversion '%$conversion'.")
        }

        return FormatSpecifier(
            startIndex = percentIndex,
            source = pattern.substring(percentIndex, index),
            explicitArgumentIndex = explicitArgumentIndex,
            flags = flags.toString(),
            width = width,
            precision = precision,
            conversion = conversion,
        )
    }

    private fun formatSpecifier(specifier: FormatSpecifier): String {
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
            else -> fail("Unknown format conversion '${specifier.source}'.")
        }
    }

    private fun validateSpecifier(specifier: FormatSpecifier) {
        val conversion = specifier.conversion.lowercaseChar()
        val flagsWithoutReuse = specifier.flags.filterNot { it == '<' }
        if (specifier.hasFlag('<') && conversion in "%n") {
            fail("Flag '<' is incompatible with conversion '${specifier.source}'.")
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
                fail("Flag '$flag' is incompatible with conversion '${specifier.source}'.")
            }
        }

        when (conversion) {
            'c', 'd', 'o', 'x', '%', 'n' -> {
                if (specifier.precision != null) {
                    fail("Precision is not supported by conversion '${specifier.source}'.")
                }
            }
        }
        if (conversion == 'n') {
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
            else -> characterCodePoint(argument)?.let { codePointToString(it, specifier) }
        } ?: fail(
            "Conversion '${specifier.source}' requires Char, Byte, Short, or Int, " +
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
                "Flags '+', ' ', and '(' in '${specifier.source}' are supported only for a null argument.",
            )
        }
        val integral = integralArgument(argument)
            ?: fail(
                "Conversion '${specifier.source}' requires Byte, Short, Int, or Long, " +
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
            else -> fail("Unknown integral conversion '${specifier.source}'.")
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
                "Conversion '${specifier.source}' requires Float or Double, " +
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
        if (precision != null && precision > MAX_FLOATING_PRECISION) fail("The precision in '${specifier.source}' is too large.")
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
            else -> fail("Unknown floating-point conversion '${specifier.source}'.")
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
}

private class FormatSpecifier(
    val startIndex: Int,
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
    if (NUMBER_TYPES_ARE_ERASED) {
        if (kind == NumericKind.LONG || kind == null) return null
        return integralAsInt(number)?.value?.toInt()
    }
    return when (kind) {
        NumericKind.BYTE, NumericKind.SHORT, NumericKind.INT -> number.toInt()
        else -> null
    }
}

private fun integralArgument(value: Any): IntegralArgument? {
    val kind = numericKind(value)
    val number = value as? Number ?: return null
    if (NUMBER_TYPES_ARE_ERASED) {
        if (kind == NumericKind.LONG || kind == null) {
            return if (kind == NumericKind.LONG) IntegralArgument(number.toLong(), 64) else null
        }
        return integralAsInt(number)
    }
    return when (kind) {
        NumericKind.BYTE -> IntegralArgument(number.toLong(), 8)
        NumericKind.SHORT -> IntegralArgument(number.toLong(), 16)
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
    val accepted = if (NUMBER_TYPES_ARE_ERASED) kind != null && kind != NumericKind.LONG else kind == NumericKind.FLOAT || kind == NumericKind.DOUBLE
    if (!accepted) return null
    val number = (value as Number).toDouble()
    return FloatingArgument(value = number, isNegative = number.toBits() < 0L)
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
    val digits = rounded.digits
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
        val digits = rounded.digits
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

/** [digits] has exactly as many digits as were asked for. The value is `d.ddd * 10^exponent`. */
private class RoundedSignificant(
    val digits: String,
    val exponent: Int,
)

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
): RoundedSignificant {
    if (decimal.digits == "0") {
        return RoundedSignificant("0".repeat(significantDigits), 0)
    }
    var exponent = decimal.digits.length - decimal.scale - 1
    val digits = if (decimal.digits.length <= significantDigits) {
        // Not padEnd: on JS it adds one character at a time.
        decimal.digits + "0".repeat(significantDigits - decimal.digits.length)
    } else {
        var kept = decimal.digits.substring(0, significantDigits)
        if (decimal.digits[significantDigits] >= '5') {
            kept = incrementDecimalString(kept)
        }
        if (kept.length > significantDigits) {
            exponent++
            kept = "1" + "0".repeat(significantDigits - 1)
        }
        kept
    }
    return RoundedSignificant(digits, exponent)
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

private fun codePointToString(codePoint: Int, specifier: FormatSpecifier): String {
    if (codePoint < 0 || codePoint > 0x10ffff) {
        fail("The argument of '${specifier.source}' is not a Unicode code point: 0x${codePoint.toUInt().toString(16)}.")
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
    if (parsed == 0) fail("The $label '$value' must be at least 1.")
    return parsed
}

private fun parseNonNegativeNumber(value: String, label: String): Int {
    var result = 0
    for (character in value) {
        val digit = character - '0'
        if (result > (Int.MAX_VALUE - digit) / 10) fail("The $label '$value' is too large.")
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
