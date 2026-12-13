package dev.first2d.engine

import dev.first2d.engine.core.Game
import dev.first2d.engine.input.Button
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import kotlin.test.*

class TankShooterTest {
    private fun fixture(enemyX: Float = 320f): Game {
        val objects = listOf(
            GameObject("Player", Transform(120f, 270f, 48f, 48f, 90f), Sprite("tank_blue"), Role.PLAYER),
            GameObject("Raider", Transform(enemyX, 270f, 48f, 48f), Sprite("tank_red"), Role.HAZARD),
            GameObject("Base", Transform(900f, 270f, 64f, 64f), Sprite("tank_base"), Role.GOAL),
        )
        return Game(listOf(Scene(objects = objects, world = World(topDown = true, tankShooter = true))), 0)
    }

    private fun step(game: Game, frames: Int) {
        var nanos = 0L
        repeat(frames) { nanos += 16_666_667L; game.frame(nanos) }
    }

    @Test fun fireCreatesTransientShellsThatDamageEnemyAndUnlockTheExit() {
        val game = fixture()
        val player = game.objects.first { it.role == Role.PLAYER }
        game.input.key(Button.FIRE, true)
        step(game, 100)
        game.input.key(Button.FIRE, false)
        assertEquals(1, game.tankKills)
        assertEquals(1, game.tankEnemies)
        step(game, 120)
        assertTrue(game.renderObjects().none { it.name == "Shell" }, "expired or impact shells are removed")
        assertNull(game.displayed(game.objects.first { it.role == Role.HAZARD }))
        assertEquals(Game.Status.RUNNING, game.status)
        assertNotNull(game.displayed(player))
    }

    @Test fun enemiesPursueThePlayerAndFireHostileShells() {
        val game = fixture(800f)
        val enemy = game.objects.first { it.role == Role.HAZARD }
        val before = game.displayed(enemy)!!.transform.x
        step(game, 75)
        assertTrue(game.displayed(enemy)!!.transform.x < before)
        assertTrue(game.renderObjects().any { it.name == "Shell" }, "enemy weapons join the normal render list")
    }

    @Test fun enemyContactConsumesOneLifeAndRespawnGracePreventsRepeatedDamage() {
        val game = fixture(140f)
        step(game, 2)
        assertEquals(2, game.tankLives)
        step(game, 30)
        assertEquals(2, game.tankLives)
        assertEquals(Game.Status.RUNNING, game.status)
    }

}
