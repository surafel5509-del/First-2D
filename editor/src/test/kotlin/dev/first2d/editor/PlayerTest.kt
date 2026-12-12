package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.projects.Template
import dev.first2d.runtime.*
import kotlin.test.*

class PlayerTest {
    @Test fun standalonePlayerHasNoEditorControls() {
        val player = Player(Template.CITY.create("Play"), TestAudio(), false) {}
        val ui = Ui(Raster(1120, 630), Box(0f, 0f, 1120f, 630f), Controls())
        player.draw(ui)
        val actions = ui.controls.actions.map { it.label }
        assertTrue(actions.containsAll(listOf("Left", "Right", "Jump", "Pause", "Restart", "Exit")))
        assertFalse("Editor" in actions)
    }
}
