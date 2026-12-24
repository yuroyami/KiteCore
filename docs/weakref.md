# Weak references

`WeakRef<T>` holds a referent without preventing garbage collection, behind one API across every KiteCore target. Only a JavaScript runtime older than ES2021 has no weak reference. There it holds the referent strongly, and `isWeakSupported` is `false`.

## Create one and read it back

Construct it with the referent; `get()` returns the referent, or `null` once it has been collected:

```kotlin
import io.github.yuroyami.kitecore.WeakRef

class ThumbnailHolder {
    private var cached: WeakRef<Thumbnail>? = null

    fun thumbnail(): Thumbnail {
        cached?.get()?.let { return it }
        val fresh = renderThumbnail()
        cached = WeakRef(fresh)
        return fresh
    }
}
```

Always handle the `null` branch. Collection can happen at any point after the last strong reference to the referent dies.

Use `WeakRef` for objects of your own classes. Numbers, `Char`, unsigned types and value classes have no stable identity: the call puts the value into a new object that only the `WeakRef` knows. So `get()` can return `null` while you still have the value.

```kotlin
val number = 12345678
val ref = WeakRef(number)
// After a garbage collection on the JVM, ref.get() is null, although number is still in use.
```

To hold such a value weakly, put it into a class of your own.

## Drop the referent early

`clear()` drops the reference immediately; subsequent `get()` calls return `null`. It is idempotent.

```kotlin
val weak = WeakRef(expensiveThing)
weak.clear()
check(weak.get() == null)
```

`clear()` matters most where the referent is held strongly (a runtime older than ES2021): there it is the only way to release the referent.

## Gate correctness on isWeakSupported

`WeakRef.isWeakSupported` reports whether the platform provides real weak semantics. When your design depends on collection actually happening, for example a memory-sensitive cache, branch on it:

```kotlin
import io.github.yuroyami.kitecore.WeakRef

val cache: DocumentCache =
    if (WeakRef.isWeakSupported) WeakDocumentCache()    // entries can go at any collection
    else BoundedDocumentCache(maxEntries = 8)           // bounded by count instead
```

Without the gate, `WeakRef` still never crashes: where the referent is held strongly, it behaves like a plain holder whose `get()` returns non-`null` until `clear()`. What you lose is the memory reclamation, so ungated code must not rely on entries disappearing.

## Per-target semantics

| Target | Backing | `isWeakSupported` |
|---|---|---|
| JVM, Android | `java.lang.ref.WeakReference` | `true` |
| iOS, macOS | `kotlin.native.ref.WeakReference` | `true` |
| JS and Wasm, in a runtime with ES2021 | the JavaScript `WeakRef` | `true` |
| JS and Wasm, in an older runtime | strong hold | `false` |

Two details of the web targets:

- On JS, strings, booleans and numbers other than `Long` are JavaScript primitives. A JavaScript `WeakRef` cannot hold them, so they are held strongly even when `isWeakSupported` is `true`.
- `isWeakSupported` reflects the runtime and is detected once at load time.
