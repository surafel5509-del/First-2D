package dev.first2d.projects

import dev.first2d.engine.core.Game
import dev.first2d.engine.input.Button
import dev.first2d.engine.scene.Role
import kotlin.math.abs
import kotlin.test.*

class TemplateTest {
    @Test fun allExamplesCanBeCompletedWithJustMovementAndJump() {
        for (template in Template.entries.drop(1)) {
            val project = template.create(template.title)
            val game = Game(project.scenes, 0)
            var time = 0L
            val player = game.objects.single { it.role == Role.PLAYER }
            game.frame(time)
            fun tick() { time += 16_666_667L; game.frame(time) }
            repeat(4) { tick() }
            for (platform in game.objects.filter { it.role == Role.SOLID }.drop(1)) {
                game.input.key(Button.JUMP, true)
                game.input.key(Button.JUMP, false)
                repeat(72) {
                    val dx = platform.transform.x - game.displayed(player)!!.transform.x
                    game.input.key(Button.LEFT, dx < -4)
                    game.input.key(Button.RIGHT, dx > 4)
                    tick()
                }
                if (game.status == Game.Status.RUNNING) {
                    val bottom = game.displayed(player)!!.transform.bounds.bottom
                    assertTrue(abs(bottom - platform.transform.bounds.y) < .01f, "$template: missed ${platform.name}")
                }
            }
            assertEquals(game.total, game.score, template.name)
            assertEquals(Game.Status.COMPLETE, game.status, template.name)
        }
    }
}
