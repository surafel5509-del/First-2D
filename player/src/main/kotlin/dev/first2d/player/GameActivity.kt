package dev.first2d.player

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.widget.TextView
import dev.first2d.platform.CanvasActivity
import dev.first2d.projects.Orientation
import dev.first2d.projects.Project
import dev.first2d.projects.ProjectJson
import dev.first2d.runtime.CanvasScreen
import dev.first2d.runtime.Player
import dev.first2d.runtime.Ui

/** Standalone launcher. There is no editor, compiler, network access or write permission in a game. */
class GameActivity : CanvasActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        try {
            val project = ProjectJson.decode(assets.open("game.json").bufferedReader().use { it.readText() })
            requestedOrientation = when (project.config?.orientation) {
                Orientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                Orientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
                else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
            show(GameScreen(project))
        } catch (error: Exception) {
            setContentView(TextView(this).apply { text = "Unable to load game: ${error.message}" })
        }
    }

    private inner class GameScreen(project: Project) : CanvasScreen(::redraw) {
        private val player = Player(project, audio, editor = false, exit = ::finish)
        override val game get() = player.game
        override fun draw(ui: Ui) = player.draw(ui)
        override fun back(): Boolean {
            if (!running) return false
            pause()
            return true
        }
    }
}
