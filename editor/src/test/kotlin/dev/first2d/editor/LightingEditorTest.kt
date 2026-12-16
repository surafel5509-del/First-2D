package dev.first2d.editor

import dev.first2d.engine.core.Point
import dev.first2d.engine.render.LightStamp
import dev.first2d.projects.Template
import kotlin.math.hypot
import kotlin.test.*

class LightingEditorTest {
    @Test fun hierarchyLightingToolAuthorsSerializedAmbientAndPointLights() = StudioHarness(900, 500).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Scene lighting")
        tap("Add point light")
        assertEquals(1, studio.project!!.scene.lights.size)
        tap("Night")
        assertEquals(.25f, studio.project!!.scene.ambientLight)
        assertEquals(studio.project, store.load().projects.first { it.name == "Forest Quest" })
        tap("Remove point light 1")
        assertTrue(studio.project!!.scene.lights.isEmpty())
    } }

    /** A flat backdrop, as a blank scene draws it; its light is added at the centre of the stage. */
    private val backdrop = 0x242832

    @Test fun theCanvasShowsTheScenesLightingAsPlayWill() = StudioHarness(1120, 630) { it.load(); it.save(Template.BLANK.create("Night")) }.use { rig -> with(rig) {
        studio.prefs.grid = false
        draw(); tap("Open Night"); tap("Scene lighting"); tap("Night"); tap("Add point light"); tap("Close")
        val scene = studio.project!!.scene
        val light = scene.lights.single()
        val camera = studio.workspace!!.viewport.camera
        // A corner the light cannot reach is the backdrop at a quarter brightness.
        assertLit(backdrop, scene.ambientLight, null, 0f, surface.argb(228, 179), "far corner")
        // From the centre of the stage the new light falls off towards its edge, laying its colour over the scene.
        val stamp = LightStamp(Point(light.x, light.y), light.radius, light.color, light.intensity)
        for ((x, y) in listOf(537 to 351, 600 to 351, 537 to 300, 680 to 420)) {
            val at = camera.world(Point(x + .5f, y + .5f))
            val t = hypot(at.x - light.x, at.y - light.y) / light.radius
            assertLit(backdrop, scene.ambientLight, stamp, t, surface.argb(x, y), "pixel ($x, $y), world $at")
        }
    } }
}
