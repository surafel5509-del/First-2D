package dev.first2d.editor

import dev.first2d.engine.core.Game
import kotlin.test.*

class DebugTest {
    @Test fun debuggerSamplesActualIntervalsAndAdvancesOnePausedTick() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); val before = studio.project!!
        tap("Play"); tap("Debug"); tap("Colliders"); tap("1×")
        val game = studio.game!!
        for (i in 0..120) studio.frame(i * 1_000_000_000L / 60)
        assertEquals(60f, game.meter.fps, .01f)
        assertEquals(120L, game.ticks)
        tap("Hold"); studio.frame(9_000_000_000L)
        assertEquals(120L, game.ticks)
        tap("Step"); assertEquals(121L, game.ticks); assertEquals(Game.Status.PAUSED, game.status)
        tap("Resume"); studio.frame(40_000_000_000L); assertEquals(121L, game.ticks)
        tap("Editor"); assertEquals(before, studio.project)
    } }
}
