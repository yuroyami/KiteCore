/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalCoroutinesApi::class) // TestScope.runCurrent

package io.github.yuroyami.kitecore

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineName

class ProgressFutureTest {

    @Test
    fun reports_flow_through_and_success_autocompletes_to_one() = runTest {
        val gate = CompletableDeferred<Unit>()
        val f = asyncWithProgress {
            report(0.25f, "xref")
            gate.await()
            "done"
        }
        runCurrent()
        assertEquals(0.25f, f.progress.value.fraction)
        assertEquals("xref", f.progress.value.phase)
        gate.complete(Unit)
        assertEquals("done", f.await())
        assertEquals(1f, f.progress.value.fraction) // auto-completed
        assertEquals("xref", f.progress.value.phase) // phase preserved
    }

    @Test
    fun starts_indeterminate() = runTest {
        val gate = CompletableDeferred<Unit>()
        val f = asyncWithProgress { gate.await() }
        runCurrent()
        assertNull(f.progress.value.fraction)
        gate.complete(Unit)
        f.await()
    }

    @Test
    fun slices_map_into_their_window_and_advance_sequentially() = runTest {
        val gate = CompletableDeferred<Unit>()
        val f = asyncWithProgress {
            val header = slice(0.1f)
            header.report(1f) // -> 0.10
            val xref = slice(0.4f, "xref") // entry report -> 0.10, phase "xref"
            xref.report(0.5f) // 0.10 + 0.5 * 0.40 -> 0.30
            gate.await()
        }
        runCurrent()
        assertEquals(0.3f, f.progress.value.fraction!!, absoluteTolerance = 1e-4f)
        assertEquals("xref", f.progress.value.phase)
        gate.complete(Unit)
        f.await()
    }

    @Test
    fun nested_slices_compose() = runTest {
        val gate = CompletableDeferred<Unit>()
        val f = asyncWithProgress {
            val outer = slice(0.5f)
            val inner = outer.slice(0.5f) // window [0, 0.25] of the whole bar
            inner.report(0.5f) // -> 0.125
            gate.await()
        }
        runCurrent()
        assertEquals(0.125f, f.progress.value.fraction!!, absoluteTolerance = 1e-4f)
        gate.complete(Unit)
        f.await()
    }

    @Test
    fun oversized_and_nan_weights_clamp_instead_of_throwing() = runTest {
        val gate = CompletableDeferred<Unit>()
        val f = asyncWithProgress {
            slice(0.8f)
            val second = slice(0.8f) // only 0.2 left -> clamped
            second.report(1f) // -> 1.0, not 1.6
            slice(Float.NaN).report(1f) // zero-width, no throw
            gate.await()
        }
        runCurrent()
        assertEquals(1f, f.progress.value.fraction!!, absoluteTolerance = 1e-4f)
        gate.complete(Unit)
        f.await()
    }

    @Test
    fun done_total_overload_handles_zero_total() = runTest {
        val gate = CompletableDeferred<Unit>()
        val f = asyncWithProgress {
            report(done = 5, total = 0) // unknown total -> indeterminate
            gate.await()
        }
        runCurrent()
        assertNull(f.progress.value.fraction)
        gate.complete(Unit)
        f.await()
    }

    @Test
    fun failure_freezes_progress_and_await_rethrows() = runTest {
        supervisorScope { // keep the failing child from cancelling the test scope
            val f = asyncWithProgress {
                report(0.4f, "mid")
                throw IllegalStateException("boom")
            }
            assertFailsWith<IllegalStateException> { f.await() }
            assertEquals(0.4f, f.progress.value.fraction) // no auto-1f on failure
            assertEquals("mid", f.progress.value.phase)
        }
    }

    @Test
    fun cancellation_freezes_progress() = runTest {
        val f = asyncWithProgress {
            report(0.6f)
            awaitCancellation()
        }
        runCurrent()
        f.cancel()
        assertFailsWith<CancellationException> { f.await() }
        assertEquals(0.6f, f.progress.value.fraction)
    }

    @Test
    fun equality_drives_stateflow_conflation() {
        // StateFlow dedupes on equals (documented contract); pin our equals.
        assertEquals(Progress(0.5f, "x"), Progress(0.5f, "x"))
        assertNotEquals(Progress(0.5f, "x"), Progress(0.5f, "y"))
        assertNotEquals(Progress(0.5f), Progress(0.6f))
        assertEquals(Progress(null), Progress(Float.NaN)) // NaN -> indeterminate
        assertEquals(0f, Progress(-0.5f).fraction) // clamps, never throws
        assertEquals(1f, Progress(1.5f).fraction)
    }

    @Test
    fun adapter_wraps_an_existing_deferred_and_flow() = runTest {
        val d = CompletableDeferred<String>()
        val p = MutableStateFlow(Progress(0.7f, "external"))
        val f = d.withProgress(p)
        assertEquals(0.7f, f.progress.value.fraction)
        d.complete("ok")
        assertEquals("ok", f.await())
        // The adapter does NOT auto-complete: the flow is externally owned.
        assertEquals(0.7f, f.progress.value.fraction)
    }

    @Test
    fun late_reports_after_success_are_ignored() = runTest {
        lateinit var escaped: ProgressScope
        val f = asyncWithProgress {
            escaped = this
            report(0.5f, "work")
            "done"
        }
        assertEquals("done", f.await())
        escaped.report(0.3f, "late")
        escaped.slice(0.5f, "late slice").report(0.1f)
        assertEquals(1f, f.progress.value.fraction)
        assertEquals("work", f.progress.value.phase)
    }

    @Test
    fun reports_after_cancellation_are_ignored() = runTest {
        val f = asyncWithProgress {
            report(0.2f, "before")
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { report(0.9f, "after") }
            }
        }
        runCurrent()
        f.cancel()
        assertFailsWith<CancellationException> { f.await() }
        assertEquals(0.2f, f.progress.value.fraction)
        assertEquals("before", f.progress.value.phase)
    }

    @Test
    fun negative_zero_is_the_same_progress_as_zero() {
        assertEquals(Progress(0f), Progress(-0f))
        assertEquals(Progress(0f).hashCode(), Progress(-0f).hashCode())
        assertEquals("Progress(0%)", Progress(-0f).toString())
    }

    @Test
    fun deferred_is_exposed_for_awaitAll() = runTest {
        val a = asyncWithProgress { 1 }
        val b = asyncWithProgress { 2 }
        assertEquals(listOf(1, 2), awaitAll(a.deferred, b.deferred))
    }

    @Test
    fun to_string_prints_the_percent_of_the_fraction() {
        for (percent in listOf(29, 53, 57, 58, 59)) {
            assertEquals("Progress($percent%)", Progress(percent / 100f).toString())
        }
        assertEquals("Progress(99%)", Progress(0.999f).toString())
        assertEquals("Progress(99%)", Progress(0.999999f).toString())
        assertEquals("Progress(100%)", Progress(1f).toString())
    }

    @Test
    fun lazy_start_waits_for_await() = runTest {
        var ran = false
        val f = asyncWithProgress(start = CoroutineStart.LAZY) {
            ran = true
            report(0.5f)
            "x"
        }
        runCurrent()
        assertFalse(ran)
        assertFalse(f.deferred.isActive)
        assertNull(f.progress.value.fraction)
        assertEquals("x", f.await())
        assertTrue(ran)
        assertEquals(1f, f.progress.value.fraction)
    }

    // Runs [steps] in an asyncWithProgress block and returns the bar while the block still runs.
    private suspend fun kotlinx.coroutines.CoroutineScope.barAfter(steps: ProgressScope.() -> Unit): Progress {
        val reached = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val future = asyncWithProgress {
            steps()
            reached.complete(Unit)
            gate.await()
        }
        reached.await()
        val bar = future.progress.value
        gate.complete(Unit)
        future.await()
        return bar
    }

    @Test
    fun an_unnamed_slice_keeps_the_label_of_the_bar() = runTest {
        val bar = barAfter {
            slice(0.4f, "parsing").report(1f)
            slice(0.6f).report(0.5f)
        }
        assertEquals(Progress(0.7f, "parsing").toString(), bar.toString())
        assertEquals("parsing", bar.phase)
    }

    @Test
    fun a_parent_report_after_a_named_slice_keeps_the_label_of_the_slice() = runTest {
        val bar = barAfter {
            report(0f, "init")
            slice(0.5f, "parsing").report(1f)
            report(0.8f)
        }
        assertEquals("parsing", bar.phase)
    }

    @Test
    fun an_unnamed_slice_keeps_a_label_reported_inside_the_slice_before() = runTest {
        val bar = barAfter {
            val a = slice(0.5f, "parsing")
            a.report(0.5f, "sub-parse")
            a.report(1f)
            slice(0.5f).report(0.2f)
        }
        assertEquals("sub-parse", bar.phase)
    }

    @Test
    fun a_large_count_shows_100_percent_only_when_it_is_done() = runTest {
        for (total in listOf(16_777_217L, 100_000_000L, Long.MAX_VALUE)) {
            val almost = barAfter { report(total - 1, total) }
            assertTrue(almost.fraction!! < 1f, "$total: ${almost.fraction}")
            assertEquals("Progress(99%)", almost.toString())
            assertEquals(1f, barAfter { report(total, total) }.fraction)
        }
        // The same inside the last slice of the bar.
        val inSlice = barAfter { slice(0.4f); slice(0.6f).report(99_999_999L, 100_000_000L) }
        assertTrue(inSlice.fraction!! < 1f, "${inSlice.fraction}")
    }

    @Test
    fun the_bar_is_full_without_await() = runTest {
        val f = asyncWithProgress { report(0.5f, "work") }
        runCurrent()
        assertEquals(Progress(1f, "work"), f.progress.value)
    }

    @Test
    fun the_block_runs_in_the_given_context() = runTest {
        val f = asyncWithProgress(CoroutineName("import")) { coroutineContext[CoroutineName]?.name }
        assertEquals("import", f.await())
    }

    @Test
    fun cancel_passes_its_cause_on() = runTest {
        val f = asyncWithProgress { awaitCancellation() }
        runCurrent()
        f.cancel(CancellationException("user left"))
        assertEquals("user left", assertFailsWith<CancellationException> { f.await() }.message)
    }

    @Test
    fun the_count_overload_sets_the_label_and_treats_a_negative_total_as_unknown() = runTest {
        assertEquals(Progress(0.25f, "copy"), barAfter { report(1, 4, "copy") })
        assertEquals(Progress(null, "copy"), barAfter { report(1, -4, "copy") })
    }

    @Test
    fun a_slice_keeps_its_reports_inside_its_window() = runTest {
        fun ProgressScope.window() { slice(0.25f); slice(0.5f, "mid") }
        assertEquals(0.75f, barAfter { slice(0.25f); slice(0.5f).report(7f) }.fraction!!, 1e-4f)
        assertEquals(0.25f, barAfter { slice(0.25f); slice(0.5f).report(-7f) }.fraction!!, 1e-4f)
        assertEquals(0.25f, barAfter { window() }.fraction!!, 1e-4f)
    }

    @Test
    fun a_second_nested_slice_starts_where_the_first_one_ends() = runTest {
        val bar = barAfter {
            val outer = slice(0.5f)
            outer.slice(0.5f)
            outer.slice(0.5f).report(0.5f) // The middle of 0.25 to 0.5.
        }
        assertEquals(0.375f, bar.fraction!!, 1e-4f)
    }

    @Test
    fun a_negative_or_too_large_weight_is_limited_to_what_is_left() = runTest {
        // A negative weight takes nothing and does not move the next slice back.
        assertEquals(0.6f, barAfter { slice(0.5f); slice(-0.4f).report(1f); slice(0.2f).report(0.5f) }.fraction!!, 1e-4f)
        assertEquals(0.75f, barAfter { slice(0.5f); slice(9f).report(0.5f) }.fraction!!, 1e-4f)
    }
}
