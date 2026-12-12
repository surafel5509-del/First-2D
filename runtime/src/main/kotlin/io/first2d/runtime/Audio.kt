package io.first2d.runtime

import com.badlogic.gdx.audio.Music
import com.badlogic.gdx.audio.Sound
import com.badlogic.gdx.files.FileHandle
import io.first2d.engine.Bus
import io.first2d.engine.Mix
import io.first2d.project.Validation

/**
 * Two buses with independent gains, fades and music streaming. Sound instances are cached and
 * released with the session; the mix object comes from the project document.
 */
class Audio(private val assets: FileHandle, mix: Mix) {
    var mix: Mix = mix
    private class Channel(val sound: Sound?, val music: Music?) {
        var target = 1f
        var gain = 1f
        var fade = 0f
        var loop = false
        var stopped = false
    }

    private val sounds = HashMap<String, Sound>()
    private val playing = ArrayList<Channel>()
    private val music = HashMap<String, Music>()
    private var musicChannel: Channel? = null
    var soundsPlaying: Int = 0
        private set

    fun busGain(bus: Bus) = when (bus) {
        Bus.SFX -> mix.sfx * mix.master
        Bus.MUSIC -> mix.music * mix.master
    }

    private fun file(path: String) = assets.child(Validation.asset(path))

    fun play(path: String, bus: Bus, volume: Float, loop: Boolean, fadeIn: Float = 0f): Boolean {
        val gain = (volume * busGain(bus)).coerceIn(0f, 1f)
        if (bus == Bus.MUSIC) {
            val stream = try {
                music.getOrPut(path) { com.badlogic.gdx.Gdx.audio.newMusic(file(path)) }
            } catch (ex: Exception) { return false }
            musicChannel?.let { it.music?.stop(); it.stopped = true }
            stream.volume = if (fadeIn > 0f) 0f else gain
            stream.isLooping = loop
            stream.play()
            musicChannel = Channel(null, stream).apply {
                target = gain; this.gain = stream.volume; this.loop = loop; this.fade = fadeIn
            }
            return true
        }
        val sound = try { sounds.getOrPut(path) { com.badlogic.gdx.Gdx.audio.newSound(file(path)) } }
        catch (ex: Exception) { return false }
        sound.play(gain, 1f, 0f)
        playing.add(Channel(sound, null).apply {
            target = gain
            this.gain = gain
            this.loop = loop
            fade = 0f
        })
        soundsPlaying = playing.size
        return true
    }

    /** Music is exclusive; the previous track stops with a short fade when [fadeOut] is given. */
    fun stopMusic(fadeOut: Float = 0f) {
        val channel = musicChannel ?: return
        if (fadeOut <= 0f) { channel.music?.stop(); channel.stopped = true; musicChannel = null }
        else channel.fade = -fadeOut / channel.gain.coerceAtLeast(.0001f)
    }

    fun setVolume(bus: Bus, value: Float) {
        when (bus) {
            Bus.SFX -> mix.sfx = value.coerceIn(0f, 1f)
            Bus.MUSIC -> mix.music = value.coerceIn(0f, 1f)
        }
        musicChannel?.let { it.target = busGain(Bus.MUSIC).coerceIn(0f, 1f) }
    }

    /** Called once per frame; applies fades without touching the audio thread. */
    fun update(dt: Float) {
        musicChannel?.let { channel ->
            val stream = channel.music ?: return@let
            if (channel.fade > 0f) {
                channel.gain = minOf(channel.target, channel.gain + dt / channel.fade * channel.target)
            } else if (channel.fade < 0f) {
                channel.gain = maxOf(0f, channel.gain + dt * channel.fade)
            } else {
                channel.gain = channel.target
            }
            stream.volume = channel.gain.coerceIn(0f, 1f)
            if (channel.gain <= 0f && channel.fade < 0f) { stream.stop(); channel.stopped = true; musicChannel = null }
        }
        if (playing.isEmpty()) return
        playing.removeAll { it.gain <= 0f || it.stopped }
        soundsPlaying = playing.size
    }

    fun dispose() {
        playing.clear(); musicChannel = null; soundsPlaying = 0
        sounds.values.forEach { it.dispose() }; sounds.clear()
        music.values.forEach { it.dispose() }; music.clear()
    }
}
