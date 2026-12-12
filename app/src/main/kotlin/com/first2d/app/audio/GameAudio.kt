package com.first2d.app.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.SoundPool
import com.first2d.core.audio.AudioBackend
import com.first2d.core.audio.SoundBank
import com.first2d.core.audio.SoundCue
import com.first2d.core.audio.SoundRequest
import com.first2d.core.audio.SoundSpec
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.concurrent.thread

/**
 * The app's audio engine.
 *
 * Effects are synthesised on first use from [SoundBank] recipes and played
 * through [SoundPool] (low latency, many overlapping one-shots). Music is a
 * generated loop rendered once into a PCM buffer and streamed with
 * [AudioTrack], which avoids shipping binary audio and avoids MediaPlayer's
 * startup lag.
 *
 * Everything here is best-effort: if audio focus, SoundPool creation or a
 * device codec fails, the game keeps running silently rather than crashing.
 * That mirrors how commercial engines degrade, and it keeps the core testable
 * because this class is only ever reached through the [AudioBackend] interface.
 */
class GameAudio(private val context: Context) : AudioBackend {

    private val soundPool: SoundPool? = runCatching {
        SoundPool.Builder()
            .setMaxStreams(12)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
    }.getOrNull()

    /** cue -> soundId, filled lazily on the main thread. */
    private val soundIds = HashMap<SoundCue, Int>()
    private val loadedIds = HashSet<Int>()

    /** Rendered samples kept alive; SoundPool does not copy buffers. */
    private val samples = ArrayList<Sample>()
    private var master = 1f

    private var musicTrack: AudioTrack? = null
    @Volatile private var musicPlaying = false

    /** A rendered PCM buffer; {SoundPool.load} reads it once. */
    private class Sample(val data: ShortArray)

    override val available: Boolean get() = soundPool != null || audioManager() != null

    init {
        soundPool?.setOnLoadCompleteListener { _, sampleId, status ->
            synchronized(loadedIds) {
                if (status == 0) loadedIds += sampleId
            }
        }
    }

    private fun audioManager(): AudioManager? =
        runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }.getOrNull()

    // ------------------------------------------------------------------
    // Effects
    // ------------------------------------------------------------------

    override fun play(request: SoundRequest) {
        val pool = soundPool ?: return
        // Imported sound assets are not wired to a decoder yet; built-in cues
        // are the guaranteed path and are what every template uses.
        val id = soundIdFor(pool, request.cue) ?: return
        val volume = (request.volume * master).coerceIn(0f, 1f)
        if (volume <= 0.001f) return
        synchronized(loadedIds) {
            if (id !in loadedIds) return
        }
        pool.play(id, volume, volume, request.cue.priority, 0, 1f)
    }

    private fun soundIdFor(pool: SoundPool, cue: SoundCue): Int? {
        soundIds[cue]?.let { return it }
        val sample = renderSample(SoundBank.spec(cue)) ?: return null
        // SoundPool only loads files/descriptors, not raw PCM, so the rendered
        // buffer is written as a small WAV in the cache and loaded from there.
        val file = runCatching { writeWav(cue, sample.data) }.getOrNull() ?: return null
        val id = runCatching { pool.load(file.absolutePath, 1) }.getOrNull() ?: return null
        soundIds[cue] = id
        return id
    }

    /** Writes a 16-bit mono WAV so SoundPool can ingest the synthesised cue. */
    private fun writeWav(cue: SoundCue, pcm: ShortArray): java.io.File {
        val dir = java.io.File(context.cacheDir, "first2d-audio").apply { mkdirs() }
        val file = java.io.File(dir, "${cue.name.lowercase()}.wav")
        if (file.isFile && file.length() > 44) return file
        val dataBytes = pcm.size * 2
        java.io.DataOutputStream(java.io.BufferedOutputStream(file.outputStream())).use { out ->
            out.writeBytes("RIFF")
            out.writeIntLe(36 + dataBytes)
            out.writeBytes("WAVEfmt ")
            out.writeIntLe(16)          // PCM chunk size
            out.writeShortLe(1)         // format = PCM
            out.writeShortLe(1)         // mono
            out.writeIntLe(SAMPLE_RATE)
            out.writeIntLe(SAMPLE_RATE * 2)
            out.writeShortLe(2)         // block align
            out.writeShortLe(16)        // bits per sample
            out.writeBytes("data")
            out.writeIntLe(dataBytes)
            for (s in pcm) out.writeShortLe(s.toInt())
        }
        return file
    }

    private fun java.io.DataOutputStream.writeIntLe(value: Int) {
        writeByte(value and 0xFF)
        writeByte((value ushr 8) and 0xFF)
        writeByte((value ushr 16) and 0xFF)
        writeByte((value ushr 24) and 0xFF)
    }

    private fun java.io.DataOutputStream.writeShortLe(value: Int) {
        writeByte(value and 0xFF)
        writeByte((value ushr 8) and 0xFF)
    }

    /** Renders a [SoundSpec] into 16-bit mono PCM at 44.1 kHz. */
    private fun renderSample(spec: SoundSpec): Sample {
        val rate = SAMPLE_RATE
        val frames = (spec.durationSeconds * rate).toInt().coerceIn(64, rate * 3)
        val data = ShortArray(frames)
        var phase = 0.0
        for (i in 0 until frames) {
            val t = i.toFloat() / frames
            val hz = spec.startHz + (spec.endHz - spec.startHz) * t
            val vibrato = if (spec.vibratoHz > 0f) sin(2.0 * PI * spec.vibratoHz * i / rate) * 0.06 else 0.0
            phase += 2.0 * PI * hz * (1.0 + vibrato) / rate
            val raw = when (spec.wave) {
                SoundSpec.Wave.SINE -> sin(phase)
                SoundSpec.Wave.SQUARE -> if (sin(phase) >= 0.0) 0.55 else -0.55
                SoundSpec.Wave.TRIANGLE -> 2.0 / PI * Math.asin(sin(phase).coerceIn(-1.0, 1.0))
            }
            // Exponential decay with a short attack so notes do not click.
            val attack = (i / (rate * 0.004)).coerceAtMost(1.0)
            val envelope = attack * exp(-spec.decay * t * 3.2)
            val value = raw * envelope * spec.volume
            data[i] = (value.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }
        return Sample(data)
    }

    // ------------------------------------------------------------------
    // Music
    // ------------------------------------------------------------------

    override fun playMusic(assetId: String?, volume: Float) {
        stopMusic()
        if (assetId == null) return
        // Built-in music is generated; imported music files are not decoded yet
        // (they are preserved in the bundle for the game runtime).
        val pcm = renderMusicLoop() ?: return
        musicPlaying = true
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: run { musicPlaying = false; return }

        musicTrack = track
        runCatching {
            val written = track.write(pcm, 0, pcm.size)
            if (written <= 0) error("Music buffer could not be written")
            track.setLoopPoints(0, written, -1)
            track.setVolume((volume * master).coerceIn(0f, 1f))
            track.play()
        }.onFailure { stopMusic() }
    }

    override fun stopMusic() {
        musicPlaying = false
        musicTrack?.let { track ->
            runCatching {
                track.pause()
                track.flush()
                track.stop()
            }
            runCatching { track.release() }
        }
        musicTrack = null
    }

    /** Renders the built-in four-bar loop in a background-friendly way. */
    private fun renderMusicLoop(): ShortArray? {
        val notes = SoundBank.BUILTIN_MUSIC
        if (notes.isEmpty()) return null
        val beatSeconds = 0.32f
        val totalBeats = notes.sumOf { it.second }
        val frames = (totalBeats * beatSeconds * SAMPLE_RATE).toInt()
        val out = ShortArray(frames)
        var cursor = 0
        for ((hz, beats) in notes) {
            val noteFrames = (beats * beatSeconds * SAMPLE_RATE).toInt()
            var phase = 0.0
            for (i in 0 until noteFrames) {
                if (cursor + i >= frames) break
                phase += 2.0 * PI * hz / SAMPLE_RATE
                // Soft triangle-ish tone with a gentle envelope.
                val raw = sin(phase) * 0.6 + sin(phase * 2.0) * 0.12
                val t = i.toFloat() / noteFrames
                val env = (1f - t * 0.55f) * (i / (SAMPLE_RATE * 0.02)).coerceAtMost(1.0)
                out[cursor + i] = (raw * env * 0.22 * Short.MAX_VALUE).toInt().toShort()
            }
            cursor += noteFrames
        }
        return out
    }

    override fun setMasterVolume(volume: Float) {
        master = volume.coerceIn(0f, 1f)
        runCatching { musicTrack?.setVolume((0.35f * master).coerceIn(0f, 1f)) }
    }

    fun release() {
        stopMusic()
        soundPool?.release()
    }

    companion object {
        const val SAMPLE_RATE = 44_100
    }
}
