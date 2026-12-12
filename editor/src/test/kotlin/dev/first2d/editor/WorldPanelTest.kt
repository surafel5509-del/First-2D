package dev.first2d.editor

import dev.first2d.engine.scene.*
import dev.first2d.projects.ProjectJson
import org.json.JSONObject
import kotlin.test.*

class WorldPanelTest {
    @Test fun resizeIsOneEditAndNeverCutsObjectsOff() = StudioHarness(600, 314).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("World"); tap("Wide"); response = "612"; tap("Move speed"); tap("Apply")
        val world = store.load().projects.first().scene.world
        assertEquals(2880, world.width); assertEquals(612, world.speed)
        tap("Undo"); assertEquals(World(), studio.project!!.scene.world)
        tap("Redo"); tap("Toggle inspector"); response = "1800"; tap("Position X")
        tap("World"); tap("Standard"); tap("Apply")
        assertEquals(Sheet.WORLD, studio.workspace!!.sheet)
        tap("Close"); tap("Back"); tap("Open Forest Quest")
        assertEquals(world, studio.project!!.scene.world)
        assertEquals(1800f, studio.workspace!!.session.selected!!.transform.x)
    } }

    @Test fun originalFormatLoadsWithItsOriginalScaleAndControls() = StudioHarness().use { rig ->
        val project = rig.store.load().projects.first()
        val old = JSONObject(ProjectJson.encode(project)).put("format", 1)
        old.getJSONArray("scenes").getJSONObject(0).remove("world")
        assertEquals(project, ProjectJson.decode(old.toString()))
    }
}
