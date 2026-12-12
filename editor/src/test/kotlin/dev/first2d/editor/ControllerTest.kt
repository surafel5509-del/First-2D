package dev.first2d.editor

import kotlin.test.*

class ControllerTest {
    @Test fun changingGameGenrePersistsAndBindsKeyboardAndTouch() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("New project"); tap("Create project"); tap("Add object"); tap("Add Player")
        tap("World"); tap("Top-down"); tap("Apply"); tap("Play")
        assertTrue(store.load().projects.first().scene.world.topDown)
        val game = studio.game!!; val player = game.objects.single()
        studio.frame(0); studio.key("up", true); studio.frame(100_000_000); studio.key("up", false)
        assertTrue(game.displayed(player)!!.transform.y < player.transform.y)
        val down = action("Down")
        studio.down(3, down.cx, down.cy); studio.frame(200_000_000); studio.up(3, down.cx, down.cy)
        assertEquals(player.transform.y, game.displayed(player)!!.transform.y, .01f)
    } }
}
