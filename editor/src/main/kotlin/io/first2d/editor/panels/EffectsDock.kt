package io.first2d.editor.panels

import io.first2d.editor.*
import io.first2d.editor.ui.*
import io.first2d.engine.*

/**
 * The Effects tab: the particle library, as cards that write a whole emitter at once.
 *
 * This exists because the inspector edits one field at a time, which is the wrong shape for the
 * common task ("I want a fire on this torch"). A preset writes every field, so the result is a
 * complete effect rather than a set of numbers a designer still has to discover.
 */
internal fun Browser.effects(a: Area) = with(app.ui) {
    val selection = app.doc.primary ?: app.doc.scene.entities.lastOrNull { it.emitter != null }
    val target = selection?.takeIf { it.emitter != null }

    text("Particle library", a.x + 18, a.y + 21, 200, Ink.TEXT, 13, true)
    if (target != null) {
        text("Applying to ${target.name}", a.x + 18, a.y + 39, a.w - 40, Ink.MUTED, 12)
    } else {
        text("Select an emitter, or add one from the Create panel", a.x + 18, a.y + 39,
            a.w - 40, Ink.MUTED, 12)
    }

    val cardW = if (a.w > 720) 156 else 132
    val cardH = 74
    val columns = ((a.w - 36) / (cardW + 10)).coerceAtLeast(1)
    val top = a.y + 58
    val rows = ((a.h - 66) / (cardH + 10)).coerceAtLeast(1)

    for ((index, preset) in ParticlePresets.all.withIndex()) {
        val column = index % columns
        val row = index / columns
        if (row >= rows) break
        val x = a.x + 18 + column * (cardW + 10)
        val y = top + row * (cardH + 10)
        val active = target?.emitter?.let { preset.matches(it) } == true
        card(x, y, cardW, cardH, if (active) Ink.SELECT else Ink.CARD)
        border(x, y, cardW, cardH, if (active) Ink.BLUE else Ink.EDGE)
        // A small swatch of the preset's own colours, so the library reads at a glance.
        val f = preset.name.lowercase()
        val swatch = when {
            f.contains("fire") -> 0xff9a3c
            f.contains("smoke") -> 0x9aa4b2
            f.contains("spark") -> 0xffd166
            f.contains("explosion") -> 0xff6b6b
            f.contains("magic") -> 0xb48cff
            f.contains("confetti") -> 0x4dd4ac
            else -> 0x5aa9ff
        }
        fill(x + 12, y + cardH - 26, cardW - 24, 3, swatch, .9f)
        text(preset.name, x + 12, y + 20, cardW - 24, Ink.TEXT, 13, true)
        text(if (active) "Active" else "Apply", x + 12, y + 38, cardW - 24,
            if (active) Ink.BLUE else Ink.MUTED, 12)
        if (hit(x, y, cardW, cardH)) later {
            val em = target?.emitter
            if (em == null) {
                app.report("Select an emitter first, or add one from Create")
            } else {
                app.doc.edit { preset.apply(em) }
                app.report("${preset.name} applied to ${target.name}")
            }
        }
    }
}
