package dev.first2d.runtime

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import kotlin.math.min

/** Stateless controls shared by the hub and editor. Sizes are in logical display units. */
class Ui(val s: Surface, val screen: Box, val controls: Controls) {
    val w = screen.w
    val h = screen.h
    val compact = h < 525f
    val margin = (w * 0.036f).coerceIn(24f, 52f)
    val bar = if (compact) 56f else 70f
    val gap = if (compact) 14f else 20f
    val content = Box(margin, bar + gap, w - 2 * margin, h - bar - 2 * gap)

    fun icon(key: String, area: Box, color: Int = Theme.text, size: Float = 22f) {
        s.image("icons/$key.png", area.centered(size), tint = color)
    }

    fun label(value: String, left: Float, cy: Float, width: Float, size: Float = 16f, color: Int = Theme.text,
              weight: Weight = Weight.NORMAL) {
        if (width <= 0) return
        var text = value
        if (s.textWidth(text, size, weight) > width) {
            var end = value.length
            while (end > 0 && s.textWidth(value.take(end) + "…", size, weight) > width) end--
            text = value.take(end) + "…"
        }
        s.text(text, left, cy, size, color, weight)
    }

    fun feedback(area: Box, radius: Float = 8f) {
        if (controls.pressed(area)) s.rect(area, 0x24ffffff, radius)
        else if (controls.hover?.let { it in area } == true) s.rect(area, 0x0dffffff, radius)
    }

    fun tool(area: Box, key: String, title: String, selected: Boolean = false, color: Int = Theme.muted,
             size: Float = 22f, onTap: () -> Unit) {
        if (selected) s.rect(area, Theme.active, 8f)
        icon(key, area, if (selected) Theme.accent else color, size)
        feedback(area)
        controls.hit(area, title) { onTap() }
    }

    fun button(area: Box, title: String, key: String? = null, primary: Boolean = false,
               danger: Boolean = false, font: Float = 16f, onTap: () -> Unit) {
        val bg = when { danger -> Theme.danger; primary -> Theme.accent; else -> Theme.elevated }
        val fg = if (primary || danger) Theme.dark else Theme.text
        s.rect(area, bg, 9f)
        if (!primary && !danger) s.rect(area.inset(.5f), 0x18ffffff, 9f, 1f)
        val width = s.textWidth(title, font, Weight.MEDIUM)
        val icon = if (key == null) 0f else font * 1.85f
        val x = area.cx - (width + icon) / 2
        if (key != null) icon(key, Box(x, area.y, font * 1.3f, area.h), fg, font * 1.3f)
        s.text(title, x + icon, area.cy, font, fg, Weight.MEDIUM)
        feedback(area)
        controls.hit(area, title) { onTap() }
    }

    fun panel(area: Box, radius: Float = 14f) {
        s.rect(area, Theme.panel, radius)
        s.rect(area.inset(.5f), Theme.border, radius, 1f)
    }

    fun modal(title: String, width: Float, height: Float, dismiss: () -> Unit): Box {
        controls.clear()
        controls.hit(screen) { dismiss() }
        s.rect(screen, 0xa008090d.toInt())
        val area = screen.centered(min(w - 36f, width), min(h - 22f, height))
        panel(area, 18f)
        controls.hit(area)
        label(title, area.x + 24f, area.y + 32f, area.w - 90, 22f, weight = Weight.BOLD)
        tool(Box(area.right - 56f, area.y + 10f, 44f, 44f), "x", "Close", onTap = dismiss)
        return area
    }

    fun scrollable(area: Box, state: Scroll, total: Float, draw: (top: Float) -> Unit) {
        state.limit = total - area.h
        controls.scroll = state
        controls.clip = area
        controls.hit(area)
        s.clipped(area) { draw(area.y - state.offset) }
        controls.scroll = null
        controls.clip = null
        if (state.limit > 0) {
            val size = (area.h * area.h / total).coerceAtLeast(16f)
            val top = area.y + (area.h - size) * state.offset / state.limit
            s.rect(Box(area.right - 4f, top, 3f, size), 0x669fa3af, 2f)
        }
    }
}
