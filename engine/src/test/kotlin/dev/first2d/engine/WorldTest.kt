package dev.first2d.engine

import dev.first2d.engine.core.*
import dev.first2d.engine.input.Button
import dev.first2d.engine.render.Camera2D
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import kotlin.test.*

class WorldTest {
    @Test fun trackingWindowIsClampedInBothAxes() {
        val world = World(2880, 1600)
        assertEquals(STAGE, world.window(Point(100f, 100f)))
        assertEquals(Box(1920f, 1060f, 960f, 540f), world.window(Point(2850f, 1580f)))
        assertEquals(world.bounds, world.copy(follow = false).window(Point(0f, 0f)))
        val camera = Camera2D()
        camera.frame(world.window(Point(1584f, 530f)))
        assertEquals(STAGE.center, camera.screen(Point(1584f, 530f)))
        assertFalse(camera.sees(Transform(120f, 150f, 64f, 64f)))
        assertTrue(camera.sees(Transform(1100f, 530f, 64f, 64f, 45f)))
    }

    @Test fun controllerAndRuntimeTravelBeyondOneScreen() {
        val player = GameObject("Hero", Transform(80f, 512f, 56f, 56f), Sprite("pilot"), Role.PLAYER)
        val game = Game(listOf(Scene(objects = listOf(player), world = World(width = 2400, speed = 600))), 0)
        game.input.key(Button.RIGHT, true)
        for (i in 0..20) game.frame(i * 100_000_000L)
        assertEquals(1280f, game.displayed(player)!!.transform.x, .05f)
        assertEquals(1280f, game.window.cx, .05f)
        for (i in 21..50) game.frame(i * 100_000_000L)
        assertEquals(2400f, game.window.right)
        assertEquals(2372f, game.displayed(player)!!.transform.x)
        game.restart(); assertEquals(STAGE, game.window)
    }
}
