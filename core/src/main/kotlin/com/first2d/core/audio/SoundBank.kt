package com.first2d.core.audio

/**
 * Platform-independent audio description.
 *
 * The core never touches Android audio APIs (that would make the engine
 * untestable on the JVM and unusable in a future desktop runtime). Instead the
 * gameplay layer emits [SoundCue]s and a shell supplies an [AudioBackend].
 *
 * Built-in cues are synthesised by the host from a small waveform recipe
 * ([SoundSpec]); imported sounds reference a project asset instead. This keeps
 * the APK tiny and gives every new project a complete sound set on day one.
 */
enum class SoundCue {
    JUMP,
    LAND,
    COIN,
    HURT,
    CHECKPOINT,
    STOMP,
    GOAL,
    GAME_OVER,
    UI_CLICK,
    MUSIC,
    ;

    /** Mixing priority; higher wins when channels are scarce. */
    val priority: Int get() = when (this) {
        GOAL, GAME_OVER -> 3
        HURT, STOMP, CHECKPOINT -> 2
        else -> 1
    }
}

/**
 * A tiny synthesis recipe: a pitched sine/square chirp that an Android shell
 * can render into a `SoundPool` sample in a few milliseconds.
 *
 * Keeping the recipe (rather than a WAV blob) in the core means the sound
 * design is data, testable and tweakable by designers later.
 */
data class SoundSpec(
    val startHz: Float,
    val endHz: Float,
    val durationSeconds: Float,
    val volume: Float = 0.5f,
    val wave: Wave = Wave.SINE,
    val decay: Float = 1.6f,
    val vibratoHz: Float = 0f,
) {
    enum class Wave { SINE, SQUARE, TRIANGLE }
}

/** A request to play sound [cue]. [assetId] overrides the built-in synth. */
data class SoundRequest(
    val cue: SoundCue,
    val assetId: String? = null,
    val volume: Float = 1f,
)

/** Implemented by the app module; the core and editor only see this. */
interface AudioBackend {
    /** Fire-and-forget effect. */
    fun play(request: SoundRequest)

    /** Start looping scene music for an asset (builtin or imported). */
    fun playMusic(assetId: String?, volume: Float)

    fun stopMusic()

    fun setMasterVolume(volume: Float)

    /** True when the device can actually make sound. */
    val available: Boolean
}

/** No-op backend used by tests, the editor preview and previews without audio. */
object SilentAudio : AudioBackend {
    override fun play(request: SoundRequest) = Unit
    override fun playMusic(assetId: String?, volume: Float) = Unit
    override fun stopMusic() = Unit
    override fun setMasterVolume(volume: Float) = Unit
    override val available: Boolean = false
}

/**
 * The project's sound palette: which synth recipe each cue uses.
 *
 * These defaults are deliberately musical (a rising coin ting, a descending
 * hurt buzz) because consistent pitch language is what makes a small game feel
 * polished without custom audio files.
 */
object SoundBank {

    fun spec(cue: SoundCue): SoundSpec = when (cue) {
        SoundCue.JUMP -> SoundSpec(420f, 780f, 0.13f, volume = 0.32f, wave = SoundSpec.Wave.TRIANGLE, decay = 3f)
        SoundCue.LAND -> SoundSpec(180f, 120f, 0.08f, volume = 0.22f, decay = 4f)
        SoundCue.COIN -> SoundSpec(880f, 1560f, 0.16f, volume = 0.35f, decay = 2.8f)
        SoundCue.HURT -> SoundSpec(360f, 110f, 0.32f, volume = 0.45f, wave = SoundSpec.Wave.SQUARE, decay = 1.8f)
        SoundCue.CHECKPOINT -> SoundSpec(660f, 1320f, 0.28f, volume = 0.35f, decay = 2.2f)
        SoundCue.STOMP -> SoundSpec(520f, 240f, 0.12f, volume = 0.32f, wave = SoundSpec.Wave.SQUARE, decay = 3.2f)
        SoundCue.GOAL -> SoundSpec(660f, 1760f, 0.55f, volume = 0.45f, decay = 1.2f, vibratoHz = 9f)
        SoundCue.GAME_OVER -> SoundSpec(440f, 90f, 0.9f, volume = 0.5f, wave = SoundSpec.Wave.TRIANGLE, decay = 1f)
        SoundCue.UI_CLICK -> SoundSpec(1200f, 900f, 0.045f, volume = 0.15f, decay = 4f)
        SoundCue.MUSIC -> SoundSpec(220f, 220f, 1f, volume = 0.1f)
    }

    /**
     * Deterministic four-bar ambient loop used as built-in music. Each entry is
     * (frequency Hz, beats). Rendering it on the host keeps the core free of
     * audio buffers while still giving projects music out of the box.
     */
    val BUILTIN_MUSIC: List<Pair<Float, Int>> = listOf(
        261.63f to 2, 329.63f to 2, 392.00f to 2, 329.63f to 2,
        293.66f to 2, 349.23f to 2, 440.00f to 2, 349.23f to 2,
        261.63f to 2, 329.63f to 2, 392.00f to 2, 523.25f to 2,
        293.66f to 2, 349.23f to 2, 392.00f to 4,
    )

    /**
     * Maps gameplay events to cues. Pure and testable: the play session asks
     * this what to play for each event, which means sound design is a single
     * reviewable table instead of scattered `playSound` calls.
     */
    fun cueFor(eventName: String): SoundCue? = when (eventName) {
        "jump" -> SoundCue.JUMP
        "land" -> SoundCue.LAND
        "coin" -> SoundCue.COIN
        "hurt" -> SoundCue.HURT
        "checkpoint" -> SoundCue.CHECKPOINT
        "stomp" -> SoundCue.STOMP
        "goal" -> SoundCue.GOAL
        "gameOver" -> SoundCue.GAME_OVER
        else -> null
    }
}
