package dev.first2d.engine.audio

enum class Cue(val title: String) { NONE("Unassigned"), MUSIC("Music"), JUMP("Jump"), PICKUP("Collect"), CLEAR("Complete") }

/** What a running game needs from sound. Paths are internal asset keys. */
interface GameAudio {
    fun trigger(cue: Cue)
    fun pause()
    fun resume()
    fun stop()
    /** Play a project sound by asset key with distance attenuation already folded into [volume]. */
    fun play(path: String, volume: Float = 1f) = Unit
}

/** Independent mix groups. Music survives scene loads; effects are short and overlap freely. */
enum class Bus(val title: String) { MUSIC("Music"), SFX("Effects"), AMBIENCE("Ambience"), UI("Interface") }

/** One sounding asset on the platform. Volume changes are applied without restarting playback. */
interface AudioVoice {
    val playing: Boolean
    fun volume(value: Float)
    fun pause()
    fun resume()
    fun stop()
}

/** Platform mixer: creates independent voices so several effects can sound at once. */
interface MixerOutput {
    /**
     * A new voice for [path], silent until its volume is set, or null when the asset cannot play.
     * A voice that finishes or fails on its own reports it through [onEnd], exactly once; [AudioVoice.stop] never does.
     */
    fun voice(path: String, loop: Boolean, onEnd: () -> Unit): AudioVoice?
}

/**
 * Engine-side mixing: buses, polyphony, voice stealing and a master gain. The platform only has to
 * produce voices; every gain change is pushed down so the mixer stays the single source of truth.
 */
class AudioMixer(private val output: MixerOutput) : GameAudio {
    private class Slot(val voice: AudioVoice, val bus: Bus, val base: Float, val onEnd: () -> Unit)

    private val slots = ArrayList<Slot>(8)
    private val gains = FloatArray(Bus.entries.size) { 1f }
    private var music: Slot? = null
    private var paused = false

    var master = 1f
        set(value) { field = if (value.isFinite()) value.coerceIn(0f, 1f) else 1f; applyGains() }
    /** Simultaneous non-music voices. The oldest is stolen when a new sound needs a slot. */
    var polyphony = 8
        set(value) { field = value.coerceIn(1, 32) }
    /** Asset keys for the built-in cues. Unassigned cues are silent. */
    var cues: Map<Cue, String> = emptyMap()
    var cueVolume = .8f
    val voices get() = slots.size

    fun bus(bus: Bus): Float = gains[bus.ordinal]
    fun setBus(bus: Bus, gain: Float) {
        if (!gain.isFinite()) return
        gains[bus.ordinal] = gain.coerceIn(0f, 1f)
        applyGains()
    }

    /**
     * Starts [path] on [bus] and returns its voice, or null when nothing can play. [onEnd] runs once
     * if the asset finishes or fails on its own, never when the voice is stopped or stolen.
     * ([play] stays the plain [GameAudio] call and returns nothing.)
     */
    fun start(path: String, volume: Float = 1f, bus: Bus = Bus.SFX, loop: Boolean = false, onEnd: () -> Unit = {}): AudioVoice? {
        if (path.isBlank() || !volume.isFinite() || volume <= 0f) return null
        val base = volume.coerceIn(0f, 1f)
        if (bus == Bus.MUSIC) {
            // Load the replacement first: a missing track must not silence the current one.
            val voice = spawn(path, loop, onEnd) ?: return null
            music?.let { it.voice.stop(); slots.remove(it) }
            val slot = Slot(voice, bus, base, onEnd)
            music = slot; slots += slot
            slot.voice.volume(base * gains[bus.ordinal] * master)
            if (paused) slot.voice.pause()
            return voice
        }
        while (slots.count { it.bus != Bus.MUSIC } >= polyphony) {
            val oldest = slots.first { it.bus != Bus.MUSIC }
            oldest.voice.stop(); slots.remove(oldest)
        }
        val voice = spawn(path, loop, onEnd) ?: return null
        val slot = Slot(voice, bus, base, onEnd)
        slots += slot
        slot.voice.volume(base * gains[bus.ordinal] * master)
        if (paused) slot.voice.pause()
        return voice
    }

    /** Voices hand their slot back as soon as they end on their own. */
    private fun spawn(path: String, loop: Boolean, onEnd: () -> Unit): AudioVoice? {
        var voice: AudioVoice? = null
        return output.voice(path, loop) { if (voice?.let { release(it) } == true) onEnd() }?.also { voice = it }
    }

    /** Frees the slot of a voice that has finished. False when the mixer no longer tracks it; releasing twice is harmless. */
    fun release(voice: AudioVoice): Boolean {
        val slot = slots.firstOrNull { it.voice === voice } ?: return false
        slots.remove(slot)
        if (music === slot) music = null
        return true
    }

    /** Stops one voice before it would end by itself and frees its slot. Its end is never reported. */
    fun stop(voice: AudioVoice) { if (release(voice)) voice.stop() }

    private fun applyGains() { for (slot in slots) slot.voice.volume(slot.base * gains[slot.bus.ordinal] * master) }

    override fun trigger(cue: Cue) {
        val path = cues[cue] ?: return
        if (cue == Cue.MUSIC) start(path, cueVolume, Bus.MUSIC, loop = true) else start(path, cueVolume, Bus.SFX)
    }

    override fun play(path: String, volume: Float) { start(path, volume, Bus.SFX) }

    override fun pause() { paused = true; slots.forEach { it.voice.pause() } }
    override fun resume() { paused = false; slots.forEach { it.voice.resume() } }
    override fun stop() {
        slots.forEach { it.voice.stop() }
        slots.clear(); music = null
    }

    /** Stops every non-music voice, for scene changes. */
    fun stopEffects() {
        slots.removeAll { if (it.bus == Bus.MUSIC) false else { it.voice.stop(); true } }
    }
}

/** Volume for a sound [distance] units from the listener: full inside [fullReach], fading to silence at [maxReach]. */
fun attenuation(distance: Float, fullReach: Float = 240f, maxReach: Float = 960f): Float =
    if (distance <= fullReach) 1f else if (distance >= maxReach) 0f else 1f - (distance - fullReach) / (maxReach - fullReach)
