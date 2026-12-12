package dev.first2d.editor

import dev.first2d.engine.audio.AudioOutput
import dev.first2d.engine.audio.Cue
import kotlin.test.*

internal class TestAudio : AudioOutput {
    val events = mutableListOf<String>()
    override fun play(path: String, volume: Float, loop: Boolean, onEnd: () -> Unit) { events += "play:$loop:$volume" }
    override fun volume(value: Float) { events += "volume:$value" }
    override fun pause() { events += "pause" }
    override fun resume() { events += "resume" }
    override fun stop() { events += "stop" }
}

class SoundTest {
    @Test fun audioImportAuditionAndMusicControl() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Assets"); tap("Audio"); tap("Import audio")
        audio.events.clear(); tap("Play audio"); response = "40"; tap("75%"); tap("Pause audio"); tap("Play audio"); tap("Stop audio")
        assertEquals(listOf("stop", "play:false:0.75", "volume:0.4", "pause", "resume", "stop"), audio.events)
        tap("Unassigned"); tap("Music"); tap("Close")
        val project = store.load().projects.first()
        assertEquals(Cue.MUSIC, project.sounds.single().cue)
        val copy = store.duplicate(project, "Second")
        assertTrue(store.soundFile(copy.id, copy.sounds.single()).exists())
        audio.events.clear(); tap("Play"); tap("Pause"); tap("Resume"); tap("Editor")
        assertEquals(listOf("stop", "play:true:0.4", "pause", "resume", "stop"), audio.events)
    } }

    @Test fun jumpCueOnlyOnSuccessfulJump() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Sky Islands"); tap("Assets"); tap("Audio"); tap("Import audio"); tap("Unassigned"); tap("Jump")
        tap("Close"); tap("Play"); audio.events.clear()
        studio.frame(0); studio.frame(20_000_000); tap("Jump"); studio.frame(60_000_000); tap("Jump"); studio.frame(90_000_000)
        assertEquals(listOf("play:false:0.75"), audio.events)
    } }
}
