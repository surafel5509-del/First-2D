package io.first2d.editor.ui

import com.badlogic.gdx.Input
import ktx.app.KtxInputAdapter
import kotlin.math.abs

/** One-frame edges survive taps shorter than a frame. Drag capture belongs to the initiating tool. */
class Pointer : KtxInputAdapter {
    var scale = 1f
    var x = -1
    var y = -1
    var startX = 0
    var startY = 0
    var pressed = false
    var released = false
    var held = false
    var wheel = 0f
    var button = 0
    var double = false
    var context = false
    var capture = ""
    var consumed = false
    private var downTime = 0L
    private var lastTime = 0L
    private var lastX = 0
    private var lastY = 0
    private var longPress = false
    val dx get() = x - startX
    val dy get() = y - startY
    val moved get() = abs(dx) + abs(dy) >= 6
    val click get() = !consumed && released && !longPress && !moved && button == Input.Buttons.LEFT

    override fun mouseMoved(screenX: Int, screenY: Int): Boolean {
        x = (screenX / scale).toInt(); y = (screenY / scale).toInt()
        return false
    }
    override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
        if (pointer != 0) return false
        mouseMoved(screenX, screenY)
        pressed = true; held = true; this.button = button
        startX = x; startY = y; downTime = System.currentTimeMillis(); longPress = false
        return true
    }
    override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
        if (pointer == 0) mouseMoved(screenX, screenY)
        return true
    }
    override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
        if (pointer != 0 || !held) return false
        mouseMoved(screenX, screenY)
        held = false; released = true
        if (button == Input.Buttons.RIGHT && !moved) context = true
        val now = System.currentTimeMillis()
        double = click && now - lastTime < 340 && abs(x - lastX) + abs(y - lastY) < 12
        if (click) { lastX = x; lastY = y; lastTime = now }
        return true
    }
    override fun scrolled(amountX: Float, amountY: Float): Boolean {
        wheel += amountY
        return true
    }
    fun begin() {
        if (held && !longPress && !moved && System.currentTimeMillis() - downTime > 550) {
            context = true; longPress = true
        }
    }
    fun end() {
        if (released) capture = ""
        double = false; context = false; pressed = false; released = false; consumed = false; wheel = 0f
    }
    fun reset() { held = false; capture = ""; end() }
}
