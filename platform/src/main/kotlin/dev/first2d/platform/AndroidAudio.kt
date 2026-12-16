package dev.first2d.platform

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.widget.Toast
import dev.first2d.engine.audio.AudioOutput

/**
 * Dual-engine Android audio mixer: MediaPlayer for streaming/looping music plus SoundPool
 * with 8 concurrent overlapping stereo-panned SFX streams and independent Master/Music/SFX buses.
 */
internal class AndroidAudio(private val context: Context) : AudioOutput {
    private class Channel(val player: MediaPlayer, var prepared: Boolean = false, var baseVolume: Float = 1f)
    private val channels = mutableMapOf<Boolean, Channel>()
    private var paused = false
    private var masterVol = 1f
    private var musicVol = 1f
    private var sfxVol = 1f

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val pool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(attrs).build()
    private val sampleIds = mutableMapOf<String, Int>()

    private fun musicEffective(base: Float) = (base * musicVol * masterVol).coerceIn(0f, 1f)
    private fun sfxEffective(base: Float) = (base * sfxVol * masterVol).coerceIn(0f, 1f)

    override fun play(path: String, volume: Float, loop: Boolean, onEnd: () -> Unit) {
        channels.remove(loop)?.player?.release()
        val player = MediaPlayer()
        val channel = Channel(player, baseVolume = volume.coerceIn(0f, 1f))
        channels[loop] = channel
        fun finish(failed: Boolean) {
            if (channels[loop] != channel) return
            channels.remove(loop)
            player.release()
            if (failed) Toast.makeText(context, "Cannot play this audio file.", Toast.LENGTH_SHORT).show()
            onEnd()
        }
        try {
            player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build())
            val file = context.filesDir.resolve(path)
            if (file.isFile) player.setDataSource(file.path)
            else context.assets.openFd(path).use { player.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val eff = if (loop) musicEffective(channel.baseVolume) else sfxEffective(channel.baseVolume)
            player.setVolume(eff, eff)
            player.isLooping = loop
            player.setOnCompletionListener { finish(false) }
            player.setOnErrorListener { _, _, _ -> finish(true); true }
            player.setOnPreparedListener {
                if (channels[loop] == channel) {
                    channel.prepared = true
                    if (!paused) player.start()
                }
            }
            player.prepareAsync()
        } catch (_: Exception) { finish(true) }
    }

    override fun playSfx(path: String, volume: Float, pan: Float, rate: Float) {
        val eff = sfxEffective(volume)
        if (eff <= 0.005f) return
        val clampedPan = pan.coerceIn(-1f, 1f)
        val left = (eff * (1f - clampedPan.coerceAtLeast(0f))).coerceIn(0f, 1f)
        val right = (eff * (1f + clampedPan.coerceAtMost(0f))).coerceIn(0f, 1f)
        val existing = sampleIds[path]
        if (existing != null) {
            pool.play(existing, left, right, 1, 0, rate.coerceIn(0.5f, 2f))
            return
        }
        runCatching {
            val file = context.filesDir.resolve(path)
            val id = if (file.isFile) pool.load(file.path, 1)
            else context.assets.openFd(path).use { pool.load(it, 1) }
            sampleIds[path] = id
            pool.setOnLoadCompleteListener { sp, loadedId, status ->
                if (status == 0 && loadedId == id) {
                    sp.play(loadedId, left, right, 1, 0, rate.coerceIn(0.5f, 2f))
                }
            }
        }
    }

    override fun setMusicVolume(value: Float) {
        musicVol = value.coerceIn(0f, 1f)
        channels[true]?.let { ch -> val eff = musicEffective(ch.baseVolume); ch.player.setVolume(eff, eff) }
    }

    override fun setSfxVolume(value: Float) {
        sfxVol = value.coerceIn(0f, 1f)
        channels[false]?.let { ch -> val eff = sfxEffective(ch.baseVolume); ch.player.setVolume(eff, eff) }
    }

    override fun setMasterVolume(value: Float) {
        masterVol = value.coerceIn(0f, 1f)
        channels[true]?.let { ch -> val eff = musicEffective(ch.baseVolume); ch.player.setVolume(eff, eff) }
        channels[false]?.let { ch -> val eff = sfxEffective(ch.baseVolume); ch.player.setVolume(eff, eff) }
    }

    override fun volume(value: Float) = setMasterVolume(value)

    override fun pause() {
        paused = true
        channels.values.forEach { if (it.prepared && it.player.isPlaying) it.player.pause() }
        pool.autoPause()
    }

    override fun resume() {
        paused = false
        channels.values.forEach { if (it.prepared) it.player.start() }
        pool.autoResume()
    }

    override fun stop() {
        paused = false
        channels.values.forEach { it.player.release() }
        channels.clear()
        pool.autoPause()
    }
}
