package dev.first2d.engine.ui

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*

/** Anchor presets for responsive in-game UI widgets across phone and tablet aspect ratios. */
enum class Anchor {
    TOP_LEFT, TOP_CENTER, TOP_RIGHT,
    CENTER_LEFT, CENTER, CENTER_RIGHT,
    BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT,
}

enum class WidgetKind { PANEL, LABEL, BUTTON, IMAGE, PROGRESS_BAR, HEALTH_BAR, SLIDER }

data class UiWidget(
    val id: String,
    val kind: WidgetKind,
    val anchor: Anchor = Anchor.TOP_LEFT,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val width: Float = 160f,
    val height: Float = 44f,
    val text: String = "",
    val imageKey: String? = null,
    val value: Float = 1f, // 0..1 for progress/health/slider
    val bgColor: Int = 0xD81A202C.toInt(),
    val fgColor: Int = 0xFFF7FAFC.toInt(),
    val accentColor: Int = 0xFF42C77A.toInt(),
    val radius: Float = 8f,
    val visible: Boolean = true,
) {
    fun resolve(screen: Box): Box {
        val x = when (anchor) {
            Anchor.TOP_LEFT, Anchor.CENTER_LEFT, Anchor.BOTTOM_LEFT -> screen.x + offsetX
            Anchor.TOP_CENTER, Anchor.CENTER, Anchor.BOTTOM_CENTER -> screen.cx - width / 2f + offsetX
            Anchor.TOP_RIGHT, Anchor.CENTER_RIGHT, Anchor.BOTTOM_RIGHT -> screen.right - width - offsetX
        }
        val y = when (anchor) {
            Anchor.TOP_LEFT, Anchor.TOP_CENTER, Anchor.TOP_RIGHT -> screen.y + offsetY
            Anchor.CENTER_LEFT, Anchor.CENTER, Anchor.CENTER_RIGHT -> screen.cy - height / 2f + offsetY
            Anchor.BOTTOM_LEFT, Anchor.BOTTOM_CENTER, Anchor.BOTTOM_RIGHT -> screen.bottom - height - offsetY
        }
        return Box(x, y, width, height)
    }
}

/** Stateless renderer for responsive anchor-positioned game HUD widgets. */
object CanvasUiRenderer {
    fun draw(s: Surface, screen: Box, widgets: List<UiWidget>) {
        for (w in widgets) {
            if (!w.visible) continue
            val box = w.resolve(screen)
            when (w.kind) {
                WidgetKind.PANEL -> {
                    s.rect(box, w.bgColor, w.radius)
                    s.rect(box.inset(0.5f), 0x44FFFFFF, w.radius, 1f)
                }
                WidgetKind.LABEL -> {
                    s.text(w.text, box.cx, box.cy, (box.h * 0.42f).coerceIn(11f, 34f), w.fgColor, Weight.MEDIUM, Align.CENTER)
                }
                WidgetKind.BUTTON -> {
                    s.rect(box, w.accentColor, w.radius)
                    s.rect(box.inset(0.5f), 0x55FFFFFF, w.radius, 1.2f)
                    s.text(w.text, box.cx, box.cy, (box.h * 0.36f).coerceIn(12f, 22f), w.fgColor, Weight.BOLD, Align.CENTER)
                }
                WidgetKind.IMAGE -> {
                    w.imageKey?.let { s.image(it, box, Fit.CONTAIN) }
                }
                WidgetKind.PROGRESS_BAR, WidgetKind.HEALTH_BAR -> {
                    s.rect(box, w.bgColor, w.radius)
                    val f = w.value.coerceIn(0f, 1f)
                    val fillColor = if (w.kind == WidgetKind.HEALTH_BAR) {
                        when { f < 0.3f -> 0xFFE53E3E.toInt(); f < 0.6f -> 0xFFECC94B.toInt(); else -> 0xFF48BB78.toInt() }
                    } else w.accentColor
                    if (f > 0f) s.rect(box.copy(w = (box.w * f).coerceAtLeast(w.radius.coerceAtMost(box.w))), fillColor, w.radius)
                    s.rect(box, 0x55FFFFFF, w.radius, 1f)
                    if (w.text.isNotEmpty()) s.text(w.text, box.cx, box.cy, 12f, w.fgColor, Weight.BOLD, Align.CENTER)
                }
                WidgetKind.SLIDER -> {
                    val track = Box(box.x, box.cy - 4f, box.w, 8f)
                    s.rect(track, w.bgColor, 4f)
                    val f = w.value.coerceIn(0f, 1f)
                    if (f > 0f) s.rect(track.copy(w = track.w * f), w.accentColor, 4f)
                    val knob = Box(track.x + track.w * f - 9f, box.cy - 9f, 18f, 18f)
                    s.oval(knob, w.fgColor)
                }
            }
        }
    }
}
