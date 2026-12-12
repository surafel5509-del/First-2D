package dev.first2d.editor

import kotlin.test.*

class AssetsTest {
    @Test fun importsNameAndCopyAreIndependentAndDeleteIsUndoable() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Assets"); tap("Import image")
        response = "Art"; tap("Rename Local image"); tap("Add to scene")
        val saved = store.load().projects.first()
        val image = saved.images.single()
        assertEquals("Art", image.name)
        assertEquals(image.id, saved.scene.objects.last().sprite.key)
        val file = store.imageFile(saved.id, image.id)
        assertTrue(file.isFile)
        tap("Assets"); tap("Remove Art")
        assertEquals(Sheet.ASSETS, studio.workspace!!.sheet)
        tap("Close"); tap("Delete object"); tap("Assets"); tap("Remove Art"); tap("Remove"); tap("Close")
        assertTrue(file.isFile)
        assertTrue(store.load().projects.first().images.isEmpty())
        tap("Undo"); assertEquals(image, studio.project!!.images.single())
        tap("Redo"); tap("Back"); assertFalse(file.exists())
    } }
    @Test fun failedAssetCopyDoesNotRegisterAnImage() = StudioHarness(640, 320).use { rig -> with(rig) {
        draw(); tap("Open Sky Islands"); tap("Add object"); tap("My images"); failWrites = true; tap("Import image")
        assertTrue(studio.project!!.images.isEmpty())
        assertTrue(store.load().projects.last().images.isEmpty())
    } }
}
