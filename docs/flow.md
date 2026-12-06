# Flow utilities

Operators and StateFlow helpers from the `io.github.yuroyami.kitecore.flow` package. Everything on this page is common code: it runs on every KiteCore target and depends only on kotlinx.coroutines. Each snippet is copy-pasteable and compiles against the real API.

```kotlin
import io.github.yuroyami.kitecore.flow.*
import kotlin.time.Duration.Companion.milliseconds
```

## Ignore rapid repeats with throttleFirst

```kotlin
buttonClicks
    .throttleFirst(500.milliseconds)
    .collect { submitOrder() }
// The first click emits immediately. Clicks arriving within 500 ms of an
// emitted click are dropped. The window reopens 500 ms after each emission.
```

Dropped values are lost, not conflated: after the window reopens, the next value to arrive is emitted, not the last one that was dropped. The window starts when the collector has finished with the emitted value, so a slow collector makes the window longer. Cancelling the collector cancels the upstream and the internal timer.

## Concurrent mapping with mapAsync

```kotlin
import kotlinx.coroutines.flow.asFlow

userIds.asFlow()
    .mapAsync(concurrency = 4) { id -> api.fetchUser(id) }
    .collect { user -> println(user.name) }
// Up to 4 fetches run at once; results arrive in userIds order.
```

A result is emitted only after the results of all earlier values have been emitted, so one slow transform delays later results. The upstream is collected only while permits are available, which bounds memory at `concurrency` pending results. A failure in the transform cancels the running calls, and the flow fails with that exception. A timeout inside the transform, such as `withTimeout`, counts as such a failure. A failure in the upstream fails the flow after the results of the earlier values, as with `map`. This includes a `CancellationException` of the upstream, for example a timeout.

## StateFlow utilities

### Derive state with mapState

```kotlin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class CartModel {
    private val items = MutableStateFlow<List<Item>>(emptyList())

    val total: StateFlow<Int> = items.mapState { list -> list.sumOf { it.price } }
}
// total.value is always in sync with items.value. No coroutine, no scope,
// nothing to cancel.
```

The view is not backed by a coroutine: reading `value` applies the transform to the source's current value, and collection maps the source with equality conflation.

The transform must depend only on the source values. The result is stored until a source changes, so a read without a change does not run the transform again.

Each collector runs its own copy of the pipeline, and `combineStates` starts one coroutine for each source and collector. When many collectors share a derived value, use `combine(...).stateIn(scope, SharingStarted.WhileSubscribed(5_000), initial)`.

### Combine state with combineStates

```kotlin
val canSubmit: StateFlow<Boolean> =
    combineStates(emailValid, passwordValid) { email, password -> email && password }
// Overloads accept 2, 3, or 4 source StateFlows.
```

Same contract as `mapState`: no backing coroutine, a transform that depends only on the source values, and a stored result until a source changes.

## Reference

Every public declaration in `io.github.yuroyami.kitecore.flow`, alphabetically. Overloads share a row.

| Declaration | Summary |
|---|---|
| `combineStates(a, b[, c[, d]], transform)` | Coroutine-free combined `StateFlow` view of 2 to 4 sources |
| `mapAsync(concurrency, transform)` | Concurrent mapping that preserves upstream order |
| `mapState(transform)` | Coroutine-free derived `StateFlow` view |
| `throttleFirst(window)` | Emits the first value per window, drops the rest |
