# String formatting

A portable, JVM-style `String.format` for common code, from the `io.github.yuroyami.kitecore.text` package. The output matches `java.util.Formatter` of JDK 21 and later. On older JDKs and on Android, the formatter of the platform can differ from KiteCore in the last digits of rare floating-point values. Each snippet is copy-pasteable and shows the expected value in a comment.

One import brings in both call shapes:

```kotlin
import io.github.yuroyami.kitecore.text.format
```

!!! warning "Do not skip the import"
    Without the import, common code does not compile. JVM code is worse: it compiles
    against the JVM's own `String.format`, which follows the device locale.
    In a file with the import, `pattern.format(locale, ...)` does not call the JVM
    function. On the JVM and Android it does not compile, except with a `Locale?`, which
    prints as the first value. For a locale, call `String.format(locale, pattern, ...)`,
    which is still the function of the JVM.

## JVM-style string formatting

Use Java's familiar formatter syntax from `commonMain`, without an
`expect`/`actual` wrapper:

```kotlin
String.format("%2\$s: %1\$,08d", 12_345, "items")  // "items: 0012,345"
"%-10s %04d".format("retry", 7)                    // "retry      0007"
"load: %.1f%%%n".format(82.75)                     // "load: 82.8%\n"
```

The first form is a `String.Companion` extension:
`String.format(format, vararg args)`. The second treats the receiver as the
format string: `formatString.format(vararg args)`. Both use the same
pure-common formatter and support argument indexes (`%2$s`), previous-argument
reuse (`%<s`), flags, width, and precision.

The portable conversion surface for non-null arguments is:

| Conversions | Accepted values |
| --- | --- |
| `%b`, `%B` | Any value: a `Boolean` keeps its value and every other value is true. |
| `%h`, `%H` | Any value through its Kotlin `hashCode`. |
| `%s`, `%S` | Any value through `toString`. |
| `%c`, `%C` | `Char`, or a valid Unicode code point supplied as `Byte`, `Short`, or `Int`. |
| `%d`, `%o`, `%x`, `%X` | `Byte`, `Short`, `Int`, and `Long`. |
| `%e`, `%E`, `%f`, `%g`, `%G`, `%a`, `%A` | `Float` and `Double`. |
| `%%`, `%n` | A literal percent sign and a line feed (`\n`), respectively; neither consumes an argument. |

Every argument-taking conversion also accepts `null`: `%b`/`%B` produce
`false`/`FALSE`; the others produce `null`, or `NULL` for an uppercase
conversion. Kotlin unsigned numbers are not silently reinterpreted by numeric
conversions; convert them to a supported signed type explicitly when that is
what you intend.

Formatting is locale-independent across targets: decimal punctuation,
grouping, case conversion, and special floating-point values follow ROOT-like
rules rather than the device's current locale. `%n` is always LF (`\n`), not a
platform-dependent line separator. `%S`, `%C`, and other uppercase conversions
use each target runtime's Unicode casing data. The runtimes have different Unicode
versions, so a few rare characters, such as U+2C5F, stay in lower case on some targets.

Kotlin/JS erases runtime distinctions among numeric types after values enter
`vararg Any?`. KiteCore detects the identities that remain rather
than assuming a target: an ambiguous integral value uses `Int` width for
`%o`/`%x`, and an ambiguous floating value uses `Double` semantics. There,
`%d`, `%o`, `%x` and `%c` also accept a whole `Double`, and `%e`, `%f`, `%g` and
`%a` also accept an `Int`. JVM, Android, Native and Wasm keep their runtime numeric tags and enforce the
type matrix exactly. Use `Long` when an explicit 64-bit integral representation
is required across targets.

This is the portable part of Java's `Formatter` contract, not an emulation of
Java's type system. Java-only values such as `BigInteger`, `BigDecimal`,
`Calendar`, and `Formattable` are not supported, and neither are date/time
conversions (`%t` and `%T`), whose JVM results depend on Java date/time types and
the host time zone. Invalid specifiers, incompatible flags, missing arguments,
and values of the wrong type throw `StringFormatException`, a single
`IllegalArgumentException` subtype rather than Java's platform-only family of
formatter exceptions. `%s` and `%h` can only be as portable as a custom value's
own `toString` and `hashCode` implementations. This also applies to numbers.
On JS, `%s` of `1.0` is `1`. On Wasm and Native, the last digits of a few
`Float` and `Double` values differ from Java: `%s` of `148.328125f` is
`148.32812` on the JVM and `148.32813` on Wasm. Use the dedicated numeric
conversions when every target must print the same.

## Reference

| API | Description |
| --- | --- |
| `format(vararg args)` | Formats the receiver with JVM-style portable formatter syntax. |
| `String.format(format, vararg args)` | Formats `format` through the `String.Companion` extension. |
| `StringFormatException` | Reports malformed formats, missing arguments, incompatible flags, and value-type mismatches. |
