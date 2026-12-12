package dev.first2d.engine

import dev.first2d.engine.core.Game
import dev.first2d.engine.input.Button
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.*
import dev.first2d.engine.sprite.Sprite
import kotlin.test.*

class SignalTest {
    private val hero = GameObject("Hero", Transform(60f, 520f, 40f, 40f), Sprite("pilot"), Role.PLAYER)
    private val plate = hero.copy(id = "switch", name = "Switch", role = Role.DECOR, transform = hero.transform.copy(x = 146f))
    private val gate = plate.copy(id = "door", name = "Door", role = Role.BLOCK, transform = hero.transform.copy(x = 250f))
    private val scene = Scene(objects = listOf(hero, plate, gate))
    @Test fun pressurePlateOpensRealCollisionAndRestartsClosed() {
        val open = Signal(Event.ENTER, Condition.ALWAYS, Command.TOGGLE, gate.id, plate.id)
        for (topDown in listOf(false, true)) {
            val level = scene.copy(world = World(topDown = topDown))
            fun drive(input: Scene) = Game(listOf(input), 0).apply {
                this.input.key(Button.RIGHT, true)
                for (i in 0..9) frame(i * 100_000_000L)
            }
            val closed = drive(level)
            assertEquals(210f, closed.displayed(hero)!!.transform.x)
            val game = drive(level.copy(signals = listOf(open)))
            assertNull(game.displayed(gate)); assertTrue(game.displayed(hero)!!.transform.x > 300)
            game.restart(); assertEquals(gate, game.displayed(gate))
        }
    }
    @Test fun startDelayAndRepeatingSignalsUseSimulationTime() {
        val game = Game(listOf(scene.copy(signals = listOf(
            Signal(Event.START, Condition.ALWAYS, Command.MESSAGE, "Ready"),
            Signal(Event.AFTER, Condition.ALWAYS, Command.MESSAGE, "Go", millis = 200),
            Signal(Event.EVERY, Condition.GROUND, Command.TOGGLE, gate.id, millis = 100),
        ))), 0)
        game.frame(0); game.frame(100_000_000); assertEquals("Ready", game.notice); assertNull(game.displayed(gate))
        game.pause(); game.frame(4_000_000_000); assertEquals("Ready", game.notice)
        game.resume(); game.frame(4_000_000_000); game.frame(4_100_000_000)
        assertEquals("Go", game.notice); assertNotNull(game.displayed(gate))
    }
    @Test fun invisibleZoneRevealsAndThenHidesAPropWithoutChangingTheScene() {
        val prop = gate.copy(role = Role.DECOR, visible = false)
        val level = scene.copy(objects = listOf(hero, plate.copy(visible = false), prop), signals = listOf(
            Signal(Event.ENTER, Condition.ALWAYS, Command.SHOW, prop.id, plate.id),
            Signal(Event.LEAVE, Condition.ALWAYS, Command.HIDE, prop.id, plate.id)))
        val game = Game(listOf(level), 0)
        game.input.key(Button.RIGHT, true)
        game.frame(0); assertNull(game.displayed(prop))
        game.frame(100_000_000); game.frame(200_000_000)
        assertTrue(game.displayed(prop)!!.visible)
        game.frame(300_000_000); game.frame(400_000_000)
        assertNull(game.displayed(prop)); assertFalse(level.objects.last().visible)
    }
    @Test fun roleChangesDoNotSilentlyDropABrokenConnection() {
        val invalid = Signal(Event.START, Condition.ALWAYS, Command.HIDE, hero.id)
        val game = Game(listOf(scene.copy(signals = listOf(invalid))), 0)
        assertEquals(Game.Status.ERROR, game.status)
        assertTrue(game.error!!.contains("Signals #1"))
    }
    @Test fun targetedSceneJumpConsumesOneTickEvenWithACycle() {
        fun route(from: String, to: String) = scene.copy(id = from, signals = listOf(
            Signal(Event.START, Condition.ALWAYS, Command.LOAD, to)))
        val game = Game(listOf(route("one", "three"), scene, route("three", "one")), 0)
        game.frame(0); game.frame(9_000_000); assertEquals(2, game.index)
        game.frame(17_000_000); assertEquals(0, game.index)
    }
}
