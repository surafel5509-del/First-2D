package dev.first2d.editor

import dev.first2d.engine.effects.Emission
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.*
import kotlin.test.*

class ComponentEditorTest {
    @Test fun configurePatrolParticlesAndCollisionInOneHistoryStep() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Add object"); tap("Add Hazard"); tap("Components")
        assertTrue(studio.running); response = "-220"; tap("Travel X"); response = "70"; tap("Sensor %")
        tap("Sparks"); tap("Apply"); assertFalse(studio.running)
        val hazard = store.load().projects.first().scene.objects.last()
        assertEquals(Role.HAZARD, hazard.role)
        assertEquals(Components(dx = -220, hitbox = 70, emission = Emission.SPARKS), hazard.components)
        tap("Undo"); assertEquals(Components(), studio.workspace!!.session.selected!!.components)
        tap("Role"); tap("Checkpoint"); assertEquals(Role.BEACON, studio.workspace!!.session.selected!!.role)
    } }
    @Test fun authoredContactNodeReplacesBuiltInResponse() = StudioHarness(640, 320).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Logic"); tap("New link"); tap("Sensor events")
        tap("Touch hazard"); tap("Always"); tap("Bounce"); tap("Connect")
        val link = store.load().projects.first().scene.script.last()
        assertEquals(Link(Trigger.HAZARD, Condition.ALWAYS, Effect.BOUNCE), link)
    } }
}
