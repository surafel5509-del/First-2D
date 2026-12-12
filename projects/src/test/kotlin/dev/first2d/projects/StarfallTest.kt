package dev.first2d.projects

import dev.first2d.engine.core.Game
import dev.first2d.engine.input.Button
import dev.first2d.engine.scene.Role
import kotlin.math.abs
import kotlin.test.*

class StarfallTest {
    @Test fun playTheFullySerializedCampaignUsingOnlyInput() {
        val source = Starfall.create()
        val project = ProjectJson.decode(ProjectJson.encode(source))
        assertEquals(source, project)
        val game = Game(project.scenes, 0)
        var time = 0L
        fun tick() { game.frame(time); time += 16_666_667L }
        fun position() = game.displayed(game.objects.single { it.role == Role.PLAYER })!!.transform
        tick(); tick()
        game.input.key(Button.RIGHT, true)
        val jumps = ArrayDeque(listOf(274f, 579f, 1398f, 1902f))
        var checkpoint = false
        var furthest = 0f
        for (i in 0..570) {
            if (game.index != 0) break
            val x = position().x
            if (jumps.isNotEmpty() && x >= jumps.first()) {
                game.input.key(Button.JUMP, true); game.input.key(Button.JUMP, false); jumps.removeFirst()
            }
            checkpoint = checkpoint || game.checkpoint != null
            furthest = maxOf(furthest, x)
            tick()
        }
        game.input.clear()
        assertTrue(checkpoint)
        assertEquals(1, game.index, "Blocked at $furthest, now ${position()}, ${game.score}/${game.total}, ${game.respawns} falls")
        assertTrue(game.scene.world.topDown)
        assertEquals(.48f, game.scene.ambientLight)
        assertEquals(5, game.scene.lights.size)
        fun go(x: Int, y: Int) {
            for (i in 0..240) {
                if (game.status == Game.Status.COMPLETE) return
                val dx = x - position().x; val dy = y - position().y
                game.input.key(Button.LEFT, dx < -3); game.input.key(Button.RIGHT, dx > 3)
                game.input.key(Button.UP, dy < -3); game.input.key(Button.DOWN, dy > 3)
                if (abs(dx) <= 3 && abs(dy) <= 3) return
                tick()
            }
            fail("Could not reach $x, $y from ${position()}")
        }
        go(192, 160); go(192, 560); go(544, 560); go(544, 160); go(880, 160)
        val gate = game.scene.objects.single { it.role == Role.BLOCK }
        assertNotNull(game.displayed(gate))
        go(880, 560); go(1165, 560)
        assertNull(game.displayed(gate)); assertEquals("Vault gate open", game.notice)
        go(1165, 160)
        assertEquals(game.total, game.score)
        assertEquals(Game.Status.COMPLETE, game.status)
    }
}
