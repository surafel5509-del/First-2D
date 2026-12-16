package dev.first2d.editor

import kotlin.test.*

class HubTest {
    @Test fun openAllTabsAndCreateAtDifferentSizes() {
        for ((w, h) in listOf(568 to 320, 800 to 360, 960 to 440, 1280 to 720, 1440 to 1000)) {
            StudioHarness(w, h).use { rig -> with(rig) {
                draw(); tap("Help"); tap("Close"); tap("Settings"); tap("16"); tap("Close")
                assertEquals(16, studio.prefs.spacing)
                tap("Open project"); assertEquals(Page.PROJECTS, studio.page)
                tap("Home"); tap("Templates"); tap("Use Forest Quest"); tap("Back")
                tap("Home"); tap("New project"); tap("Choose Neon Dash")
                response = "Test project"
                tap("Project name"); tap("Create project")
                assertEquals("Test project", studio.project!!.name)
                assertEquals(studio.project, store.load().projects.first())
                tap("Back"); tap("Open Test project"); assertEquals(Page.WORKSPACE, studio.page)
            } }
        }
    }

    @Test fun managementActionsPersistWithSearchAndConfirmation() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("View all"); tap("Options for Neon Dash"); tap("Duplicate")
        response = "A game"
        tap("Options for Neon Dash copy"); tap("Rename")
        tap("Sort by name"); tap("Search projects")
        assertNull(studio.actions.find { it.label == "Open Neon Dash" })
        tap("Options for A game"); tap("Delete"); tap("Cancel")
        assertEquals(5, store.load().projects.size)
        tap("Options for A game"); tap("Delete"); tap("Delete")
        assertEquals(4, store.load().projects.size)
        tap("Clear filter"); tap("Open Forest Quest")
        assertEquals("Forest Quest", studio.project!!.name)
    } }

    @Test fun writeFailureAndInvalidNamesDoNotOpenAPhantomProject() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("New project"); response = "   "; tap("Project name"); tap("Create project")
        assertEquals(Page.NEW, studio.page)
        response = "Sky Islands"; tap("Project name"); tap("Create project")
        assertEquals(Page.NEW, studio.page)
        response = "Another"; tap("Project name"); failWrites = true; tap("Create project")
        assertEquals(Page.NEW, studio.page)
        assertEquals(4, store.load().projects.size)
    } }
}
