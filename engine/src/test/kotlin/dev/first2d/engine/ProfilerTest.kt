package dev.first2d.engine

import dev.first2d.engine.core.Profiler
import kotlin.test.*

class ProfilerTest {
    private val ms = 1_000_000L

    @Test fun sectionsKeepFirstUseOrderAndShareOfTheLastFrame() {
        val profiler = Profiler()
        assertNull(profiler.hottest()); assertTrue(profiler.entries().isEmpty()); assertEquals(0L, profiler.frames)
        assertEquals(0L, profiler.frameNanos)
        profiler.beginFrame()
        profiler.record("physics", 2 * ms); profiler.record("scripts", 1 * ms); profiler.record("physics", 1 * ms)
        profiler.endFrame()
        val entries = profiler.entries()
        assertEquals(listOf("physics", "scripts"), entries.map { it.name }, "first-use order, not alphabetical")
        assertEquals(1f, entries[0].lastMs, .0001f, "the latest sample, not the sum"); assertEquals(1.5f, entries[0].meanMs, .0001f)
        assertEquals(2f, entries[0].peakMs, .0001f); assertEquals(1f, entries[1].lastMs, .0001f)
        assertEquals(4 * ms, profiler.frameNanos, "the frame cost is the sum of its samples")
        assertEquals(.25f, entries[0].share, .0001f); assertEquals(.25f, entries[1].share, .0001f)
        assertEquals("physics", profiler.hottest()!!.name)
        assertEquals(4f, profiler.history().last(), .0001f)
        profiler.beginFrame()
        profiler.measure("scripts") { 7 }
        profiler.endFrame()
        val after = profiler.entries()
        assertEquals(1.5f, after[0].meanMs, .0001f); assertEquals(.5f, after[1].meanMs, .01f)
        assertEquals(1f, after[1].share, .0001f, "the only sample of this frame carries all of its cost")
        assertEquals("physics", profiler.hottest()!!.name, "the heavier latest sample wins")
        assertTrue(after[1].lastMs >= 0f)
    }

    @Test fun historyIsARingOfTheMostRecentFrames() {
        val profiler = Profiler()
        repeat(11) { i ->
            profiler.beginFrame(); profiler.record("work", i * ms); profiler.endFrame()
        }
        assertEquals(11L, profiler.frames)
        val short = profiler.history()
        assertEquals(Profiler.HISTORY, short.size)
        assertEquals(120, short.size)
        for (i in 0 until 109) assertEquals(0f, short[i], "padding before the first frame")
        for (i in 0..10) assertEquals(i.toFloat(), short[109 + i], .0001f)
        assertEquals(listOf(8f, 9f, 10f), profiler.history(3).toList())
        repeat(119) { i -> profiler.beginFrame(); profiler.record("work", (11 + i) * ms); profiler.endFrame() }
        assertEquals(130L, profiler.frames)
        val ring = profiler.history()
        assertEquals(120, ring.size)
        for (i in 0 until 120) assertEquals((10 + i).toFloat(), ring[i], .0001f, "oldest to newest: $i")
        assertEquals(0, profiler.history(0).size); assertEquals(120, profiler.history(500).size)
        profiler.reset()
        assertEquals(0L, profiler.frames); assertEquals(0L, profiler.frameNanos)
        for (cost in profiler.history()) assertEquals(0f, cost)
        assertNull(profiler.hottest())
        assertEquals(listOf("work"), profiler.entries().map { it.name }, "names survive a reset; their samples do not")
        assertEquals(0f, profiler.entries().single().meanMs); assertEquals(0f, profiler.entries().single().peakMs)
    }

    @Test fun measureRecordsOnSuccessAndFailureAlike() {
        val profiler = Profiler()
        profiler.beginFrame()
        val value = profiler.measure("hit") { "ok" }
        assertEquals("ok", value)
        assertFailsWith<IllegalStateException> { profiler.measure("miss") { error("boom") } }
        profiler.endFrame()
        assertEquals(listOf("hit", "miss"), profiler.entries().map { it.name })
        assertTrue(profiler.frameNanos >= 0L)
        assertEquals(1L, profiler.frames)
    }

    @Test fun sectionNamesAreCapped() {
        val profiler = Profiler()
        profiler.beginFrame()
        repeat(Profiler.MAX_SECTIONS + 10) { profiler.record("s$it", it * ms) }
        profiler.endFrame()
        assertEquals(Profiler.MAX_SECTIONS, profiler.entries().size)
        assertEquals("s0", profiler.entries().first().name)
        assertEquals("s${Profiler.MAX_SECTIONS - 1}", profiler.entries().last().name)
        assertEquals(Profiler.MAX_SECTIONS, 24)
    }
}
