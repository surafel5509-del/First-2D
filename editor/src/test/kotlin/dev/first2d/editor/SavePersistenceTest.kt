package dev.first2d.editor

import dev.first2d.projects.Project
import dev.first2d.projects.ProjectStore
import dev.first2d.projects.Template
import kotlin.test.*

/** What a game saves outlives one run: Play keeps it for its project, and Pause can start it over. */
class SavePersistenceTest {
    /**
     * A project whose script counts its runs in the save, a tenth of a second after each start, so that a
     * run only counts once its frames have advanced.
     */
    private fun counter(): Project {
        val script = """
            function on_start()
                game.after(0.1, function() save.set_number("runs", save.number("runs") + 1) end)
            end
        """.trimIndent()
        return Template.CITY.create("Counter").let { it.copy(scenes = it.scenes.map { scene -> scene.copy(luaScript = script) }) }
    }

    /** A studio whose library holds [project] and nothing else, so Home offers exactly that game. */
    private fun library(project: Project): (ProjectStore) -> Unit = { it.save(project) }

    /** Plays far enough for the script to save, presenting frames as a host does. */
    private fun StudioHarness.play() {
        tap("Play")
        advance()
    }
    private fun StudioHarness.advance() {
        studio.frame(0)
        repeat(12) { studio.frame(16_666_667L * (it + 1)) }
        draw()
    }
    private fun StudioHarness.runs() = studio.game!!.save.data.number("runs")
    private fun StudioHarness.saved(project: Project) = texts["save.${project.id}"]

    @Test fun playKeepsAProjectsSaveBetweenSessions() {
        val project = counter()
        StudioHarness(seed = library(project)).use { rig -> with(rig) {
            draw(); tap("Open Counter")
            // Nothing is offered to start over until the game has saved something.
            tap("Play"); tap("Pause")
            assertTrue(studio.actions.none { it.label == "Reset save data" })
            tap("Resume"); advance()
            assertEquals(1f, runs())
            tap("Pause")
            assertTrue(studio.actions.any { it.label == "Reset save data" })
            tap("Resume"); tap("Editor")
            assertEquals("first2d-save:1\nruns=n:1.0\n", saved(project))
            // The next session starts from what the last one saved.
            play()
            assertEquals(2f, runs())
            tap("Editor")
            assertEquals("first2d-save:1\nruns=n:2.0\n", saved(project))
            assertEquals(setOf("save.${project.id}"), texts.keys)
        } }
    }

    @Test fun savedDataIsNotPartOfTheProject() {
        val project = counter()
        StudioHarness(seed = library(project)).use { rig -> with(rig) {
            draw(); tap("Open Counter")
            val opened = studio.project
            play(); assertEquals(1f, runs())
            // Nothing written to the save touches the project on disk.
            tap("Editor")
            assertEquals(opened, store.load().projects.single())
            assertEquals(setOf("save.${project.id}"), texts.keys)
        } }
        // The same project on a host that has never played it starts from an empty save.
        StudioHarness(seed = library(project)).use { rig -> with(rig) {
            draw(); tap("Open Counter")
            play(); assertEquals(1f, runs())
            // Deleting the project takes its save with it.
            tap("Editor"); tap("Back")
            tap("Options for Counter"); tap("Delete"); tap("Delete")
            assertTrue("save.${project.id}" !in texts)
            assertTrue(store.load().projects.isEmpty())
        } }
    }

    @Test fun pauseStartsTheSaveOver() {
        val project = counter()
        StudioHarness(seed = library(project)).use { rig -> with(rig) {
        draw(); tap("Open Counter")
        play(); assertEquals(1f, runs())
        tap("Editor")
        play(); assertEquals(2f, runs())
        tap("Pause"); tap("Reset save data")
        // An emptied save is stored as empty, and the offer is withdrawn until something is saved again.
        assertEquals("first2d-save:1\n", saved(project))
        assertEquals(0, studio.game!!.save.data.size)
        assertTrue(studio.actions.none { it.label == "Reset save data" })
        tap("Resume"); tap("Editor")
        play(); assertEquals(1f, runs())
    } }
    }
}
