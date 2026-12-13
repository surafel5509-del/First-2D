package dev.first2d.editor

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
}
