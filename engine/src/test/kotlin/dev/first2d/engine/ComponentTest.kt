package dev.first2d.engine

import dev.first2d.engine.core.Game
import dev.first2d.engine.input.Button
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.*
import dev.first2d.engine.sprite.Sprite
import kotlin.test.*

class ComponentTest {
    private fun obj(role: Role, x: Float = 100f) = GameObject(role.title, Transform(x, 520f, 40f, 40f), Sprite("pilot"), role)
    private val hero = obj(Role.PLAYER)
    @Test fun movingLedgeCarriesPlayerAndCyclesWithoutDrift() {
        val lift = obj(Role.SOLID).copy(transform = Transform(100f, 420f, 128f, 40f),
            components = Components(dx = 240, dy = -180, periodMs = 2000))
        val player = hero.copy(transform = hero.transform.copy(y = 380f))
        val game = Game(listOf(Scene(objects = listOf(lift, player))), 0)
        for (i in 0..20) {
            game.frame(i * 100_000_000L)
            val position = game.displayed(player)!!.transform
            val platform = game.displayed(lift)!!.transform
            assertEquals(platform.bounds.y, position.bounds.bottom, .05f)
            assertEquals(platform.x, position.x, .1f)
            if (i == 10) assertEquals(340f, position.x, .1f)
        }
        assertEquals(100f, game.displayed(lift)!!.transform.x, .1f)
    }
    @Test fun checkpointSurvivesHazardButNotRestart() {
        val checkpoint = obj(Role.BEACON, 220f)
        val game = Game(listOf(Scene(objects = listOf(hero, obj(Role.PICKUP), checkpoint, obj(Role.HAZARD, 370f)))), 0)
        game.input.key(Button.RIGHT, true)
        for (i in 0..8) game.frame(i * 100_000_000L)
        assertEquals(1, game.respawns); assertEquals(1, game.score); assertEquals(checkpoint.id, game.checkpoint)
        assertTrue(game.displayed(hero)!!.transform.x in 180f..230f)
        game.restart(); assertNull(game.checkpoint); assertEquals(0, game.respawns)
    }
    @Test fun sensorsAreEdgeTriggeredAndScriptsOverrideDefaults() {
        val scene = Scene(objects = listOf(hero, obj(Role.HAZARD)))
        fun run(s: Scene) = Game(listOf(s), 0).apply { frame(0); frame(100_000_000L) }
        assertEquals(1, run(scene).respawns)
        val changed = run(scene.copy(script = listOf(Link(Trigger.HAZARD, Condition.ALWAYS, Effect.BOUNCE))))
        assertEquals(0, changed.respawns); assertTrue(changed.displayed(hero)!!.transform.y < 490f)
        val far = obj(Role.HAZARD, 132f).copy(components = Components(hitbox = 40))
        assertEquals(0, run(scene.copy(objects = listOf(hero, far))).respawns)
    }
    @Test fun movingCollectibleUsesRenderedPositionAndSceneRemainsImmutable() {
        val gem = obj(Role.PICKUP, 300f).copy(components = Components(-200, 0, 1400, 180))
        val game = Game(listOf(Scene(objects = listOf(hero, gem))), 0)
        game.frame(0); game.frame(100_000_000L)
        assertEquals(18f, game.displayed(gem)!!.transform.rotation, .01f)
        for (i in 2..8) game.frame(i * 100_000_000L)
        assertEquals(1, game.score); assertNull(game.displayed(gem)); assertEquals(300f, gem.transform.x)
    }
}
