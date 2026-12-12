package dev.first2d.editor

import dev.first2d.editor.scene.EditSession
import dev.first2d.engine.script.*
import dev.first2d.projects.Template
import kotlin.test.*

class SignalEditorTest {
    @Test fun timedMessageIsAuthoredOnSmallPhonePersistsAndRuns() = StudioHarness(590, 300).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Logic"); tap("Signals"); tap("New signal")
        tap("After delay"); response = "200"; tap("Time (ms)")
        response = "Ready!"; tap("Message text"); tap("Connect")
        assertEquals(Signal(Event.AFTER, Condition.ALWAYS, Command.MESSAGE, "Ready!", millis = 200),
            store.load().projects.first().scene.signals.single())
        tap("Close"); tap("Close"); tap("Play")
        studio.frame(0); studio.frame(100_000_000); assertEquals("", studio.game!!.notice)
        studio.frame(200_000_000); assertEquals("Ready!", studio.game!!.notice)
    } }

    @Test fun objectAndLevelPickersUseStableReferencesAndUndo() = StudioHarness(1280, 720).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Manage scenes"); response = "Vault"; tap("Duplicate scene")
        tap("Logic"); tap("Signals"); tap("New signal"); tap("Touch object"); tap("Hide object")
        tap("Connect"); assertTrue(studio.project!!.scene.signals.isEmpty())
        tap("Choose trigger"); tap("Choose Gem 2"); tap("Choose target"); tap("Choose Exit"); tap("Connect")
        val level = studio.project!!.scene
        val link = level.signals.single()
        assertEquals(level.objects.first { it.name == "Exit" }.id, link.value)
        assertEquals(level.objects.first { it.name == "Gem 2" }.id, link.source)
        tap("Edit signal 1"); tap("Go to scene"); tap("Choose scene"); tap("Choose Level 1"); tap("Connect")
        assertEquals(studio.project!!.scenes.first().id, studio.project!!.scene.signals.single().value)
        tap("Remove signal 1"); tap("Close"); tap("Close"); tap("Undo")
        assertEquals(Command.LOAD, studio.project!!.scene.signals.single().command)
        tap("Manage scenes"); tap("Scene Level 1"); tap("Manage scenes"); tap("Delete scene"); tap("Delete")
        assertTrue(studio.project!!.scene.signals.isEmpty())
        tap("Undo"); assertEquals(1, studio.project!!.scenes.last().signals.size)
    } }

    @Test fun deletingATriggerAndItsWiresIsOneTransaction() {
        val editor = EditSession(Template.FOREST.create("Game")) {}
        val source = editor.scene.objects.first()
        editor.signals(listOf(Signal(Event.LEAVE, Condition.GROUND, Command.MESSAGE, "Keep moving", source.id)))
        editor.select(source.id); editor.remove()
        assertTrue(editor.scene.signals.isEmpty())
        editor.undo(); assertEquals(source.id, editor.scene.signals.single().source)
    }
}
