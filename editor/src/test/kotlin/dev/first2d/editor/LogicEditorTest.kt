package dev.first2d.editor

import dev.first2d.engine.script.*
import kotlin.test.*

class LogicEditorTest {
    @Test fun connectReopenEditAndRemove() = StudioHarness(640, 320).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Logic"); tap("New link"); tap("Land on platform")
        tap("Always"); tap("Bounce"); tap("Connect")
        val saved = store.load().projects.first().scene.script
        assertEquals(Link(Trigger.LAND, Condition.ALWAYS, Effect.BOUNCE), saved.last())
        tap("Edit link 1"); tap("Move right"); tap("Connect")
        assertEquals(Effect.RIGHT, studio.project!!.scene.script.first().action)
        tap("Remove link 1"); assertEquals(5, studio.project!!.scene.script.size)
        tap("Reset defaults"); assertEquals(platformer, studio.project!!.scene.script)
    } }
    @Test fun reuseAcrossScenesIsOneUndoStep() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Manage scenes"); response = "Test"; tap("New scene")
        tap("Logic"); tap("Remove link 2"); tap("Use in all scenes")
        assertTrue(studio.project!!.scenes.all { it.script.size == 4 })
        tap("Close"); tap("Undo"); assertEquals(5, studio.project!!.scenes.first().script.size)
    } }
}
