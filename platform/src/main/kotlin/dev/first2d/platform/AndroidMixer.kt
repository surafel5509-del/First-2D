package dev.first2d.platform

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.Toast
import dev.first2d.engine.audio.AudioVoice
import dev.first2d.engine.audio.MixerOutput

/**
 * Main-thread control with asynchronous preparation; one MediaPlayer per voice, so effects overlap
 * and music keeps its own channel. A voice that finishes or fails releases its player at once and
 * reports the end to the mixer, which reuses the slot.
 */
internal class AndroidMixer(private val context: Context) : MixerOutput {

    private inner class Voice(private val player: MediaPlayer, private val onEnd: () -> Unit) : AudioVoice {
        private var prepared = false
        private var finished = false
        /** The mixer wants this voice sounding. Cleared by pause(), also before preparation completes. */
        private var wanted = true
        /** Paused, or still waiting to start for the first time: resume() starts it. */
        private var held = false
        private var level = 1f

        override val playing get() = prepared && !finished && player.isPlaying

        override fun volume(value: Float) {
            level = value
            if (prepared) player.setVolume(value, value)
        }

        override fun pause() {
            if (finished) return
            wanted = false
            // A player that already finished stays finished: start() would replay it from the top.
            if (prepared && player.isPlaying) { player.pause(); held = true }
        }

        override fun resume() {
            if (finished) return
            wanted = true
            if (prepared && held) start()
        }

        /** Releases the player without reporting an end: the mixer has already dropped the slot. */
        override fun stop() { if (!finished) finish(false) }

        fun prepared() {
            if (finished) return
            prepared = true
            player.setVolume(level, level)
            if (wanted) start() else held = true
        }

        /** Natural completion or an unrecoverable error: the slot goes back to the mixer. */
        fun end(failed: Boolean) {
            if (finished) return
            finish(true)
            if (failed) Toast.makeText(context, "Cannot play this audio file.", Toast.LENGTH_SHORT).show()
        }

        private fun start() {
            held = false
            player.start()
        }

        private fun finish(report: Boolean) {
            finished = true
            player.release()
            if (report) onEnd()
        }
    }

    override fun voice(path: String, loop: Boolean, onEnd: () -> Unit): AudioVoice? {
        val player = MediaPlayer()
        val voice = Voice(player, onEnd)
        try {
            player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build())
            val file = context.filesDir.resolve(path)
            if (file.isFile) player.setDataSource(file.path)
            else context.assets.openFd(path).use { player.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            player.isLooping = loop
            player.setOnCompletionListener { voice.end(false) }
            player.setOnErrorListener { _, _, _ -> voice.end(true); true }
            player.setOnPreparedListener { voice.prepared() }
            player.prepareAsync()
            return voice
        } catch (_: Exception) {
            player.release()
            Toast.makeText(context, "Cannot play this audio file.", Toast.LENGTH_SHORT).show()
            return null
        }
    }
}
