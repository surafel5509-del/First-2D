package io.first2d.runtime.ui

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.Disposable
import io.first2d.engine.*
import io.first2d.runtime.graphics.Builtin
import io.first2d.runtime.graphics.Resources
import io.first2d.runtime.graphics.View

/**
 * Immediate-mode HUD renderer and touch router. All widgets are data; layout comes from
 * [HudLayout] and the same boxes are hit-tested, so drawing and input cannot drift apart.
 */
class Hud(private val resources: Resources) : Disposable {
    /** Set by the Player so tapping an INPUT widget focuses the runtime text field. */
    var focus: ((Int) -> Boolean)? = null
    private val batch = SpriteBatch(512)
    private val projection = Matrix4()
    private val boxes = ArrayList<HudBox>()
    private val pressed = HashMap<Int, String>()
    private var defaultFont: BitmapFont? = null
    private val colors = HashMap<String, Color>()

    var buttons: Int = 0
        private set

    private fun font(widget: Widget): BitmapFont {
        widget.font.takeIf { it.isNotEmpty() }?.let { resources.font(it) }?.let { return it }
        defaultFont?.let { return it }
        // The built-in font lives inside the APK's assets on Android; a classpath handle cannot
        // read it there. A device with no readable font still gets text, just not the designer one.
        val built = Builtin.handle("ui.fnt")?.let { file ->
            runCatching { BitmapFont(file) }.getOrNull()
        } ?: runCatching { BitmapFont() }.getOrNull()
        return (built ?: error("No font available")).also { defaultFont = it }
    }

    private var last = ""

    private fun tint(rgba: String) {
        if (rgba == last) return
        last = rgba
        batch.setColor(color(rgba))
    }

    private fun color(rgba: String): Color = colors.getOrPut(rgba) {
        val value = rgba.takeIf { it.length == 8 } ?: "ffffffff"
        Color(value.substring(0, 2).toInt(16) / 255f, value.substring(2, 4).toInt(16) / 255f,
            value.substring(4, 6).toInt(16) / 255f, value.substring(6, 8).toInt(16) / 255f)
    }

    fun draw(world: World, view: View, controls: Controls) {
        val scene = world.scene
        HudLayout.compute(scene, scene.viewWidth, scene.viewHeight, boxes)
        if (boxes.isEmpty()) { buttons = 0; return }
        Gdx.gl.glViewport(view.x, view.y, view.width, view.height)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        projection.setToOrtho2D(0f, 0f, scene.viewWidth, scene.viewHeight)
        batch.projectionMatrix = projection
        batch.begin()
        buttons = 0
        val order = world.drawOrder
        // Draw in scene order; containers first so their backgrounds sit behind children.
        for (i in boxes.indices) {
            val box = boxes[i]
            val e = box.entity ?: continue
            if (order.none { it === e }) continue
            drawWidget(e.widget ?: continue, box, controls)
            if (e.widget?.kind == WidgetKind.BUTTON) buttons++
        }
        batch.setColor(Color.WHITE)
        batch.end()
    }

    private fun drawWidget(w: Widget, box: HudBox, controls: Controls) = with(batch) {
        val x = box.x
        val y = box.y
        when (w.kind) {
            WidgetKind.PANEL, WidgetKind.COLUMN, WidgetKind.ROW, WidgetKind.SCROLL -> {
                tint(w.background); draw(resources.white, x, y, box.w, box.h)
            }
            WidgetKind.BUTTON -> {
                val down = pressed.containsValue(w.event)
                tint(if (down) "ffffffff" else w.background)
                draw(resources.white, x, y, box.w, box.h)
                text(w.text, w, box, w.color)
            }
            WidgetKind.LABEL -> text(w.text, w, box, w.color)
            WidgetKind.IMAGE -> {
                if (w.image.isNotEmpty()) {
                    tint("ffffffff")
                    draw(resources.image(w.image), x, y, box.w, box.h)
                }
            }
            WidgetKind.PROGRESS -> {
                tint(w.background); draw(resources.white, x, y, box.w, box.h)
                tint(w.color); draw(resources.white, x, y, box.w * w.value.coerceIn(0f, 1f), box.h)
            }
            WidgetKind.SLIDER -> {
                val track = box.h * .35f
                tint(w.background); draw(resources.white, x, y + (box.h - track) / 2, box.w, track)
                tint(w.color); draw(resources.white, x + box.w * w.value, y, box.h * .5f, box.h)
            }
            WidgetKind.INPUT -> {
                tint(w.background); draw(resources.white, x, y, box.w, box.h)
                text(w.text, w, box, w.color)
            }
        }
    }

    private fun text(value: String, w: Widget, box: HudBox, tint: String) {
        if (value.isEmpty()) return
        // Font drawing changes the batch colour, so flush the pending tinted quads first.
        batch.setColor(Color.WHITE)
        val font = font(w)
        font.data.setScale(.62f)
        font.color = color(tint)
        val baseline = box.y + (box.h + font.capHeight * .62f) / 2
        font.draw(batch, value, box.x + 10, baseline, box.w - 20, if (w.kind == WidgetKind.LABEL) Align.left else Align.center, false)
        last = ""
    }

    /** Returns true when a widget consumed the press. Multi-touch presses are tracked per pointer. */
    fun touch(world: World, view: View, screenX: Int, screenY: Int, pointer: Int, down: Boolean, controls: Controls): Boolean {
        val scene = world.scene
        val scale = view.width / scene.viewWidth
        val px = (screenX - view.x) / scale
        val py = (view.height - (screenY - view.y)) / scale
        if (down) {
            for (i in boxes.indices.reversed()) {
                val box = boxes[i]
                val widget = box.entity?.widget ?: continue
                if (widget.kind == WidgetKind.BUTTON) {
                    if (!box.contains(px, py)) continue
                    pressed[pointer] = widget.event
                    controls.set(widget.event, true)
                    world.events.emit(GameEvent("ui", box.entity!!.id, 0, widget.event))
                    return true
                }
                if (widget.kind == WidgetKind.INPUT && box.contains(px, py)) {
                    // Touch on a field focuses it; the Player feeds the actual keystrokes.
                    focus?.invoke(box.entity!!.id)
                    return true
                }
                if (widget.kind == WidgetKind.SLIDER && box.contains(px, py)) {
                    widget.value = ((px - box.x) / box.w).coerceIn(0f, 1f)
                    controls.set(widget.event, true)
                    return true
                }
            }
        } else {
            val action = pressed.remove(pointer) ?: return false
            controls.set(action, false)
            return true
        }
        return false
    }

    fun releaseAll(controls: Controls) {
        for (action in pressed.values) controls.set(action, false)
        pressed.clear()
    }

    override fun dispose() {
        batch.dispose()
        defaultFont?.dispose()
    }
}
