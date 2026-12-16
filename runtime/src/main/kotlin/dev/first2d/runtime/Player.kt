package dev.first2d.runtime

import dev.first2d.engine.audio.*
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Game
import dev.first2d.engine.input.Button
import dev.first2d.engine.render.*
import dev.first2d.engine.scene.GameObject
import dev.first2d.engine.scene.Layer
import dev.first2d.engine.scene.Role
import dev.first2d.projects.Project
import dev.first2d.projects.spritePath

/**
 * Identical game HUD, renderer and simulation for preview and exported games. [saved] is what the host
 * last kept for this game; [persist] receives the whole save again after any frame in which the game wrote.
 */
class Player(project: Project, mixer: AudioMixer, private val editor: Boolean,
    saved: String? = null, private val persist: (String) -> Unit = {}, private val exit: () -> Unit) {
    private val renderer = SceneRenderer(project::spritePath)
    private val exitLabel = if (editor) "Editor" else "Exit"
    private val camera = Camera2D()
    private val debugger = if (editor) Debugger() else null
    val game = Game(project.scenes, if (editor) project.scenes.indexOf(project.scene) else 0, Soundtrack(project, mixer), saved)

    /** Presents one frame, then keeps what the last step saved: the frame that shows a change is the one that stores it. */
    fun draw(ui: Ui) { present(ui); flushSave() }

    /** Hands [persist] the whole save, once per change. Hosts call it again before the game leaves memory. */
    fun flushSave() { if (game.save.modified) persist(game.saved()) }

    /** Empties the save, in the running game and wherever the host keeps it. */
    fun resetSave() { game.save.clear(); flushSave() }

    private fun present(ui: Ui) = with(ui) {
        camera.view = screen
        // Between two fixed steps, the view and every object are blended towards the step in progress.
        val alpha = game.alpha
        val window = game.windowAt(alpha)
        camera.frame(window)
        val stage = camera.screen(window)
        val shadowed = game.scene.world.shadows
        val casters = ArrayList<GameObject>()
        var missing = false
        var drawn = 0
        s.clipped(stage) {
            renderer.sky(s, stage, game.scene, window)
            var terrainDrawn = false
            for (obj in game.renderObjects()) {
                if (!terrainDrawn && obj.layer != Layer.BACK) {
                    if (!renderer.terrain(s, camera, game.scene.tiles, debugger?.outlineTiles == true)) missing = true
                    terrainDrawn = true
                }
                val visible = game.displayed(obj, alpha) ?: continue
                // Shadow casters follow their displayed poses and are not culled: a wall just outside
                // the view still darkens a light at its edge.
                if (shadowed && obj.role in CasterSet.CASTERS) casters += visible
                if (!camera.sees(visible.transform)) continue
                drawn++
                val player = obj.role == Role.PLAYER
                if (!renderer.drawObject(s, camera, visible, if (player) game.motionSeconds else game.seconds,
                        if (player) game.motion else null)) missing = true
                debugger?.collider(s, camera, visible)
            }
            if (!terrainDrawn && !renderer.terrain(s, camera, game.scene.tiles, debugger?.outlineTiles == true)) missing = true
            for ((pose, text) in game.texts()) renderer.drawText(s, camera, pose, text)
            game.particles.draw(s, camera)
            renderer.lighting(s, camera, game.scene, game.lights(), if (shadowed) CasterSet.of(casters) else CasterSet.EMPTY)
        }
        val pad = if (compact) 14f else 20f
        val box = Box(pad, pad, 114f, 44f)
        val glass = 0xd415161f.toInt()
        s.rect(box, glass, 11f)
        icon("arrow-left", box.copy(w = 42f), size = 21f)
        s.text(exitLabel, box.x + 43f, box.cy, 16f, Theme.text, Weight.MEDIUM)
        controls.hit(box, exitLabel) { exit() }
        feedback(box)
        if (game.scene.world.tankShooter) {
            val statusBox = box.translate(box.w + 10f, 0f).copy(w = 250f)
            s.rect(statusBox, glass, 11f)
            label("♥ ${game.tankLives}   Hostiles ${game.tankKills}/${game.tankEnemies}   Cache ${game.score}/${game.total}",
                statusBox.x + 12f, statusBox.cy, statusBox.w - 20f, 14f, Theme.text, Weight.BOLD)
        } else if (game.total > 0) {
            val score = box.translate(box.w + 10f, 0f).copy(w = 104f)
            s.rect(score, glass, 11f)
            s.image("sprites/gem.png", score.copy(w = 44f).centered(24f), smooth = false)
            s.text("${game.score} / ${game.total}", score.x + 47f, score.cy, 16f, Theme.text, Weight.BOLD)
        }
        val inspectPaused = game.status == Game.Status.PAUSED && debugger?.visible == true
        if ((game.status != Game.Status.RUNNING && !inspectPaused) || missing) {
            status(ui, missing)
            return@with
        }

        val restart = box.copy(x = w - pad - 48f, w = 48f)
        val pause = restart.translate(-58f, 0f)
        s.rect(restart, glass, 11f); s.rect(pause, glass, 11f)
        tool(restart, "rotate-cw", "Restart", color = Theme.text) { game.restart() }
        if (inspectPaused) tool(pause, "play", "Resume", color = Theme.accent) { game.resume() }
        else tool(pause, "pause", "Pause", color = Theme.text) { controls.cancel(); game.pause() }
        if (debugger != null) {
            val switch = pause.translate(-58f, 0f)
            s.rect(switch, glass, 11f)
            tool(switch, "activity", "Debug", selected = debugger.visible,
                color = if (debugger.visible) Theme.accent else Theme.text) { debugger.visible = !debugger.visible }
            if (debugger.visible) debugger.draw(this, game, pad, drawn)
        }
        if (inspectPaused) return@with
        if (game.needsGems || game.notice.isNotEmpty()) {
            val reminder = Box(w / 2 - 120f, pad, 240f, 44f)
            s.rect(reminder, glass, 11f)
            label(if (game.needsGems) "Collect all the gems first" else game.notice,
                reminder.x + 18f, reminder.cy, reminder.w - 32f, 15f, Theme.accent, Weight.MEDIUM)
        }
        val size = if (compact) 64f else 73f
        fun padButton(x: Float, button: Button, key: String, title: String) {
            val target = Box(x, h - pad - size, size, size)
            val active = game.input.held(button)
            val light = active || button == Button.JUMP
            val color = when { active -> Theme.text; light -> Theme.accent; else -> glass }
            s.rect(target, color, 23f)
            s.rect(target.inset(.75f), 0x55ffffff, 23f, 1.5f)
            icon(key, target, if (light) Theme.bg else Theme.text, 32f)
            controls.hit(target, title, hold = { game.input.touch(button, it) })
        }
        padButton(pad, Button.LEFT, "arrow-left", "Left")
        padButton(pad + size + 12f, Button.RIGHT, "arrow-right", "Right")
        if (game.scene.world.topDown) {
            padButton(w - pad - 2 * size - 12f, Button.UP, "arrow-up", "Up")
            padButton(w - pad - size, Button.DOWN, "arrow-down", "Down")
            if (game.scene.world.tankShooter) {
                val fire = Box(w - pad - size, h - pad - size * 2 - 14f, size, size)
                s.rect(fire, if (game.input.held(Button.FIRE)) Theme.accent else glass, 23f)
                s.text("FIRE", fire.cx, fire.cy, 13f,
                    if (game.input.held(Button.FIRE)) Theme.bg else Theme.text, Weight.BOLD, Align.CENTER)
                controls.hit(fire, "Fire", hold = { game.input.touch(Button.FIRE, it) })
            }
        } else padButton(w - pad - size, Button.JUMP, "arrow-up", "Jump")
    }

    private fun status(ui: Ui, missing: Boolean) = with(ui) {
        if (missing) game.pause()
        val error = if (missing) "An image is missing. Replace its object in the editor." else game.error
        val complete = game.status == Game.Status.COMPLETE
        val title = when { error != null -> "Cannot play scene"; complete -> "Game complete!"; else -> "Paused" }
        val info = error ?: if (complete) "${game.scene.name}   ·   ${game.score} of ${game.total} gems" else game.scene.name
        val area = modal(title, 546f, 209f) { if (error == null && !complete) game.resume() else exit() }
        // Authors test a returning player against the save Play keeps for the project; this starts it over.
        // It shares the info row, which narrows so the two never overlap.
        val reset = if (editor && error == null && game.save.data.size > 0) Box(area.right - 177f, area.y + 73f, 153f, 30f) else null
        label(info, area.x + 24f, area.y + 88f, area.w - 48f - (reset?.w ?: 0f), 16f, Theme.muted)
        if (reset != null) {
            s.text("Reset save data", reset.right, reset.cy, 13f, Theme.text, Weight.MEDIUM, Align.RIGHT)
            controls.hit(reset, "Reset save data") { resetSave() }
        }
        val edit = Box(area.x + 24f, area.bottom - 73f, 137f, 47f)
        button(edit, exitLabel, "arrow-left") { exit() }
        if (error == null) {
            val resume = edit.copy(x = area.right - 177f, w = 153f)
            if (complete) button(resume, "Play again", "rotate-cw", true) { game.restart() }
            else {
                button(resume.translate(-150f, 0f).copy(w = 138f), "Restart", "rotate-cw") { game.restart() }
                button(resume, "Resume", "play", true) { game.resume() }
            }
        }
    }
}

/** Project sounds through the shared mixer: music loops on its own bus and survives scene loads. */
private class Soundtrack(private val project: Project, private val mixer: AudioMixer) : GameAudio {
    override fun trigger(cue: Cue) {
        val asset = project.sounds.firstOrNull { it.cue == cue } ?: return
        val music = cue == Cue.MUSIC
        mixer.start(asset.path(project.id), asset.volume, if (music) Bus.MUSIC else Bus.SFX, loop = music)
    }
    // A script names a sound as the Sounds library shows it; anything else is played as an asset key. Two imports
    // may share a name and the library cannot rename either, so the first one answers.
    override fun play(path: String, volume: Float) {
        val named = project.sounds.firstOrNull { it.name == path }
        mixer.play(named?.path(project.id) ?: path, volume)
    }
    override fun pause() = mixer.pause()
    override fun resume() = mixer.resume()
    override fun stop() = mixer.stop()
}
