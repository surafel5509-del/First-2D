package dev.first2d.platform

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.Toast
import dev.first2d.engine.audio.AudioOutput

/** Main-thread control, asynchronous preparation; one loop and one effect can play simultaneously. */
internal class AndroidAudio(private val context: Context) : AudioOutput {
    private class Channel(val player: MediaPlayer, var prepared: Boolean = false)
    private val channels = mutableMapOf<Boolean, Channel>()
    private var paused = false

    override fun play(path: String, volume: Float, loop: Boolean, onEnd: () -> Unit) {
        channels.remove(loop)?.player?.release()
        val player = MediaPlayer()
        val channel = Channel(player)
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
            player.setVolume(volume, volume)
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

    override fun volume(value: Float) { channels.values.forEach { it.player.setVolume(value, value) } }
    override fun pause() {
        paused = true
        channels.values.forEach { if (it.prepared && it.player.isPlaying) it.player.pause() }
    }
    override fun resume() {
        paused = false
        channels.values.forEach { if (it.prepared) it.player.start() }
    }
    override fun stop() {
        paused = false
        channels.values.forEach { it.player.release() }
        channels.clear()
    }
}
