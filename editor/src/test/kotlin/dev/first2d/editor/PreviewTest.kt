package dev.first2d.editor

import dev.first2d.engine.core.Game
import dev.first2d.engine.scene.Role
import kotlin.test.*

class PreviewTest {
    @Test fun multiTouchAndKeyboardPauseRestartAndReturnDoNotMutateProject() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); val project = studio.project
        tap("Play"); assertTrue(studio.running)
        val game = studio.workspace!!.preview!!.game
        val player = game.objects.single { it.role == Role.PLAYER }
        val right = action("Right"); val jump = action("Jump")
        studio.frame(0); studio.frame(16_666_667L)
        studio.down(0, right.cx, right.cy); studio.down(1, jump.cx, jump.cy)
        studio.frame(100_000_000); draw()
        assertTrue(game.displayed(player)!!.transform.x > player.transform.x)
        assertTrue(game.displayed(player)!!.transform.y < player.transform.y)
        studio.up(1, jump.cx, jump.cy); studio.up(0, right.cx, right.cy)
        tap("Pause"); assertFalse(studio.running); tap("Resume"); assertTrue(studio.running)
        studio.key("pause", true); draw(); tap("Restart"); assertEquals(player, game.displayed(player))
        studio.pause(); assertEquals(Game.Status.PAUSED, game.status); draw(); tap("Editor")
        assertEquals(project, studio.project)
        assertEquals(project, store.load().projects.first())
    } }
    @Test fun missingPlayerCanBeCorrectedInEditor() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("New project"); tap("Create project"); tap("Play"); assertFalse(studio.running)
        tap("Editor"); tap("Add object"); tap("Add Player"); tap("Play"); assertTrue(studio.running)
    } }
}
