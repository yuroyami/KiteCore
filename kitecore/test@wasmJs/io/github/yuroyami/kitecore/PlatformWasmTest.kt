/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.yuroyami.kitecore

import kotlin.js.ExperimentalWasmJsInterop
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlatformWasmTest {

    // Checks the branch of the platform lookup that matches the runtime of the test.
    @Test
    fun osVersionComesFromTheRuntimeThatRunsTheTest() {
        val version = Platform.current.osVersion
        if (isNode()) {
            assertTrue(version.startsWith("Node "), "expected the Node version, got '$version'")
        } else {
            assertFalse(version.startsWith("Node "), "expected a user agent, got '$version'")
            assertTrue(version.isNotEmpty(), "the browser user agent is empty")
        }
    }
}

private fun isNode(): Boolean = js("typeof process !== 'undefined' && !!(process.versions && process.versions.node)")
