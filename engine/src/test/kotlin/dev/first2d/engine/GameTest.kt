package dev.first2d.engine

import dev.first2d.engine.core.*
import dev.first2d.engine.input.*
import dev.first2d.engine.physics.PlatformBody
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import kotlin.test.*

class GameTest {
    private fun obj(role: Role, x: Float = 100f) =
        GameObject(role.name, Transform(x, 520f, 40f, 40f), Sprite("pilot"), role)

    @Test fun displayFrequencyIndependentWithBoundedCatchUp() {
        for (hz in listOf(30, 60, 90, 120, 144)) {
            var steps = 0
            val clock = FixedStep { steps++ }
            for (i in 0..hz) clock.frame(i * 1_000_000_000L / hz)
            assertEquals(120, steps)
            clock.frame(20_000_000_000L); assertEquals(132, steps)
            clock.reset(); clock.frame(40_000_000_000L); assertEquals(132, steps)
        }
    }
    @Test fun jumpAndLandOnOnePixelPlatform() {
        val body = PlatformBody(Transform(120f, 20f, 40f, 40f), listOf(Box(0f, 416f, 300f, 1f)))
        val input = GameInput()
        repeat(140) { body.step(input.axis, input.takeJump(), 1 / 120f) }
        assertEquals(396f, body.transform.y)
        input.touch(Button.JUMP, true); input.touch(Button.JUMP, false)
        repeat(46) { body.step(input.axis, input.takeJump(), 1 / 120f) }
        assertTrue(body.transform.y < 276f)
        repeat(80) { body.step(input.axis, input.takeJump(), 1 / 120f) }
        assertEquals(396f, body.transform.y)
    }
    @Test fun pauseDoesNotAccumulateTimeAndRestartDoesNotEditScene() {
        val player = obj(Role.PLAYER)
        val scene = Scene(objects = listOf(player))
        val game = Game(listOf(scene), 0)
        game.frame(0); game.input.key(Button.RIGHT, true); game.frame(100_000_000L)
        val moved = game.displayed(player)!!
        assertTrue(moved.transform.x > player.transform.x)
        game.pause(); game.frame(5_000_000_000L); game.resume(); game.frame(7_000_000_000L)
        assertEquals(moved, game.displayed(player))
        game.restart(); assertEquals(player, game.displayed(player)); assertSame(player, scene.objects.single())
    }
    @Test fun exitRequiresCollectiblesAndLoadsNextScene() {
        val player = obj(Role.PLAYER)
        val scene = Scene(objects = listOf(player, obj(Role.GOAL), obj(Role.PICKUP, 180f)))
        val second = Scene(objects = listOf(player, obj(Role.GOAL)))
        val game = Game(listOf(scene, second), 0)
        game.frame(0); game.frame(20_000_000L); assertTrue(game.needsGems)
        game.input.key(Button.RIGHT, true); game.frame(120_000_000L); game.frame(220_000_000L)
        assertEquals(1, game.score)
        game.input.key(Button.RIGHT, false); game.input.touch(Button.LEFT, true); game.frame(320_000_000L)
        assertEquals(1, game.index); assertEquals(Game.Status.COMPLETE, game.status)
        game.restart(); assertEquals(0, game.score); assertEquals(0, game.index)
    }
    @Test fun invalidPlayerShowsActionableError() {
        val game = Game(listOf(Scene()), 0)
        assertEquals(Game.Status.ERROR, game.status); assertTrue(game.error!!.contains("Player"))
    }
}
