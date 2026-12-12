package dev.first2d.engine

import dev.first2d.engine.core.Game
import dev.first2d.engine.input.Button
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.*
import dev.first2d.engine.sprite.Sprite
import kotlin.test.*

class ScriptTest {
    private val player = GameObject("Hero", Transform(400f, 520f, 40f, 40f), Sprite("pilot"), Role.PLAYER)
    @Test fun compatiblePortsAndFallbacks() {
        assertFails { Link(Trigger.LEFT, Condition.GROUND, Effect.COLLECT) }
        val script = VisualScript(platformer + Link(Trigger.LEFT, Condition.AIR, Effect.RIGHT))
        assertEquals(Effect.LEFT, script.resolve(Trigger.LEFT, true, false))
        assertEquals(Effect.RIGHT, script.resolve(Trigger.LEFT, false, false))
        assertFails { Scene(script = platformer + platformer) }
    }
    @Test fun rewiringChangesTheGame() {
        val scene = Scene(objects = listOf(player), script = listOf(Link(Trigger.LEFT, Condition.ALWAYS, Effect.RIGHT),
            Link(Trigger.JUMP, Condition.GROUND, Effect.NEXT)))
        val game = Game(listOf(scene, scene.copy(name = "Second")), 0)
        game.frame(0); game.input.key(Button.LEFT, true); game.frame(60_000_000)
        assertTrue(game.displayed(player)!!.transform.x > 400)
        game.input.key(Button.JUMP, true); game.frame(100_000_000)
        assertEquals("Second", game.scene.name)
    }
    @Test fun landingCanTriggerBounce() {
        val game = Game(listOf(Scene(objects = listOf(player), script = listOf(
            Link(Trigger.LAND, Condition.ALWAYS, Effect.BOUNCE)))), 0)
        game.frame(0); game.frame(100_000_000)
        assertTrue(game.displayed(player)!!.transform.y < 480)
    }
}
