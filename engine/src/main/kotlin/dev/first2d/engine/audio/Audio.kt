package dev.first2d.engine.audio

enum class Cue(val title: String) { NONE("Unassigned"), MUSIC("Music"), JUMP("Jump"), PICKUP("Collect"), CLEAR("Complete") }

/** Multi-channel audio output with independent mixer buses and optional 2D stereo panning. */
interface AudioOutput {
    fun play(path: String, volume: Float, loop: Boolean, onEnd: () -> Unit = {})
    fun playSfx(path: String, volume: Float = 1f, pan: Float = 0f, rate: Float = 1f) =
        play(path, volume.coerceIn(0f, 1f), loop = false)
    fun setMusicVolume(value: Float) = volume(value)
    fun setSfxVolume(value: Float) = Unit
    fun setMasterVolume(value: Float) = volume(value)
    fun volume(value: Float)
    fun pause()
    fun resume()
    fun stop()
}

interface GameAudio {
    fun trigger(cue: Cue)
    fun pause()
    fun resume()
    fun stop()
}
