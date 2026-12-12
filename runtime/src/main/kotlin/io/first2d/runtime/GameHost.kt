package io.first2d.runtime

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import io.first2d.engine.Bus
import io.first2d.engine.Mix
import io.first2d.project.Validation

/**
 * File and audio access for a playing project. Preview, exported builds and automated tests
 * plug in their own roots; nothing in the session touches Gdx.files directly.
 */
class GameHost(val assets: FileHandle) : SessionHost {
    private val audio = Audio(assets, Mix())
    var errors: Int = 0
        private set

    override fun asset(path: String): String? = try {
        val file = assets.child(Validation.asset(path))
        if (file.exists()) file.readString("UTF-8") else null
    } catch (ex: Exception) { null }

    fun file(path: String): FileHandle = assets.child(Validation.asset(path))

    /** Text lookup for scripts; distinguishes "missing" from "unreadable" for diagnostics. */
    fun source(path: String): String? {
        val text = asset(path)
        if (text == null && path.endsWith(".lua")) errors++
        return text
    }

    override fun playSound(path: String, loop: Boolean, volume: Float): Long =
        if (audio.play(path, Bus.SFX, volume, loop)) 1L else 0L

    override fun playMusic(path: String, loop: Boolean, volume: Float, fade: Float): Boolean =
        audio.play(path, Bus.MUSIC, volume, loop, fade)

    override fun stopSound(id: Long) = audio.stopMusic()

    override fun setMix(mix: Mix) { audio.mix = mix }

    fun update(dt: Float) = audio.update(dt)

    fun dispose() { audio.dispose() }
}
