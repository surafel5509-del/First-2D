package io.first2d.runtime

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.audio.Sound
import com.badlogic.gdx.files.FileHandle
import io.first2d.project.Validation

/**
 * File and audio access for a playing project. Preview, exported builds and automated tests
 * plug in their own roots; nothing in the session touches Gdx.files directly.
 */
class GameHost(val assets: FileHandle) : SessionHost {
    private val audio = HashMap<String, Sound>()
    private val playing = LongArrayCounter()

    override fun asset(path: String): String? = try {
        val file = assets.child(Validation.asset(path))
        if (file.exists()) file.readString("UTF-8") else null
    } catch (ex: Exception) { null }

    fun file(path: String): FileHandle = assets.child(Validation.asset(path))

    override fun playSound(path: String, loop: Boolean, volume: Float): Long {
        if (path.startsWith("http") || path.contains("..")) return 0L
        val sound = audio.getOrPut(path) {
            try { Gdx.audio.newSound(assets.child(Validation.asset(path))) }
            catch (ex: Exception) { Gdx.app.error("First2D", "Audio $path: ${ex.message}"); return 0L }
        }
        return sound.play(volume.coerceIn(0f, 1f), 1f, 0f).also { playing.plus() }
    }

    override fun stopSound(id: Long) { audio.values.forEach { it.stop(id) } }

    fun dispose() { audio.values.forEach { it.dispose() }; audio.clear() }

    private class LongArrayCounter { fun plus() = Unit }
}
