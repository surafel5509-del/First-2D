package dev.first2d.editor

import kotlin.test.*

class BackupTest {
    @Test fun userCanRestoreSpritesAndLinkedRecipesWithoutOverwritingOriginal() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Neon Dash"); tap("Assets"); tap("Import image"); tap("Add to scene")
        tap("Prefab"); response = "Companion"; tap("Save prefab"); tap("Close")
        val original = studio.project!!
        tap("Back"); tap("Options for Neon Dash"); tap("Back up project"); tap("Projects"); tap("Restore")
        assertEquals("Neon Dash 2", studio.project!!.name)
        assertEquals(original.prefabs, studio.project!!.prefabs)
        assertNotEquals(original.id, studio.projectId)
        val file = store.imageFile(studio.projectId!!, original.images.single().id)
        assertContentEquals(store.imageFile(original.id, original.images.single().id).readBytes(), file.readBytes())
        assertTrue(original in store.load().projects)
    } }
    @Test fun canceledAndFailedRestoreLeaveTheLibraryUsable() = StudioHarness(600, 310).use { rig -> with(rig) {
        draw(); tap("Projects"); val before = studio.projects
        tap("Restore"); assertEquals(before, studio.projects)
        backup = byteArrayOf(42); tap("Restore"); assertEquals(before, studio.projects)
        tap("Open Forest Quest"); assertEquals("Forest Quest", studio.project!!.name)
    } }
}
