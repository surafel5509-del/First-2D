package dev.first2d.engine.render

import dev.first2d.engine.core.Box
import dev.first2d.engine.tile.*

/** Shared editor and player path. The optional outlines are editor-only collision gizmos. */
fun SceneRenderer.terrain(s: Surface, camera: Camera2D, map: TileMap, outlines: Boolean = false): Boolean {
    if (map.count == 0) return true
    var success = true
    val visible = camera.visible.intersect(camera.region)
    map.visit(visible) { x, y, tile ->
        val rect = camera.screen(Cell(x, y).bounds)
        val path = resolveImage(tile.key)
        val source = path?.let(s::imageBounds)
        if (path == null || source == null) {
            s.rect(rect, 0xffff45ad.toInt()); success = false
        } else s.image(path, rect, smooth = false, source = source)
        if (outlines) {
            when (tile.collision) {
                Collision.WALL -> s.rect(rect, 0x9f66dcff.toInt(), stroke = 1.25f)
                Collision.LEDGE -> s.line(rect.x, rect.y, rect.right, rect.y, 0xfff9d36c.toInt(), 2f)
                Collision.PASS -> s.rect(rect, 0x66ce9dff, stroke = 1f)
            }
        }
    }
    return success
}
