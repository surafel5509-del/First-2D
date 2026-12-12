package dev.first2d.editor

import dev.first2d.projects.Orientation
import kotlin.test.*

class ExportFormTest {
    @Test fun noSuccessWhenBuildFailsOrValidationRejectsIt() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Export"); response = "Invalid id"; tap("Package ID"); tap("Build APK")
        val form = studio.workspace!!.build
        assertNull(buildRequest); assertNotNull(form.error)
        response = "com.localtest.forest"; tap("Package ID")
        response = "My game"; tap("App name"); tap("App icon"); tap("Use Player icon"); tap("Orientation"); tap("Portrait")
        tap("Build APK")
        assertEquals("Destination unavailable", form.error)
        assertNull(form.saved)
        val requested = buildRequest!!.config!!
        assertEquals(Orientation.PORTRAIT, requested.orientation)
        assertEquals("pilot", requested.icon)
        assertEquals(requested, store.load().projects.first().config)
    } }
}
