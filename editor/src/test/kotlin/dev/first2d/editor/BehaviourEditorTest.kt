package dev.first2d.editor

import dev.first2d.engine.behaviour.Light
import dev.first2d.engine.behaviour.RigidBody
import dev.first2d.engine.physics.BodyType
import kotlin.test.*

class BehaviourEditorTest {
    private fun StudioHarness.gem() = store.load().projects.first().scene.objects.first { it.name == "Gem 1" }

    @Test fun attachEditAndRemoveABehaviour() = StudioHarness(1280, 720).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Select Gem 1"); tap("Add behaviour"); tap("Add Light")
        assertEquals(Sheet.BEHAVIOUR_EDIT, studio.workspace!!.sheet)
        response = "300"; tap("Radius"); tap("Colour"); tap("Apply")
        assertNull(studio.workspace!!.sheet)
        assertEquals(listOf(Light(radius = 300f, color = 0xffffb35c.toInt())), gem().behaviours)
        // Attached kinds are offered for editing, not for adding a second time.
        tap("Add behaviour"); assertFalse("Add Light" in studio.actions.map { it.label })
        tap("Close")
        tap("Edit Light"); response = ".5"; tap("Intensity"); tap("Apply")
        assertEquals(listOf(Light(radius = 300f, color = 0xffffb35c.toInt(), intensity = .5f)), gem().behaviours)
        tap("Remove Light")
        assertTrue(studio.workspace!!.session.selected!!.behaviours.isEmpty())
        tap("Undo")
        assertEquals(1, studio.workspace!!.session.selected!!.behaviours.size)
    } }

    @Test fun backStepsOutOfTheSheetsTheWayTheyWereOpened() = StudioHarness(1280, 720).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Add behaviour"); tap("Add Text")
        val workspace = studio.workspace!!
        assertEquals(Sheet.BEHAVIOUR_EDIT, workspace.sheet)
        assertTrue(studio.back()); assertEquals(Sheet.BEHAVIOUR, workspace.sheet); draw()
        assertTrue(studio.back()); assertNull(workspace.sheet); draw()
        assertTrue(workspace.session.selected!!.behaviours.isEmpty())
        // Opened from an attached behaviour, Back leaves the sheet instead of offering more kinds.
        tap("Add behaviour"); tap("Add Light"); tap("Apply"); tap("Edit Light")
        assertTrue(studio.back()); assertNull(workspace.sheet); draw()
        assertEquals(listOf(Light()), studio.workspace!!.session.selected!!.behaviours)
    } }

    @Test fun invalidValuesAreReportedAndNeverApplied() = StudioHarness(1280, 720).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Add behaviour"); tap("Add Rigid body")
        response = "60"; tap("Density")
        assertEquals("Density must be 0.05–50.", studio.notice)
        tap("Apply")
        assertEquals(listOf(RigidBody()), studio.workspace!!.session.selected!!.behaviours)
        tap("Undo"); tap("Add behaviour"); tap("Add Rigid body")
        tap("Kinematic"); tap("Circle"); response = ".8"; tap("Bounce"); tap("Fixed rotation: off"); tap("Apply")
        assertEquals(listOf(RigidBody(type = BodyType.KINEMATIC, shape = dev.first2d.engine.behaviour.BodyShape.CIRCLE,
            restitution = .8f, fixedRotation = true)), studio.workspace!!.session.selected!!.behaviours)
        // The sheet can also swap the behaviour for its defaults and drop it entirely.
        tap("Edit Rigid body"); tap("Reset rigid body")
        tap("Remove Rigid body")
        assertTrue(studio.workspace!!.session.selected!!.behaviours.isEmpty())
    } }
}
