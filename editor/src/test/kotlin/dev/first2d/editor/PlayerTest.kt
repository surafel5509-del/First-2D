package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.projects.Template
import dev.first2d.runtime.*
import kotlin.test.*

class PlayerTest {
    @Test fun standalonePlayerHasNoEditorControls() {
        val player = Player(Template.CITY.create("Play"), dev.first2d.engine.audio.AudioMixer(TestAudio()), false) {}
        val ui = Ui(Raster(1120, 630), Box(0f, 0f, 1120f, 630f), Controls())
        player.draw(ui)
        val actions = ui.controls.actions.map { it.label }
        assertTrue(actions.containsAll(listOf("Left", "Right", "Jump", "Pause", "Restart", "Exit")))
        assertFalse("Editor" in actions)
    }

    @Test fun saveWritesReachTheHostOncePerChange() {
        val script = """
            function on_start()
                save.set_number("coins", save.number("coins") + 1)
                game.after(0.1, function() save.set_flag("kept", true) end)
            end
        """.trimIndent()
        val project = Template.CITY.create("Saved").let { it.copy(scenes = it.scenes.map { scene -> scene.copy(luaScript = script) }) }
        val kept = ArrayList<String>()
        val player = Player(project, dev.first2d.engine.audio.AudioMixer(TestAudio()), editor = false,
            saved = "first2d-save:1\ncoins=n:4.0\n", persist = { kept += it }) {}
        val ui = Ui(Raster(1120, 630), Box(0f, 0f, 1120f, 630f), Controls())
        // The script saved on start: the first frame presented hands the host the whole save, once.
        player.draw(ui)
        assertEquals(listOf("first2d-save:1\ncoins=n:5.0\n"), kept)
        player.draw(ui)
        assertEquals(1, kept.size)
        // A later step saves again, and the frame that shows it stores it.
        player.game.frame(0)
        repeat(12) { player.game.frame(16_666_667L * (it + 1)) }
        player.draw(ui)
        assertEquals(2, kept.size)
        assertTrue(kept.last().contains("coins=n:5.0"), kept.last())
        assertTrue(kept.last().contains("kept=b:1"), kept.last())
        // Starting the save over empties it in the game and wherever the host keeps it.
        player.resetSave()
        assertEquals("first2d-save:1\n", kept.last())
        assertEquals(3, kept.size)
        assertEquals(0, player.game.save.data.size)
    }
}
