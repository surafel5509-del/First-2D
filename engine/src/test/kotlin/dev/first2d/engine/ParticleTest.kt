package dev.first2d.engine

import dev.first2d.engine.effects.*
import dev.first2d.engine.core.Game
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import kotlin.test.*

class ParticleTest {
    @Test fun boundedPoolRecyclesAndPausingFreezesEmitters() {
        val pool = Particles()
        pool.emit(STAGE, Emission.SPARKS, 9000); assertEquals(384, pool.count)
        pool.advance(2.1f); assertEquals(0, pool.count)
        val hero = GameObject("Player", Transform(120f, 330f, 40f, 40f), Sprite("pilot"), Role.PLAYER,
            components = Components(emission = Emission.TRAIL, rate = 20))
        val game = Game(listOf(Scene(objects = listOf(hero))), 0)
        game.frame(0L); game.frame(100_000_000); assertEquals(2, game.particles.count)
        game.pause(); game.frame(120_000_000); assertEquals(2, game.particles.count)
        game.restart(); assertEquals(0, game.particles.count)
    }
}
