package dev.first2d.engine

import dev.first2d.engine.core.Box
import dev.first2d.engine.physics.PlatformBody
import dev.first2d.engine.scene.*
import kotlin.math.hypot
import kotlin.test.*

class OverheadTest {
    @Test fun normalizedSpeedNoGravityAndWallSlide() {
        val start = Transform(150f, 150f, 40f, 40f)
        val world = World(speed = 300, topDown = true)
        val player = PlatformBody(start, listOf(Box(320f, 40f, 10f, 500f)), world)
        repeat(30) { player.step(0, true, 1f / 120) }
        assertEquals(start, player.transform)
        repeat(60) { player.step(1, false, 1f / 120, 1) }
        assertEquals(150f, hypot(player.transform.x - start.x, player.transform.y - start.y), .01f)
        repeat(70) { player.step(1, false, 1f / 120, 1) }
        assertEquals(300f, player.transform.x); assertTrue(player.transform.y > 300)
    }
}
