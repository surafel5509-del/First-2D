package io.first2d.editor.panels

import io.first2d.editor.Studio
import io.first2d.editor.ui.*
import io.first2d.engine.*
import kotlin.math.*

/**
 * Debug overlay for the scene viewport. Draws the data that actually drives the simulation —
 * collider bounds, sensor volumes, entity ids, velocities and the selected entity's origin — so a
 * designer can see why a body behaves the way it does. Works in edit mode and in Play; in Play the
 * values come from the live session, never from the authoring copy.
 */
class DebugOverlay(private val app: Studio) {
    private val ui get() = app.ui
    var showBodies = true
    var showIds = true
    var showVelocity = true
    var showTiles = true

    /** Called between the scene pass and the overlay batch. */
    fun draw(bounds: Area, toScreen: (Float, Float) -> Pair<Int, Int>, unitsPerPixel: Float) = with(ui) {
        val world = app.player?.session?.world ?: app.doc.world
        val running = app.player
        val ids = ArrayList<Pair<Entity, Pair<Int, Int>>>()
        for (e in world.scene.entities) {
            if (!e.enabled) continue
            val t = e.transform
            val (sx, sy) = toScreen(t.x, t.y)
            if (!bounds.contains(sx, sy)) continue
            val body = e.body
            if (body != null) {
                val w = (body.width / unitsPerPixel).roundToInt()
                val h = (body.height / unitsPerPixel).roundToInt()
                if (showBodies) {
                    // Sensors are a different colour: a trigger must never look solid.
                    val colour = if (body.sensor) 0xf6bf65 else 0x6ee7a8
                    border(sx - w / 2, sy - h / 2, max(2, w), max(2, h), colour, 1)
                    if (body.collider == Collider.CIRCLE) {
                        val r = max(2, min(w, h) / 2)
                        for (i in 0 until 16) {
                            val a1 = i / 16f * 2f * PI.toFloat()
                            val a2 = (i + 1) / 16f * 2f * PI.toFloat()
                            fill(sx + (cos(a1) * r).roundToInt(), sy + (sin(a1) * r).roundToInt(), 1, 1, colour)
                            if (i % 2 == 0) fill(sx + (cos(a2) * r).roundToInt(), sy + (sin(a2) * r).roundToInt(), 1, 1, colour)
                        }
                    }
                }
                if (showVelocity && running != null) {
                    val vx = running.session.velocityX(e.id) / unitsPerPixel
                    val vy = running.session.velocityY(e.id) / unitsPerPixel
                    if (abs(vx) + abs(vy) > .5f) {
                        val steps = max(abs(vx), abs(vy)).roundToInt().coerceIn(1, 400)
                        for (i in 1..steps) {
                            fill((sx + vx * i / steps).roundToInt(), (sy - vy * i / steps).roundToInt(), 1, 1, 0x8ecaff)
                        }
                    }
                }
            }
            val tiles = e.tiles
            if (tiles != null && showTiles && tiles.solid) {
                val size = (tiles.size / unitsPerPixel).roundToInt().coerceAtLeast(2)
                for (row in 0 until tiles.rows) for (col in 0 until tiles.columns) {
                    if (tiles.cells[row * tiles.columns + col] == 0) continue
                    val x = sx + ((col - (tiles.columns - 1) / 2f) * size).roundToInt()
                    val y = sy - ((row - (tiles.rows - 1) / 2f) * size).roundToInt()
                    if (!bounds.contains(x, y)) continue
                    border(x - size / 2, y - size / 2, size, size, 0x3d5673, 1)
                }
            }
            if (showIds) ids.add(e to (sx to sy))
        }
        // Labels last so they are never covered by another entity's box.
        var drawn = 0
        for ((e, at) in ids) {
            if (drawn++ > 220) break
            val label = "${e.id} ${e.name}"
            val width = min(190, 8 + label.length * 6)
            fill(at.first + 5, at.second - 25, width, 13, 0x0b0f17, .78f)
            text(label, at.first + 8, at.second - 18, width - 6,
                if (e === app.doc.primary) 0x8ecaff else 0x9fb0c8, 9)
        }
        val primary = app.doc.primary
        if (primary != null && showBodies) {
            val t = primary.transform
            val (sx, sy) = toScreen(t.x, t.y)
            fill(sx - 5, sy, 11, 1, 0xff6b6b); fill(sx, sy - 5, 1, 11, 0xff6b6b)
            val angle = Math.toRadians(t.rotation.toDouble())
            val rx = (cos(angle) * 26).roundToInt(); val ry = (sin(angle) * 26).roundToInt()
            for (i in 1..8) fill(sx + rx * i / 8, sy - ry * i / 8, 1, 1, 0xff6b6b)
        }
        // HUD readout: what the profiler samples are counts, these are identities.
        if (showIds) {
            text("${world.scene.entities.size} entities · ${if (running == null) "edit" else "live"}",
                bounds.x + 8, bounds.bottom - 12, 260, Ink.MUTED, 9)
        }
    }
}
