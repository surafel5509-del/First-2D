package io.first2d.verification

import io.first2d.engine.*
import io.first2d.runtime.Session
import io.first2d.runtime.graphics.View
import kotlin.math.abs

fun renderingChecks() = suite("camera / culling / isolated playback") {
    val doc = Project()
    doc.scenes.first().add("Camera").apply { camera = Camera(); transform.x = 30f }
    doc.scenes.add(Scene("Menu"))
    val game = Session(doc)
    game.world[1]!!.transform.x = 50f
    check(doc.scenes.first().entities.first().transform.x == 30f)
    val view = View().set(100, 50, 1280, 800).game(game.world)
    check(view.width == 1280 && view.height == 720 && view.y == 90)
    check(abs(view.worldX(740f) - 50f) < .001f)
    check(abs(view.screenY(view.worldY(120f)) - 120f) < .001f)
    check(!view.visible(800f, 0f, 10f) && view.visible(555f, 0f, 50f))
    game.changeScene("Menu")
    check(game.index == 0)
    game.clock.singleStep(game)
    check(game.index == 1 && game.world.scene.entities.isEmpty())
}
