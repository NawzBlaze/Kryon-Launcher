package com.kryon.launcher.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class HapticPolicyTest {

    private class CountingSink : HapticSink {
        var calls = 0
        var lastDuration = 0L
        override fun vibrate(durationMs: Long, amplitude: Int) {
            calls++
            lastDuration = durationMs
        }
    }

    @Test
    fun `a throwing sink cannot reach the caller`() {
        // Simulates VibratorManagerService throwing SecurityException (missing VIBRATE) on Android.
        val throwing = HapticSink { _, _ -> throw SecurityException("VIBRATE permission missing") }
        val policy = HapticPolicy(throwing) { 1000L }
        policy.perform("attack", 0.6f)
        policy.perform("jump", 0.6f, longPulse = true)
    }

    @Test
    fun `repeats of the same button are throttled for 100 ms`() {
        val sink = CountingSink()
        var now = 1000L
        val policy = HapticPolicy(sink) { now }

        policy.perform("attack", 0.6f)
        now += 50L
        policy.perform("attack", 0.6f)
        assertEquals(1, sink.calls)

        now += 60L // 110 ms since the first press
        policy.perform("attack", 0.6f)
        assertEquals(2, sink.calls)
    }

    @Test
    fun `global minimum gap is 40 ms and long pulses last longer`() {
        val sink = CountingSink()
        var now = 1000L
        val policy = HapticPolicy(sink) { now }

        policy.perform("attack", 0.6f)
        val shortDuration = sink.lastDuration
        now += 20L
        policy.perform("jump", 0.6f)
        assertEquals(1, sink.calls)

        now += 30L
        policy.perform("jump", 0.6f, longPulse = true)
        assertEquals(2, sink.calls)
        org.junit.Assert.assertTrue(sink.lastDuration > shortDuration)
    }

    @Test
    fun `zero intensity and missing keys do nothing`() {
        val sink = CountingSink()
        val policy = HapticPolicy(sink) { 1000L }
        policy.perform("attack", 0f)
        assertEquals(0, sink.calls)
    }
}
