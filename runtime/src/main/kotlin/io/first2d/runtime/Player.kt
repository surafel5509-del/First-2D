package io.first2d.runtime

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.utils.Disposable
import io.first2d.engine.Project
import io.first2d.runtime.graphics.Resources
import io.first2d.runtime.graphics.SceneRenderer
import io.first2d.runtime.graphics.View
import io.first2d.runtime.ui.Hud
import ktx.app.KtxInputAdapter

/** Both standalone games and editor previews call this exact frame and input path. */
class Player(val data: Project, start: Int, val resources: Resources,
             private val host: SessionHost? = null, private val report: (String) -> Unit = {}) : KtxInputAdapter, Disposable {
    val session = Session(data, start, host) { report(it) }
    val view = View()
    val hud = Hud(resources)
    /** Focused HUD text field, fed by real key input below. */
    val typing = io.first2d.runtime.ui.TextInput(session.world, session.controls)

    init { hud.focus = { id -> typing.focus(id) } }
    private val keys = HashMap<Int, String>()
    private var loaded = session.world
    var paused: Boolean
        get() = session.clock.paused
        set(value) { session.clock.paused = value; session.controls.reset() }

    init {
        for (binding in data.controls) keys[Input.Keys.valueOf(binding.key)] = binding.action
        resources.preload(loaded.scene)
    }
    override fun keyDown(keycode: Int): Boolean {
        // A focused text field owns the keyboard until it submits or cancels.
        if (typing.focused != 0) {
            when (keycode) {
                Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER -> { typing.submit(); return true }
                Input.Keys.ESCAPE -> { typing.cancel(); return true }
                Input.Keys.BACKSPACE, Input.Keys.DEL -> { typing.backspace(); return true }
            }
            val character = com.badlogic.gdx.Input.Keys.toString(keycode)
            if (character.length == 1) {
                val c = character[0]
                if (c.isLetterOrDigit() || c in " ._-@:") { typing.typeChar(if (shift()) c.uppercaseChar() else c.lowercaseChar()); return true }
            }
            return true
        }
        val action = keys[keycode] ?: return false
        if (!paused) session.controls.set(action, true)
        return true
    }
    override fun keyUp(keycode: Int): Boolean {
        session.controls.set(keys[keycode] ?: return false, false)
        return true
    }
    private fun pointer(x: Int, y: Int): Boolean {
        val px = x.toFloat(); val py = (Gdx.graphics.height - y).toFloat()
        if (!view.contains(px, py)) return false
        session.controls.x = view.worldX(px); session.controls.y = view.worldY(py)
        return true
    }
    override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
        if (paused) return false
        view.game(loaded)
        // HUD controls are hit first so a button on top of the world never moves the camera.
        if (hud.touch(loaded, view, screenX, screenY, pointer, true, session.controls)) return true
        if (!pointer(screenX, screenY)) return false
        session.controls.set("touch", true)
        return true
    }
    override fun touchDragged(screenX: Int, screenY: Int, pointer: Int) = pointer(screenX, screenY)
    override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
        hud.touch(loaded, view, screenX, screenY, pointer, false, session.controls)
        session.controls.set("touch", false)
        return false
    }
    private fun shift() = Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT)

    fun step() { paused = true; session.clock.singleStep(session) }
    /** Advances a fixed number of ticks without rendering; used by tests and the profiler. */
    fun advance(ticks: Int) { repeat(ticks) { session.clock.singleStep(session) } }
    fun frame(renderer: SceneRenderer, elapsed: Float, x: Int, y: Int, width: Int, height: Int) {
        host?.let { if (it is GameHost) it.update(elapsed) }
        session.clock.advance(elapsed, session)
        if (loaded !== session.world) {
            loaded = session.world
            resources.preload(loaded.scene)
            // A field belongs to one scene; a scene change must not leave focus dangling.
            typing.cancel()
        }
        view.set(x, y, width, height).game(loaded)
        // A script may retarget the camera at runtime; the document's own follow target is the
        // starting point, not the only option.
        if (session.followId != 0) loaded[session.followId]?.let { target ->
            view.centerX = target.transform.x; view.centerY = target.transform.y
        }
        if (session.shakeLeft > 0f) shake(view)
        renderer.render(loaded, view, session.particles)
        hud.draw(loaded, view, session.controls)
    }
    /**
     * Camera shake, applied to the view rather than to any object, so it never changes game state.
     * The offset decays with the remaining duration so a shake settles instead of stopping dead.
     */
    private fun shake(view: View) {
        val fade = (session.shakeLeft / 0.4f).coerceIn(0f, 1f)
        val amplitude = session.shakeAmplitude * fade
        val phase = session.elapsed * 47f
        view.centerX += kotlin.math.sin(phase.toDouble()).toFloat() * amplitude * view.units
        view.centerY += kotlin.math.cos((phase * 1.7f).toDouble()).toFloat() * amplitude * view.units
    }

    fun suspend() { session.controls.reset(); hud.releaseAll(session.controls) }
    override fun dispose() { suspend(); hud.dispose() }
}
