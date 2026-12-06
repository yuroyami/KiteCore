/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

package io.github.yuroyami.kitecore

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlatformJsTest {

    // Runs in Node and in a browser, so each branch of the platform lookup is checked once.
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
