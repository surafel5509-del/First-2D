package dev.first2d.editor

import dev.first2d.engine.audio.Cue
import dev.first2d.projects.*
import kotlin.test.*

class LibrarySoundTest {
    @Test fun bundledMusicCanBeAddedAndDuplicatedWithoutCopyingDeviceFiles() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Assets"); tap("Audio"); tap("Sound library"); tap("Add")
        val project = store.load().projects.first()
        val track = project.sounds.single()
        assertEquals(SoundPreset.EVENING, track.preset); assertEquals(Cue.MUSIC, track.cue)
        assertEquals(track, store.duplicate(project, "Copy").sounds.single())
        assertTrue(surface.assets.resolve(track.path(project.id)).isFile)
        tap("Close"); tap("Play"); assertEquals(listOf("voice:true", "volume:0.48"), output.events.takeLast(2))
    } }
}
