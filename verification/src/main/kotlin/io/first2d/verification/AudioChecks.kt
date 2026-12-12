package io.first2d.verification

import io.first2d.engine.Bus
import io.first2d.engine.Mix
import io.first2d.runtime.Audio
import java.io.File

/**
 * Bus math and fade bookkeeping are pure; playback itself needs an audio device and is only
 * exercised on a host. A missing file must fail without throwing into the game loop.
 */
fun audioChecks() = suite("audio buses") {
    val mix = Mix(master = 0.5f, music = 0.8f, sfx = 1f)
    val audio = Audio(com.badlogic.gdx.files.FileHandle(File("/definitely/missing")), mix)
    check(audio.busGain(Bus.SFX) == 0.5f)
    check(audio.busGain(Bus.MUSIC) == 0.4f)
    check(!audio.play("nope.wav", Bus.SFX, 1f, false)) { "Missing file reported success" }
    check(!audio.play("../escape.wav", Bus.SFX, 1f, false)) { "Path traversal reached the filesystem" }
    audio.setVolume(Bus.MUSIC, 1f)
    check(audio.busGain(Bus.MUSIC) == 0.5f && busyMix(mix))
    audio.setVolume(Bus.SFX, 4f)
    check(mix.sfx == 1f) { "Bus gain was not clamped" }
    audio.update(1f)
    check(audio.soundsPlaying == 0)
    audio.dispose()
}

private fun busyMix(mix: Mix) = mix.music == 1f && mix.master == 0.5f

/**
 * The mixer is only useful if what it saves is what the game plays. These checks drive the real
 * [Audio] bus maths and the real document round trip, so a fader that does not reach the engine or
 * a mix that does not persist is a red run.
 */
fun mixerChecks() = suite("audio mixer") {
    val mix = Mix()
    // A silent mix must silence both buses, including the master the game is played through.
    mix.master = 0f; mix.music = 1f; mix.sfx = 1f
    // Bus gain is pure maths over the mix; the folder is never read because nothing is played.
    val silent = Audio(com.badlogic.gdx.files.FileHandle(java.io.File(".")), mix)
    check(silent.busGain(Bus.SFX) == 0f) { "Master zero must silence SFX" }
    check(silent.busGain(Bus.MUSIC) == 0f) { "Master zero must silence music" }
    mix.master = 1f; mix.music = .5f; mix.sfx = .25f
    check(kotlin.math.abs(silent.busGain(Bus.SFX) - .25f) < 1e-6f) { "SFX gain ${silent.busGain(Bus.SFX)}" }
    check(kotlin.math.abs(silent.busGain(Bus.MUSIC) - .5f) < 1e-6f) { "Music gain ${silent.busGain(Bus.MUSIC)}" }
    // The engine reads the mix object by reference, so a live fader move is heard without a restart.
    mix.sfx = .8f
    check(silent.busGain(Bus.SFX) == .8f) { "Changing the mix did not reach the engine" }
    silent.dispose()

    // Faders are clamped by the UI, but the document is still the source of truth on load.
    val project = io.first2d.project.Codec.decode(io.first2d.project.Codec.encode(io.first2d.engine.Project("Mixer")))
    project.mix = Mix(master = .75f, music = .25f, sfx = .9f)
    val restored = io.first2d.project.Codec.decode(io.first2d.project.Codec.encode(project))
    check(restored.mix.master == .75f && restored.mix.music == .25f && restored.mix.sfx == .9f) {
        "The mix did not survive save and load: ${restored.mix.master}/${restored.mix.music}/${restored.mix.sfx}"
    }
    // A hostile document must not load a mix that can blow the mixers out.
    val hostile = io.first2d.project.Codec.encode(project).replace("\"master\": 0.75", "\"master\": 9.0")
    val loaded: io.first2d.engine.Project? = runCatching { io.first2d.project.Codec.decode(hostile) }.getOrNull()
    check(loaded == null || loaded.mix.master <= 4f) { "An out-of-range master was accepted: ${loaded?.mix?.master}" }
}
