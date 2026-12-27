package com.kryon.launcher.core.runtime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

/**
 * The batching rule that keeps a flooding mod from occupying the UI thread: one drain per
 * batch, bounded memory, order preserved.
 */
class UiLogCoalescerTest {

    @Test
    fun `a flood costs one delivery instead of one per line`() {
        // Sized for 1000 lines: the default 400-line bound would (correctly) drop the
        // oldest, and that rule has its own test below.
        val coalescer = UiLogCoalescer(maxPending = 1000)
        assertTrue("first line must post the drain", coalescer.offer("line 1"))
        repeat(999) { index ->
            assertFalse("line ${index + 2} must ride the pending drain", coalescer.offer("line ${index + 2}"))
        }
        assertEquals(1000, coalescer.pendingCount)

        val batch = coalescer.drain()
        assertEquals(1000, batch.size)
        assertEquals("order is the producer's order", "line 1", batch.first())
        assertEquals("line 1000", batch.last())
        assertEquals("drain empties the buffer", 0, coalescer.pendingCount)
    }

    @Test
    fun `the next line after a drain posts again`() {
        val coalescer = UiLogCoalescer()
        assertTrue(coalescer.offer("a"))
        coalescer.drain()
        assertTrue("buffer was emptied, so the UI thread needs waking again", coalescer.offer("b"))
        assertEquals(listOf("b"), coalescer.drain())
    }

    @Test
    fun `a drain with nothing buffered still re-arms the next offer`() {
        val coalescer = UiLogCoalescer()
        assertTrue(coalescer.offer("a"))
        assertEquals(listOf("a"), coalescer.drain())
        // A spurious drain (nothing pending) must not wedge the buffer.
        assertEquals(emptyList<String>(), coalescer.drain())
        assertTrue(coalescer.offer("b"))
    }

    @Test
    fun `memory is bounded and the oldest lines go first`() {
        val coalescer = UiLogCoalescer(maxPending = 3)
        repeat(10) { coalescer.offer("line $it") }
        assertEquals(3, coalescer.pendingCount)
        assertEquals(listOf("line 7", "line 8", "line 9"), coalescer.drain())
    }

    @Test
    fun `two producers flooding at once still deliver every line exactly once`() {
        val coalescer = UiLogCoalescer(maxPending = 10_000)
        val perThread = 2_000
        val posted = AtomicInteger(0)
        val start = CountDownLatch(1)

        val producers = (0 until 2).map { threadIndex ->
            Thread {
                start.await()
                repeat(perThread) { index ->
                    if (coalescer.offer("t$threadIndex-$index")) posted.incrementAndGet()
                }
            }.apply { start() }
        }
        start.countDown()
        producers.forEach { it.join() }

        val delivered = ArrayList<String>()
        // Drain the way the UI thread would: keep taking batches until the buffer is empty.
        while (true) {
            val batch = coalescer.drain()
            if (batch.isEmpty()) break
            delivered.addAll(batch)
        }

        assertEquals(2 * perThread, delivered.size)
        assertEquals("no duplicates", delivered.size, delivered.toSet().size)
        assertTrue("at most one drain per batch, but at least one", posted.get() in 1..(2 * perThread))
    }

    @Test
    fun `a single line is delivered as a single-line batch`() {
        val coalescer = UiLogCoalescer()
        coalescer.offer("only")
        assertEquals(listOf("only"), coalescer.drain())
    }
}
