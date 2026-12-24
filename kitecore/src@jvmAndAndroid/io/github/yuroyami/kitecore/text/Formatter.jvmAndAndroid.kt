/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

// The name that this class always had in the JVM artifact.
@file:JvmName("Formatter_jvmKt")

package io.github.yuroyami.kitecore.text

/**
 * Stops `format(locale, ...)` in a file that imports [format]. KiteCore's [format] has no
 * locale, so without this function the call would treat the `Locale` as the first value.
 * The parameter is not nullable on purpose: a `Locale?` guard would also stop `format(null)`.
 * So a `Locale?` argument is not stopped, and KiteCore prints it as the first value.
 *
 * Call `String.format(locale, pattern, ...)`, the function of the JVM, instead. To print a `Locale` as the
 * first value with KiteCore, write `format(locale as Any)`.
 */
@Deprecated(
    "KiteCore's format has no locale. Call java.lang.String.format(locale, pattern, ...) instead.",
    level = DeprecationLevel.ERROR,
)
public fun String.format(locale: java.util.Locale, vararg args: Any?): String =
    java.lang.String.format(locale, this, *args)
