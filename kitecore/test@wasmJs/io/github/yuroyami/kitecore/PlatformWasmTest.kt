/* Copyright 2026 yuroyami. Apache License, Version 2.0 (see LICENSE). */

@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.yuroyami.kitecore

import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.js
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlatformWasmTest {

    @AfterTest
    fun restoreGlobals() = restoreRuntime()

    @Test
    fun theNameAndTheFamilyAreThoseOfTheTarget() {
        assertEquals("Wasm", Platform.current.name)
        assertEquals(PlatformFamily.WASM, Platform.current.family)
    }

    // Runs in Node and in a browser, so each branch of the platform lookup is checked once.
    @Test
    fun theValuesComeFromTheRuntimeThatRunsTheTest() {
        val platform = Platform.current
        if (isNode()) {
            assertEquals("Node " + nodeVersion(), platform.osVersion)
            assertEquals(nodeMachine(), platform.deviceModel)
        } else {
            assertEquals(userAgent(), platform.osVersion)
            assertTrue(platform.osVersion.isNotEmpty(), "the browser user agent is empty")
            assertFalse(platform.deviceModel.isEmpty(), "the browser platform is empty")
        }
    }

    @Test
    fun bunAndDenoAreNotTakenForNode() {
        fakeRuntime("bun", "1.5.0")
        assertEquals("Bun v1.5.0", wasmOsVersion())
        assertEquals("linux x64", wasmDeviceModel())
        restoreRuntime()
        fakeRuntime("deno", "2.9.10")
        assertEquals("Deno v2.9.10", wasmOsVersion())
        assertEquals("linux x64", wasmDeviceModel())
    }

    @Test
    fun aProcessThatIsNullDoesNotThrow() {
        fakeRuntime("null", "")
        assertFalse(wasmOsVersion().startsWith("Node "))
        wasmDeviceModel()
    }
}

private fun isNode(): Boolean = js("typeof process !== 'undefined' && !!(process.versions && process.versions.node)")

private fun nodeVersion(): String = js("process.version")

private fun nodeMachine(): String = js("process.platform + ' ' + process.arch")

private fun userAgent(): String = js("navigator.userAgent")

/** Replaces the globals that name the runtime. Both Bun and Deno have a Node version in `process`. */
private fun fakeRuntime(kind: String, version: String) {
    js(
        """{
        globalThis.realRuntime = [Object.getOwnPropertyDescriptor(globalThis, 'process'), Object.getOwnPropertyDescriptor(globalThis, 'Deno')];
        var versions = { node: '26.0.0' };
        if (kind === 'bun') versions.bun = version;
        var fake = kind === 'null' ? null : { version: 'v26.0.0', versions: versions, platform: 'linux', arch: 'x64' };
        Object.defineProperty(globalThis, 'process', { value: fake, configurable: true, writable: true });
        if (kind === 'deno') Object.defineProperty(globalThis, 'Deno', { value: { version: { deno: version } }, configurable: true });
        }"""
    )
}

private fun restoreRuntime() {
    js(
        """{
        var real = globalThis.realRuntime;
        if (real) {
            delete globalThis.process;
            delete globalThis.Deno;
            if (real[0]) Object.defineProperty(globalThis, 'process', real[0]);
            if (real[1]) Object.defineProperty(globalThis, 'Deno', real[1]);
            delete globalThis.realRuntime;
        }
        }"""
    )
}
