package io.first2d.runtime

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.utils.ScreenUtils
import io.first2d.project.Codec
import io.first2d.runtime.graphics.Resources
import io.first2d.runtime.graphics.SceneRenderer
import ktx.app.KtxApplicationAdapter

/**
 * Standalone game adapter used by exported builds. Resources live in `assets/` and the
 * project document next to them, so the same class serves an installed APK and a desktop test.
 */
class GameApplication(private val root: String = "assets") : KtxApplicationAdapter {
    private lateinit var resources: Resources
    private lateinit var renderer: SceneRenderer
    private lateinit var player: Player
    private lateinit var host: GameHost
    override fun create() {
        val assets = Gdx.files.internal(root)
        val projectFile = if (assets.exists()) assets.parent().child("project.json") else Gdx.files.internal("project.json")
        val data = Codec.decode(projectFile.readString("UTF-8"))
        // Saves go to the platform's writable data directory, never into the read-only asset pack.
        val saves = if (Gdx.files.isLocalStorageAvailable) Gdx.files.local("save") else null
        host = GameHost(if (assets.exists()) assets else Gdx.files.internal("."), saves)
        resources = Resources(host.file(".")) { Gdx.app.error("First2D", it) }
        renderer = SceneRenderer(resources)
        player = Player(data, data.start, resources, host) { Gdx.app.log("First2D", it) }
        Gdx.input.inputProcessor = player
    }
    override fun render() {
        ScreenUtils.clear(.04f, .045f, .06f, 1f)
        player.frame(renderer, Gdx.graphics.deltaTime, 0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
    }
    override fun pause() { player.suspend(); host.persist() }

    /**
     * The backend drops the input processor while the activity is not in front. Without putting
     * it back, a game that was merely switched away from comes back unable to read any touch.
     */
    override fun resume() {
        Gdx.input.inputProcessor = player
        Gdx.graphics.requestRendering()
    }
    override fun dispose() {
        host.persist()
        player.dispose(); renderer.dispose(); resources.dispose(); host.dispose()
    }
}
