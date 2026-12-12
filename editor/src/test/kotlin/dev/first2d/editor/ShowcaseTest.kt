package dev.first2d.editor

import dev.first2d.projects.Starfall
import kotlin.test.*

class ShowcaseTest {
    @Test fun demoNeverChangesTheLibraryAndEditCreatesADistinctDocument() {
        for ((width, height) in listOf(590 to 300, 800 to 360, 1280 to 720)) {
            StudioHarness(width, height).use { rig -> with(rig) {
                draw(); val saved = studio.projects
                tap("Play demo"); assertTrue(studio.running); tap("Pause"); tap("Exit")
                assertEquals(saved, store.load().projects)
                tap("Edit a copy"); assertEquals(Starfall.TITLE, studio.project!!.name)
                assertEquals(2, studio.project!!.scenes.size)
                assertEquals(3, studio.project!!.prefabs.size)
                tap("Play"); assertTrue(studio.running); tap("Editor"); tap("Back")
                tap("Edit a copy"); assertEquals("${Starfall.TITLE} 2", studio.project!!.name)
            } }
        }
    }
}
