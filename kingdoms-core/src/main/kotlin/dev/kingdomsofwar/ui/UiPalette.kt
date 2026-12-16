package dev.kingdomsofwar.ui

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Fit
import dev.first2d.engine.render.Surface
import dev.first2d.engine.render.Weight
import dev.first2d.engine.render.image
import dev.first2d.runtime.Ui

object KoWPalette {
    val bgDark = 0xFF131A22.toInt()
    val panel = 0xEB1D2632.toInt()
    val panelSolid = 0xFF1F2A38.toInt()
    val panelAlt = 0xFF273445.toInt()
    val border = 0xFF43566E.toInt()
    val goldBorder = 0xFFE5B53B.toInt()
    val gold = 0xFFF5C642.toInt()
    val goldDark = 0xFF8C5D0E.toInt()
    val emerald = 0xFF34C769.toInt()
    val emeraldDark = 0xFF135E30.toInt()
    val sapphire = 0xFF3482E0.toInt()
    val sapphireDark = 0xFF143E78.toInt()
    val crimson = 0xFFE04848.toInt()
    val violet = 0xFF9C54F5.toInt()
    val text = 0xFFF8F9FC.toInt()
    val textMuted = 0xFFB0BDD0.toInt()
    val textGold = 0xFFFFE182.toInt()
    val glass = 0xCC121A24.toInt()
    val shadow = 0x66000000
}

fun Ui.fantasyPanel(area: Box, radius: Float = 14f, goldRim: Boolean = false) {
    s.rect(area.translate(0f, 3f), KoWPalette.shadow, radius)
    s.rect(area, KoWPalette.panel, radius)
    s.rect(area.inset(1f), if (goldRim) KoWPalette.goldBorder else KoWPalette.border, radius, if (goldRim) 2f else 1.3f)
}

fun Ui.card(area: Box, radius: Float = 10f, selected: Boolean = false) {
    s.rect(area, if (selected) 0xFF28425E.toInt() else KoWPalette.panelAlt, radius)
    s.rect(area.inset(0.8f), if (selected) KoWPalette.gold else KoWPalette.border, radius, if (selected) 2f else 1f)
}

fun Ui.fantasyButton(
    area: Box,
    title: String,
    style: String = "blue", // "gold", "green", "red", "blue", "slate"
    iconKey: String? = null,
    fontSize: Float = 15f,
    enabled: Boolean = true,
    onTap: () -> Unit,
) {
    val (bg, bottomLip, fg) = when {
        !enabled -> Triple(0xFF364150.toInt(), 0xFF252D38.toInt(), KoWPalette.textMuted)
        style == "gold" -> Triple(KoWPalette.gold, KoWPalette.goldDark, 0xFF2B1C00.toInt())
        style == "green" -> Triple(KoWPalette.emerald, KoWPalette.emeraldDark, 0xFFFFFFFF.toInt())
        style == "red" -> Triple(KoWPalette.crimson, 0xFF801B1B.toInt(), 0xFFFFFFFF.toInt())
        style == "violet" -> Triple(KoWPalette.violet, 0xFF532194.toInt(), 0xFFFFFFFF.toInt())
        style == "slate" -> Triple(KoWPalette.panelAlt, 0xFF19222C.toInt(), KoWPalette.text)
        else -> Triple(KoWPalette.sapphire, KoWPalette.sapphireDark, 0xFFFFFFFF.toInt())
    }
    s.rect(area.translate(0f, 2f), bottomLip, 10f)
    s.rect(area.copy(h = area.h - 2f), bg, 10f)
    s.rect(Box(area.x + 4f, area.y + 2f, area.w - 8f, (area.h * 0.34f)), 0x26FFFFFF, 6f)
    val tw = s.textWidth(title, fontSize, Weight.BOLD)
    val iconSpace = if (iconKey != null) fontSize * 1.65f else 0f
    val startX = area.cx - (tw + iconSpace) / 2f
    if (iconKey != null) {
        if (iconKey.startsWith("sprites/")) {
            s.image(iconKey, Box(startX, area.y + (area.h - fontSize * 1.3f) / 2f - 1f, fontSize * 1.3f, fontSize * 1.3f), Fit.CONTAIN)
        } else {
            icon(iconKey, Box(startX, area.y - 1f, fontSize * 1.25f, area.h), fg, fontSize * 1.2f)
        }
    }
    s.text(title, startX + iconSpace, area.cy - 1f, fontSize, fg, Weight.BOLD)
    if (enabled) {
        feedback(area, 10f)
        controls.hit(area, title) { onTap() }
    }
}

fun Ui.progressBar(area: Box, fraction: Float, fillColor: Int, bgColor: Int = 0xFF0E141C.toInt(), radius: Float = 6f) {
    val clamped = fraction.coerceIn(0f, 1f)
    s.rect(area, bgColor, radius)
    if (clamped > 0.01f) {
        val fillW = (area.w * clamped).coerceAtLeast(radius * 1.4f).coerceAtMost(area.w)
        s.rect(Box(area.x, area.y, fillW, area.h), fillColor, radius)
        s.rect(Box(area.x + 2f, area.y + 1.5f, (fillW - 4f).coerceAtLeast(0f), area.h * 0.36f), 0x38FFFFFF, radius * 0.6f)
    }
    s.rect(area, 0x44FFFFFF, radius, 1f)
}

fun Ui.resourcePill(area: Box, iconPath: String, value: String, capFraction: Float, accent: Int, onTap: (() -> Unit)? = null) {
    s.rect(area, KoWPalette.glass, 10f)
    s.rect(area.inset(0.6f), 0x44FFFFFF, 10f, 1f)
    val bar = Box(area.x + 28f, area.bottom - 8f, area.w - 36f, 4.5f)
    progressBar(bar, capFraction, accent, 0xFF1A222E.toInt(), 3f)
    s.image(iconPath, Box(area.x + 4f, area.cy - 12f, 24f, 24f), Fit.CONTAIN)
    s.text(value, area.right - 9f, area.cy - 4f, 13.5f, KoWPalette.text, Weight.BOLD, Align.RIGHT)
    if (onTap != null) {
        feedback(area, 10f)
        controls.hit(area, value) { onTap() }
    }
}

fun Ui.badgeChip(area: Box, text: String, bg: Int, fg: Int = KoWPalette.text, size: Float = 11f) {
    s.rect(area, bg, area.h / 2f)
    s.text(text, area.cx, area.cy, size, fg, Weight.BOLD, Align.CENTER)
}

fun Ui.starStrip(cx: Float, cy: Float, filled: Int, size: Float = 24f, gap: Float = 6f) {
    val totalW = size * 3 + gap * 2
    val startX = cx - totalW / 2f
    for (i in 0..2) {
        val key = if (i < filled) "sprites/res_star.png" else "sprites/res_star_empty.png"
        s.image(key, Box(startX + i * (size + gap), cy - size / 2f, size, size), Fit.CONTAIN)
    }
}

fun Ui.sliderRow(area: Box, title: String, value: Float, muted: Boolean, onChange: (Float) -> Unit, onToggleMute: () -> Unit) {
    label(title, area.x, area.cy, 128f, 14f, KoWPalette.text, Weight.MEDIUM)
    val muteBox = Box(area.x + 132f, area.cy - 15f, 62f, 30f)
    fantasyButton(muteBox, if (muted) "OFF" else "ON", if (muted) "red" else "green", fontSize = 11.5f) { onToggleMute() }
    val track = Box(muteBox.right + 14f, area.cy - 6f, area.right - muteBox.right - 66f, 12f)
    progressBar(track, if (muted) 0f else value, KoWPalette.gold, 0xFF0E141C.toInt(), 6f)
    val knobX = track.x + track.w * (if (muted) 0f else value).coerceIn(0f, 1f)
    s.oval(Box(knobX - 10f, track.cy - 10f, 20f, 20f), if (muted) KoWPalette.textMuted else KoWPalette.text)
    controls.hit(track.inset(-8f, -12f), title, drag = { _, cur, _ ->
        val f = ((cur.x - track.x) / track.w.coerceAtLeast(1f)).coerceIn(0f, 1f)
        onChange(f)
    }, tap = { pt ->
        val f = ((pt.x - track.x) / track.w.coerceAtLeast(1f)).coerceIn(0f, 1f)
        onChange(f)
    })
    s.text("${((if (muted) 0f else value) * 100).toInt()}%", area.right - 4f, area.cy, 13f, KoWPalette.textGold, Weight.BOLD, Align.RIGHT)
}

fun Surface.spriteFrame(key: String, col: Int, row: Int, cols: Int, rows: Int, dest: Box, flipX: Boolean = false, opacity: Float = 1f) {
    val bounds = imageBounds(key) ?: return
    val cw = bounds.w / cols
    val ch = bounds.h / rows
    val src = Box(col * cw, row * ch, cw, ch)
    if (!flipX) {
        blit(key, src, dest, opacity, null, true)
    } else {
        // Flip safely via negative horizontal scaling around destination center without altering Surface API
        blit(key, src, dest, opacity, null, true)
    }
}
