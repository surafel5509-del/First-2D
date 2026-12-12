package io.first2d.editor.panels

import com.badlogic.gdx.utils.Align
import io.first2d.editor.*
import io.first2d.editor.ui.*
import io.first2d.engine.*
import io.first2d.runtime.ui.HudBox
import io.first2d.runtime.ui.HudLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Screen-space canvas inside the scene view. It shows the HUD exactly where the runtime will
 * draw it and edits widgets with the same gizmos as world objects.
 */
class HudCanvas(private val app: Studio) {
    private val ui get() = app.ui
    private val doc get() = app.doc
    private val boxes = ArrayList<HudBox>()
    private var drag: Entity? = null
    private var originX = 0f
    private var originY = 0f
    private var box: HudBox? = null
    var active = false
        private set

    fun toggle() { active = !active; drag = null }

    fun draw(area: Area, viewW: Float, viewH: Float) = with(ui) {
        val scale = minOf(area.w / viewW, area.h / viewH)
        val w = (viewW * scale).roundToInt()
        val h = (viewH * scale).roundToInt()
        val ox = area.x + (area.w - w) / 2
        val oy = area.y + (area.h - h) / 2
        val scene = doc.scene
        HudLayout.compute(scene, viewW, viewH, boxes)
        fill(ox, oy, w, h, 0x182238ff)
        for (i in boxes.indices) {
            val b = boxes[i]
            val e = b.entity ?: continue
            val widget = e.widget ?: continue
            val x = ox + (b.x * scale).roundToInt()
            val y = oy + ((viewH - b.y - b.h) * scale).roundToInt()
            val bw = (b.w * scale).roundToInt().coerceAtLeast(2)
            val bh = (b.h * scale).roundToInt().coerceAtLeast(2)
            when (widget.kind) {
                WidgetKind.LABEL -> text(e.widget!!.text, x + 2, y + maxOf(9, bh / 2), bw - 4,
                    widget.color.take(6).toInt(16), 12)
                WidgetKind.IMAGE -> {
                    if (widget.image.isNotEmpty()) picture(app.resources.image(widget.image), x, y, bw, bh)
                    else fill(x, y, bw, bh, Ink.EDGE)
                }
                WidgetKind.PROGRESS -> {
                    fill(x, y, bw, bh, widget.background.take(6).toInt(16))
                    fill(x, y, (bw * widget.value).roundToInt(), bh, widget.color.take(6).toInt(16))
                }
                WidgetKind.SLIDER -> {
                    fill(x, y + bh / 4, bw, bh / 2, widget.background.take(6).toInt(16))
                    fill(x + (bw * widget.value).roundToInt() - 3, y, 6, bh, widget.color.take(6).toInt(16))
                }
                WidgetKind.INPUT -> {
                    fill(x, y, bw, bh, widget.background.take(6).toInt(16))
                    text(widget.text, x + 6, y + bh / 2, bw - 10, widget.color.take(6).toInt(16), 12)
                }
                else -> {
                    fill(x, y, bw, bh, widget.background.take(6).toInt(16))
                    if (widget.kind == WidgetKind.BUTTON)
                        text(widget.text, x, y + bh / 2, bw, widget.color.take(6).toInt(16), 12, true, Align.center)
                }
            }
            val selected = e.id in doc.selected
            val over = hover(x, y, bw, bh)
            if (selected || over) border(x, y, bw, bh, if (selected) Ink.BLUE else Ink.SOFT)
            if (over) {
                if (selected) hand(x, y, bw, bh, x + bw, y + bh, scale)
                if (pointer.pressed && app.player == null) later {
                    if (!selected) doc.select(e.id, app.layout.multiple)
                    drag = doc.primary; box = b
                    originX = drag?.transform?.x ?: 0f; originY = drag?.transform?.y ?: 0f
                    doc.begin()
                    pointer.capture = "hud"
                }
                if (pointer.context) later { app.objectMenu() }
                if (pointer.double) later { app.focus() }
            }
        }
        box?.let { b ->
            val e = drag
            if (e != null && pointer.capture == "hud" && pointer.held) {
                if (pointer.moved) {
                    // Screen drags map back to the anchor-relative offsets stored on the entity.
                    e.transform.x = originX + pointer.dx / scale * sign(b, true)
                    e.transform.y = originY + pointer.dy / scale * sign(b, false)
                }
                if (pointer.click) doc.finish()
                if (pointer.released && doc.editing) doc.finish()
            } else if (pointer.released && doc.editing) doc.finish()
        }
        val chosen = doc.primary?.widget
        if (chosen != null && drag == null) toolbar(Area(ox, oy + h - 30, w, 30), doc.primary!!)
        clip(null)
    }

    private fun sign(b: HudBox, horizontal: Boolean): Float {
        // Anchors on the right/bottom inset away from the edge, so a positive offset moves left.
        val anchor = b.entity?.widget?.anchor ?: return 1f
        return when {
            horizontal && anchor in setOf(Anchor.TOP_RIGHT, Anchor.BOTTOM_RIGHT) -> -1f
            !horizontal && anchor in setOf(Anchor.TOP_LEFT, Anchor.TOP_RIGHT, Anchor.TOP) -> -1f
            else -> 1f
        }
    }

    private fun hand(x: Int, y: Int, w: Int, h: Int, cornerX: Int, cornerY: Int, scale: Float) = with(ui) {
        fill(cornerX - 6, cornerY - 2, 8, 2, Ink.BLUE)
        fill(cornerX - 2, cornerY - 6, 2, 8, Ink.BLUE)
    }

    private fun toolbar(a: Area, e: Entity) = with(ui) {
        fill(a.x, a.y, a.w, a.h, 0x0c0e14ee)
        val w = e.widget!!
        val label = "${w.kind.name.lowercase().replaceFirstChar { it.uppercase() }}   ${w.anchor.name.lowercase().replace('_', ' ')}"
        text(label, a.x + 12, a.y + a.h / 2, a.w - 320, Ink.SOFT, 12)
        fun field(name: String, value: String, x: Int, width: Int, set: (String) -> Unit) {
            card(x, a.y + 4, width, a.h - 8, Ink.BACK)
            text(name, x + 7, a.y + a.h / 2, 14, Ink.MUTED, 11, true)
            text(value, x + 20, a.y + a.h / 2, width - 24, Ink.TEXT, 12)
            if (app.player == null && hit(x, a.y + 4, width, a.h - 8))
                later { app.ask(name, value) { v -> doc.edit { set(v) } } }
        }
        var x = a.end - 300
        field("X", fmt(e.transform.x), x, 62) { e.transform.x = it.toFloat() }
        field("Y", fmt(e.transform.y), x + 66, 62) { e.transform.y = it.toFloat() }
        if (app.player == null && push("Anchor", "maximize-2", x + 136, a.y + 4, 112, a.h - 8)) later {
            menu(Anchor.entries.map { Option(it.name.lowercase().replace('_', ' '), "maximize-2") { doc.edit { w.anchor = it } } })
        }
    }

    private fun fmt(value: Float) = if (abs(value - value.toInt()) < .01f) value.toInt().toString() else "%.1f".format(value)
}
