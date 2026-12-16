package dev.first2d.editor

import dev.first2d.engine.audio.AudioVoice
import dev.first2d.engine.audio.Cue
import dev.first2d.engine.audio.MixerOutput
import dev.first2d.engine.core.Game
import kotlin.test.*

/** Records what the platform is asked to sound, i.e. everything the mixer decided. */
internal class TestAudio : MixerOutput {
    val events = mutableListOf<String>()
    /** Asset key asked for, once per voice, in order. */
    val paths = mutableListOf<String>()
    var missing: String? = null
    override fun voice(path: String, loop: Boolean, onEnd: () -> Unit): AudioVoice? {
        if (path == missing) return null
        paths += path
        events += "voice:$loop"
        return object : AudioVoice {
            override var playing = true
                private set
            override fun volume(value: Float) { events += "volume:$value" }
            override fun pause() { events += "pause"; playing = false }
            override fun resume() { events += "resume"; playing = true }
            override fun stop() { events += "stop"; playing = false }
        }
    }
}

class SoundTest {
    @Test fun audioImportAuditionAndMusicControl() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Assets"); tap("Audio"); tap("Import audio")
        output.events.clear(); tap("Play audio"); response = "40"; tap("75%"); tap("Pause audio"); tap("Play audio"); tap("Stop audio")
        assertEquals(listOf("voice:false", "volume:0.75", "volume:0.4", "pause", "resume", "stop"), output.events)
        tap("Unassigned"); tap("Music"); tap("Close")
        val project = store.load().projects.first()
        assertEquals(Cue.MUSIC, project.sounds.single().cue)
        val copy = store.duplicate(project, "Second")
        assertTrue(store.soundFile(copy.id, copy.sounds.single()).exists())
        output.events.clear(); tap("Play"); tap("Pause"); tap("Resume"); tap("Editor")
        assertEquals(listOf("voice:true", "volume:0.4", "pause", "resume", "stop"), output.events)
    } }

    @Test fun jumpCueOnlyOnSuccessfulJump() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Sky Islands"); tap("Assets"); tap("Audio"); tap("Import audio"); tap("Unassigned"); tap("Jump")
        tap("Close"); tap("Play"); output.events.clear()
        studio.frame(0); studio.frame(20_000_000); tap("Jump"); studio.frame(60_000_000); tap("Jump"); studio.frame(90_000_000)
        assertEquals(listOf("voice:false", "volume:0.75"), output.events)
    } }

    @Test fun leavingTheAudioSheetStopsOnlyTheAudition() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Assets"); tap("Audio"); tap("Import audio")
        output.events.clear(); tap("Play audio"); tap("Pause audio")
        assertEquals(listOf("voice:false", "volume:0.75", "pause"), output.events)
        val sheet = requireNotNull(studio.workspace)
        assertEquals(1, audio.voices, "the audition holds one mixer slot")
        tap("Close")
        assertEquals(listOf("voice:false", "volume:0.75", "pause", "stop"), output.events, "closing only stops the audition")
        assertEquals(0, audio.voices)
        assertNull(sheet.audition); assertNull(sheet.auditionVoice)
    } }

    @Test fun scriptsPlayAnImportedSoundByItsLibraryName() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Assets"); tap("Audio"); tap("Import audio"); tap("Close")
        val sound = studio.project!!.sounds.single { it.name == "Track" }
        response = "function on_start() game.sound('Track', 0.5) game.sound('audio/gleam.wav', 1) end"
        tap("Lua script")
        output.events.clear(); output.paths.clear()
        tap("Play")
        assertEquals(Game.Status.RUNNING, studio.game!!.status)
        assertEquals(listOf(sound.path(studio.project!!.id), "audio/gleam.wav"), output.paths)
        assertEquals(listOf("voice:false", "volume:0.5", "voice:false", "volume:1.0"), output.events)
        tap("Editor"); tap("Back")
    } }

    @Test fun aLibraryNameSharedByTwoImportsPlaysTheFirst() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest"); tap("Assets"); tap("Audio"); tap("Import audio"); tap("Import audio"); tap("Close")
        val imports = studio.project!!.sounds.filter { it.name == "Track" }
        assertEquals(2, imports.size); assertNotEquals(imports[0].id, imports[1].id)
        response = "function on_start() game.sound('Track', 1) end"
        tap("Lua script")
        output.paths.clear(); tap("Play")
        assertEquals(listOf(imports[0].path(studio.project!!.id)), output.paths)
        tap("Editor"); tap("Back")
    } }
}
