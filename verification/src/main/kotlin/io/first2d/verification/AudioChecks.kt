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
