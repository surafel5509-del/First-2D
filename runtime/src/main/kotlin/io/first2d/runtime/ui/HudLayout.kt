package io.first2d.runtime.ui

import io.first2d.engine.*

/** Resolved screen-space rectangle for one widget, in design/view units with a bottom-left origin. */
class HudBox(var entity: Entity? = null, var x: Float = 0f, var y: Float = 0f, var w: Float = 0f, var h: Float = 0f) {
    fun contains(px: Float, py: Float) = px >= x && px <= x + w && py >= y && py <= y + h
    fun set(other: HudBox) { entity = other.entity; x = other.x; y = other.y; w = other.w; h = other.h }
}

/**
 * Anchor and container layout for HUD widgets. Pure geometry so it can be tested and so the
 * renderer and the touch router always agree on where a control is.
 */
object HudLayout {
    const val MARGIN = 16f
    const val PAD = 12f
    const val GAP = 8f
    private const val MAX_DEPTH = 16

    fun compute(scene: Scene, width: Float, height: Float, out: ArrayList<HudBox>) {
        out.clear()
        val entities = scene.entities
        for (i in entities.indices) {
            val e = entities[i]
            val w = e.widget ?: continue
            if (!e.enabled || w.parent != 0) continue
            val box = HudBox(e)
            box.w = w.width
            box.h = w.height
            val ax = e.transform.x
            val ay = e.transform.y
            when (w.anchor) {
                // Widget transforms offset inward from the inset edge, so layouts survive scaling.
                Anchor.TOP_LEFT -> { box.x = MARGIN + ax; box.y = height - MARGIN - box.h - ay }
                Anchor.TOP_RIGHT -> { box.x = width - MARGIN - box.w - ax; box.y = height - MARGIN - box.h - ay }
                Anchor.BOTTOM_LEFT -> { box.x = MARGIN + ax; box.y = MARGIN + ay }
                Anchor.BOTTOM_RIGHT -> { box.x = width - MARGIN - box.w - ax; box.y = MARGIN + ay }
                Anchor.CENTER -> { box.x = (width - box.w) / 2 + ax; box.y = (height - box.h) / 2 + ay }
                Anchor.TOP -> { box.x = (width - box.w) / 2 + ax; box.y = height - MARGIN - box.h - ay }
                Anchor.BOTTOM -> { box.x = (width - box.w) / 2 + ax; box.y = MARGIN + ay }
            }
            out.add(box)
            addChildren(scene, e.id, box, 0, out)
        }
    }

    private fun addChildren(scene: Scene, parent: Int, frame: HudBox, depth: Int, out: ArrayList<HudBox>) {
        if (depth >= MAX_DEPTH) return
        val container = scene.entities.firstOrNull { it.id == parent }?.widget ?: return
        var cursorY = frame.y + frame.h - PAD
        var cursorX = frame.x + PAD
        for (child in scene.entities) {
            val w = child.widget ?: continue
            if (w.parent != parent || !child.enabled) continue
            val box = HudBox(child)
            box.w = minOf(w.width, frame.w - PAD * 2)
            box.h = minOf(w.height, frame.h - PAD * 2)
            when (container.kind) {
                WidgetKind.ROW -> {
                    box.x = cursorX + child.transform.x
                    box.y = frame.y + frame.h - box.h - PAD + child.transform.y
                    cursorX += box.w + GAP
                }
                else -> {
                    box.x = frame.x + PAD + child.transform.x
                    box.y = cursorY - box.h + child.transform.y
                    cursorY -= box.h + GAP
                }
            }
            out.add(box)
            addChildren(scene, child.id, box, depth + 1, out)
        }
    }
}
