package dev.first2d.engine.audio

enum class Cue(val title: String) { NONE("Unassigned"), MUSIC("Music"), JUMP("Jump"), PICKUP("Collect"), CLEAR("Complete") }

/** One looping music channel and one replaceable effects channel. Paths are internal asset keys. */
interface AudioOutput {
    fun play(path: String, volume: Float, loop: Boolean, onEnd: () -> Unit = {})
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
