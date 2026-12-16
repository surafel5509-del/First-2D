package dev.first2d.engine

import dev.first2d.engine.audio.*
import kotlin.test.*

class AudioMixerTest {
    private class FakeVoice(val path: String, val loop: Boolean, val onEnd: () -> Unit) : AudioVoice {
        var level = -1f
        var pauses = 0
        var resumes = 0
        var stops = 0
        var ends = 0
        override var playing = true
            private set
        override fun volume(value: Float) { level = value }
        override fun pause() { pauses++; playing = false }
        override fun resume() { resumes++; playing = true }
        override fun stop() { stops++; playing = false }
        /** The asset finishes on the platform. */
        fun end() { ends++; playing = false; onEnd() }
    }

    private class FakeOutput : MixerOutput {
        val voices = ArrayList<FakeVoice>()
        var missing: String? = null
        override fun voice(path: String, loop: Boolean, onEnd: () -> Unit): AudioVoice? {
            if (path == missing) return null
            val voice = FakeVoice(path, loop, onEnd)
            voices += voice
            return voice
        }
    }

    private class Rig {
        val output = FakeOutput()
        val mixer = AudioMixer(output)
        fun play(path: String, volume: Float = 1f, bus: Bus = Bus.SFX, loop: Boolean = false) = mixer.start(path, volume, bus, loop) as FakeVoice?
    }

    @Test fun gainsMultiplyBusByMasterAndPushDownWithoutRestarting() {
        val rig = Rig(); val mixer = rig.mixer
        val sfx = rig.play("hit.wav")!!
        assertEquals(1f, sfx.level, .0001f, "full volume by default")
        mixer.setBus(Bus.SFX, .5f)
        assertEquals(.5f, sfx.level, .0001f, "a live gain change never restarts the voice")
        mixer.master = .5f
        assertEquals(.25f, sfx.level, .0001f)
        mixer.setBus(Bus.SFX, 7f)
        assertEquals(1f, mixer.bus(Bus.SFX), .0001f, "bus gains clamp to silence..full")
        assertEquals(.5f, sfx.level, .0001f)
        mixer.master = Float.NaN
        assertEquals(1f, mixer.master, .0001f, "a nonsense master falls back to unity"); assertEquals(1f, sfx.level, .0001f)
        mixer.master = -3f
        assertEquals(0f, mixer.master, .0001f); assertEquals(0f, sfx.level, .0001f)
        mixer.setBus(Bus.SFX, Float.NEGATIVE_INFINITY)
        assertEquals(1f, mixer.bus(Bus.SFX), .0001f, "non-finite gains are ignored")
        mixer.master = 1f
        assertEquals(1f, mixer.bus(Bus.UI), .0001f); assertEquals(1f, mixer.bus(Bus.AMBIENCE), .0001f)
        assertEquals(0, sfx.stops + sfx.pauses)
    }

    @Test fun polyphonyStealsTheOldestEffectWhenTheSlotsAreFull() {
        val rig = Rig(); val mixer = rig.mixer
        mixer.polyphony = 0
        assertEquals(1, mixer.polyphony, "at least one voice")
        mixer.polyphony = 2
        val first = rig.play("a.wav")!!
        val second = rig.play("b.wav")!!
        assertEquals(2, mixer.voices)
        val third = rig.play("c.wav")!!
        assertEquals(1, first.stops, "the oldest voice makes room"); assertEquals(0, second.stops)
        assertEquals(2, mixer.voices); assertEquals(3, rig.output.voices.size)
        mixer.polyphony = 100
        assertEquals(32, mixer.polyphony)
        val quiet = rig.play("d.wav", volume = .5f)!!
        assertEquals(.5f, quiet.level, .0001f)
        val loud = rig.play("e.wav", volume = 4f)!!
        assertEquals(1f, loud.level, .0001f, "volume clamps to full")
        assertEquals(4, mixer.voices)
        mixer.release(quiet)
        assertEquals(3, mixer.voices, "a finished voice frees its slot")
        mixer.release(quiet)
        assertEquals(3, mixer.voices, "releasing twice is harmless")
    }

    @Test fun musicIsOneReplaceableChannelThatSurvivesEffectStops() {
        val rig = Rig(); val mixer = rig.mixer
        val theme = rig.play("theme.ogg", bus = Bus.MUSIC, loop = true)!!
        assertTrue(theme.loop); assertEquals(1f, theme.level, .0001f)
        mixer.setBus(Bus.MUSIC, .25f)
        assertEquals(.25f, theme.level, .0001f)
        rig.play("boom.wav")
        mixer.stopEffects()
        assertEquals(1, mixer.voices); assertEquals(0, theme.stops, "music is not an effect")
        rig.output.missing = "missing.ogg"
        assertNull(rig.play("missing.ogg", bus = Bus.MUSIC))
        assertEquals(0, theme.stops, "a missing track never silences the current one"); assertEquals(1, mixer.voices)
        rig.output.missing = null
        val next = rig.play("next.ogg", bus = Bus.MUSIC, loop = true)!!
        assertEquals(1, theme.stops, "replaced"); assertEquals(1, mixer.voices); assertEquals(.25f, next.level, .0001f)
        mixer.release(theme)
        assertEquals(1, mixer.voices, "an already released voice is not tracked twice")
        mixer.release(next)
        assertEquals(0, mixer.voices)
        val again = rig.play("theme.ogg", bus = Bus.MUSIC, loop = true)!!
        assertEquals(1, mixer.voices, "music can restart after the slot was released"); assertTrue(again.playing)
    }

    @Test fun voicesThatEndOnTheirOwnHandBackTheirSlots() {
        val rig = Rig(); val mixer = rig.mixer
        val theme = rig.play("theme.ogg", bus = Bus.MUSIC)!!
        val effect = rig.play("hit.wav")!!
        theme.end()
        assertEquals(1, mixer.voices, "a finished track frees the music slot"); assertEquals(1, theme.ends)
        effect.end()
        assertEquals(0, mixer.voices)
        mixer.release(effect)
        assertEquals(0, mixer.voices, "the mixer may still be told about a voice it already released")
        theme.end()
        assertEquals(0, mixer.voices, "a platform that reports the same end twice changes nothing")
        val next = rig.play("next.ogg", bus = Bus.MUSIC, loop = true)!!
        assertEquals(1, mixer.voices)
        next.stop()
        assertEquals(1, next.stops, "stopping is not an end: the mixer dropped the slot itself"); assertEquals(0, next.ends)
        assertEquals(1, mixer.voices, "a voice stopped behind the mixer's back still holds its slot")
        mixer.stop(next)
        assertEquals(0, mixer.voices)
        assertEquals(2, next.stops, "the mixer cannot know, so a platform voice must tolerate a repeated stop")
        mixer.stop(next)
        assertEquals(2, next.stops, "a voice the mixer no longer tracks is left alone")
        val solo = mixer.start("solo.wav") as FakeVoice
        mixer.stop(solo)
        assertEquals(1, solo.stops, "stopping through the mixer frees the slot"); assertEquals(0, mixer.voices); assertEquals(0, solo.ends)
        var ended = 0
        val chime = mixer.start("chime.wav", onEnd = { ended++ }) as FakeVoice
        val quit = mixer.start("quit.wav", onEnd = { ended++ }) as FakeVoice
        quit.stop()
        assertEquals(0, ended, "stopping a voice is not hearing it finish")
        mixer.polyphony = 1
        mixer.start("stolen.wav", onEnd = { ended++ })!!
        assertEquals(1, chime.stops, "the chime makes room for the new effect"); assertEquals(0, ended, "nor is being stolen")
        chime.end()
        assertEquals(0, ended, "a voice the mixer no longer tracks reports nothing to its caller")
        mixer.polyphony = 8
        val last = mixer.start("last.wav", onEnd = { ended++ }) as FakeVoice
        last.end()
        assertEquals(1, ended, "a voice that finishes on its own tells whoever started it")
    }

    @Test fun pauseResumeAndStopReachEveryVoice() {
        val rig = Rig(); val mixer = rig.mixer
        val music = rig.play("theme.ogg", bus = Bus.MUSIC, loop = true)!!
        val effect = rig.play("hit.wav", bus = Bus.UI)!!
        mixer.pause()
        assertEquals(1, music.pauses); assertEquals(1, effect.pauses)
        val late = rig.play("late.wav")!!
        assertEquals(1, late.pauses, "a voice started while paused begins paused"); assertFalse(late.playing)
        assertEquals(3, mixer.voices)
        mixer.resume()
        assertEquals(1, late.resumes); assertTrue(late.playing); assertTrue(music.playing)
        mixer.stop()
        assertEquals(1, music.stops); assertEquals(1, effect.stops); assertEquals(1, late.stops)
        assertEquals(0, mixer.voices)
        assertEquals(3, rig.output.voices.size, "no new voices are created by stop")
        mixer.release(late)
        assertEquals(0, mixer.voices)
    }

    @Test fun cuesAreLookedUpAndUnassignedOnesStaySilent() {
        val rig = Rig(); val mixer = rig.mixer
        mixer.trigger(Cue.JUMP); mixer.trigger(Cue.MUSIC)
        assertEquals(0, rig.output.voices.size, "no assets, no sound")
        mixer.cues = mapOf(Cue.JUMP to "jump.wav", Cue.PICKUP to "gem.wav", Cue.MUSIC to "theme.ogg")
        mixer.trigger(Cue.JUMP)
        val jump = rig.output.voices.single()
        assertEquals("jump.wav", jump.path); assertEquals(.8f, jump.level, .0001f, "cue volume")
        assertFalse(jump.loop)
        mixer.trigger(Cue.MUSIC)
        val music = rig.output.voices.last()
        assertTrue(music.loop); assertEquals(.8f, music.level, .0001f)
        mixer.setBus(Bus.SFX, .5f)
        assertEquals(.4f, jump.level, .0001f); assertEquals(.8f, music.level, .0001f, "music rides its own bus")
        assertEquals(2, mixer.voices)
        mixer.trigger(Cue.NONE); mixer.trigger(Cue.CLEAR)
        assertEquals(2, mixer.voices)
    }

    @Test fun silenceAndBadArgumentsNeverCreateVoices() {
        val rig = Rig()
        assertNull(rig.play("")); assertNull(rig.play("   ")); assertNull(rig.play("x", volume = 0f))
        assertNull(rig.play("x", volume = -1f)); assertNull(rig.play("x", volume = Float.NaN))
        assertNull(rig.play("x", volume = Float.NEGATIVE_INFINITY))
        assertNull(rig.mixer.start("x", 0f, Bus.SFX), "a zero volume is silence on any bus")
        assertNull(rig.mixer.start("x", 0f, Bus.MUSIC, loop = true), "even for music")
        assertEquals(0, rig.output.voices.size)
        assertEquals(1f, attenuation(0f), .0001f); assertEquals(1f, attenuation(240f), .0001f)
        assertEquals(.5f, attenuation(600f), .0001f); assertEquals(.25f, attenuation(780f), .0001f)
        assertEquals(0f, attenuation(960f), .0001f); assertEquals(0f, attenuation(5000f), .0001f)
        assertEquals(1f, attenuation(50f, fullReach = 100f, maxReach = 200f), .0001f)
        assertEquals(.75f, attenuation(125f, fullReach = 100f, maxReach = 200f), .0001f)
        assertEquals(.5f, attenuation(150f, fullReach = 100f, maxReach = 200f), .0001f, "half-way through the fade")
        assertEquals(0f, attenuation(200f, fullReach = 100f, maxReach = 200f), .0001f)
    }
}
