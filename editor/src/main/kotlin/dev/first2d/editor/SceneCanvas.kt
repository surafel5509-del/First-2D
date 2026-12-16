package dev.first2d.editor

import dev.first2d.editor.scene.Tool
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.render.*
import dev.first2d.engine.scene.*
import dev.first2d.engine.tile.TILE
import dev.first2d.runtime.*
import kotlin.math.roundToInt

/** [local], an offset from the object's parent pivot, carried up the chain to where it appears on screen. */
private fun Workspace.carried(scene: Scene, obj: GameObject, local: Transform): Transform {
    val preview = viewport.preview
    var result = local
    var cursor = scene.parentOf(obj)
    var guard = 0
    while (cursor != null && guard++ <= MAX_HIERARCHY_DEPTH) {
        val parent = if (cursor.id == preview?.id) preview else cursor
        result = result.parentedBy(parent.pose(0.0))
        cursor = scene.parentOf(cursor)
    }
    return result
}

/** Where [obj] appears right now, following the previewed pose of itself or of an ancestor being dragged. */
internal fun Workspace.displayPose(scene: Scene, obj: GameObject): Transform {
    val preview = viewport.preview
    if (preview == null || preview.id != obj.id && !scene.isDescendant(obj, preview.id)) return scene.worldPose(obj)
    return carried(scene, obj, (if (preview.id == obj.id) preview else obj).pose(0.0))
}

/** The window a scene opens on: the same one the runtime camera starts from. */
internal fun Workspace.startWindow(scene: Scene, player: GameObject?): Box {
    val world = scene.world
    val target = player?.let { scene.worldPose(it).bounds.center } ?: world.bounds.center
    return CameraRig.initial(world.camera, world.bounds, world.follow, target)
}

/** What the blue frame means to an author: where play starts, or the fixed view when the camera never follows. */
internal fun gateTitle(follow: Boolean) = if (follow) "Start" else "View"

internal fun Workspace.canvasPanel(ui: Ui, area: Box) = with(ui) {
    val camera = viewport.camera
    val prefs = studio.prefs
    val row = if (compact) 46f else 52f
    val work = Box(area.x, area.y + row, area.w, area.h - row - 42f)
    s.rect(work, 0xff101115.toInt())
    camera.view = work.inset(if (compact) 10f else 17f)
    val scene = session.scene
    val world = scene.world
    if (camera.region != world.bounds) {
        camera.frame(world.bounds)
        val start = scene.objects.find { it.role == Role.PLAYER && it.visible }
        if (world.follow && start != null && world.bounds != STAGE) {
            val window = startWindow(scene, start)
            val fit = minOf(camera.view.w / window.w, camera.view.h / window.h)
            camera.zoomAt(camera.view.center, (fit / camera.scale * .96f).coerceAtLeast(1f))
            camera.centerOn(window.center)
        }
    }
    val stage = camera.screen(world.bounds)
    val shadowed = world.shadows
    var missing = false
    // Collected while drawing, so the lighting preview needs no second pass over the scene.
    val lights = ArrayList<DynamicLight>()
    val casters = ArrayList<GameObject>()
    s.clipped(work) {
        s.clipped(stage) {
            val visible = camera.visible.intersect(world.bounds)
            renderer.sky(s, camera.screen(visible), scene, visible)
            if (prefs.grid && !painting) drawGrid(s, stage, prefs.spacing * camera.scale)
            val terrain = if (painting) brush.displayed else scene.tiles
            var drawn = false
            for (obj in scene.drawOrder()) {
                if (!drawn && obj.layer != Layer.BACK) {
                    if (!renderer.terrain(s, camera, terrain, painting)) missing = true
                    drawn = true
                }
                val pose = if (painting) obj.transform else displayPose(scene, obj)
                if (!renderer.drawObject(s, camera, obj, at = pose)) missing = true
                if (painting || !obj.visible) continue
                obj.light?.let { light ->
                    lights += DynamicLight(Point(pose.x + light.dx, pose.y + light.dy), light.radius, light.color, light.intensity)
                }
                if (shadowed && obj.role in CasterSet.CASTERS) casters += obj.copy(transform = pose)
            }
            if (!drawn && !renderer.terrain(s, camera, terrain, painting)) missing = true
            if (!painting) {
                for (obj in scene.drawOrder()) {
                    val text = obj.text ?: continue
                    if (obj.visible) renderer.drawText(s, camera, displayPose(scene, obj), text)
                }
                renderer.lighting(s, camera, scene, lights, if (casters.isEmpty()) CasterSet.EMPTY else CasterSet.of(casters))
            }
            if (painting) drawGrid(s, stage, TILE * camera.scale)
        }
        if (!painting) gizmos(s, scene)
        s.rect(stage, 0x50ffffff, stroke = 1f)
        if (!painting) {
            val player = scene.objects.find { it.role == Role.PLAYER && it.visible }
            val window = startWindow(scene, player)
            if (window != world.bounds) {
                val gate = camera.screen(window)
                s.rect(gate.inset(2f), 0xba70dcff.toInt(), stroke = 1.4f)
                if (gate.w > 85f && gate.h > 38f) {
                    val tag = Box(gate.x + 2f, gate.y + 2f, 75f, 21f)
                    s.rect(tag, 0xc011202e.toInt(), 3f)
                    icon("video", tag.copy(w = 24f), 0xff92dfff.toInt(), 14f)
                    s.text(gateTitle(world.follow), tag.x + 25f, tag.cy, 12f, Theme.text, Weight.MEDIUM)
                }
            }
            (viewport.preview ?: session.selected)?.takeIf { it.visible }?.let { selection(s, scene, it) }
        }
    }
    if (painting) controls.hit(work, "Paint terrain", drag = brush::draw, tap = brush::tap)
    else controls.hit(work, drag = viewport::drag, tap = viewport::tap)

    val top = Box(area.x, area.y, area.w, row)
    s.rect(top, 0xff181a1f.toInt())
    if (painting) tileToolbar(ui, top) else transformToolbar(ui, area, top)

    val bottom = Box(area.x, work.bottom, area.w, 42f)
    s.rect(bottom, 0xff181a1f.toInt())
    val zoom = Box(bottom.x + 4f, bottom.y + 1f, 38f, 40f)
    tool(zoom, "minus", "Zoom out", size = 19f) { camera.zoomAt(camera.view.center, .8f) }
    s.text("${(camera.zoom * 100).roundToInt()}%", zoom.right + 28f, zoom.cy, 14f, Theme.text, Weight.MEDIUM, Align.CENTER)
    tool(zoom.translate(94f, 0f), "plus", "Zoom in", size = 19f) { camera.zoomAt(camera.view.center, 1.25f) }
    tool(zoom.translate(135f, 0f), "scan", "Fit scene", size = 19f) { camera.reset() }
    if (painting) {
        val label = when (brush.tool) {
            dev.first2d.editor.scene.BrushTool.PICK -> "Tap a tile to sample it"
            dev.first2d.editor.scene.BrushTool.RECT -> "Drag to fill a rectangle"
            else -> "${brush.tool.title}   ·   ${brush.displayed.count} tiles"
        }
        s.text(label, bottom.right - 16f, bottom.cy, 14f, Theme.accent, Weight.MEDIUM, Align.RIGHT)
    } else {
        val step = minOf(106f, (area.w - 190f) / 3)
        val tab = Box(bottom.x + 186f, bottom.y + 3f, step - 5f, 36f)
        val font = if (step < 92) 13f else 14f
        button(tab, "Logic", "workflow", font = font) { sheet = Sheet.LOGIC }
        button(tab.translate(step, 0f), "World", "earth", font = font) { worldDraft = world; worldTab = WorldTab.LEVEL; sheet = Sheet.WORLD }
        button(tab.translate(2 * step, 0f), "Tiles", "grid-2x2", font = font) { painting = true }
        val message = if (missing) "Missing sprite" else "${world.width} × ${world.height}"
        if (area.w > 625f) s.text(message, bottom.right - 14f, bottom.cy, 14f, if (missing) Theme.danger else Theme.muted, align = Align.RIGHT)
    }
}

private fun Workspace.transformToolbar(ui: Ui, area: Box, top: Box) = with(ui) {
    val prefs = studio.prefs
    val tool = Box(area.x + 6f, top.cy - 20f, 40f, 40f)
    tool(tool, "panel-left", "Toggle hierarchy", color = if (hierarchy) Theme.text else Theme.subtle) {
        hierarchy = !hierarchy; if (hierarchy && w < 920f) inspector = false
    }
    tool(tool.copy(x = area.right - 46f), "panel-right", "Toggle inspector", color = if (inspector) Theme.text else Theme.subtle) {
        inspector = !inspector; if (inspector && w < 920f) hierarchy = false
    }
    val pitch = if (area.w > 540f) 47f else 41f
    val first = tool.copy(x = area.cx - 3f * pitch - 7f)
    for (mode in Tool.entries) {
        tool(first.translate(mode.ordinal * pitch, 0f), mode.icon, mode.title, viewport.tool == mode) { viewport.tool = mode }
    }
    val separator = area.cx + pitch - 3f
    s.line(separator, top.cy - 12f, separator, top.cy + 12f, Theme.border)
    tool(first.translate(4 * pitch + 16f, 0f), "grid-3x3", "Grid", prefs.grid) { prefs.grid = !prefs.grid }
    tool(first.translate(5 * pitch + 16f, 0f), "magnet", "Snap", prefs.snap) { prefs.snap = !prefs.snap }
}

/** Authoring aids above the scene: every light's reach, and the selected object's patrol route and pursuit range. */
private fun Workspace.gizmos(s: Surface, scene: Scene) {
    val camera = viewport.camera
    val selected = viewport.preview ?: session.selected
    for (light in scene.lights) renderer.lightGizmo(s, camera, Point(light.x, light.y), light.radius, 0x4de9c886.toInt())
    for (obj in scene.drawOrder()) {
        if (!obj.visible) continue
        val active = obj.id == selected?.id
        val pose = displayPose(scene, obj)
        obj.light?.let { light ->
            val at = Point(pose.x + light.dx, pose.y + light.dy)
            val tint = if (active) 0xffe9c886.toInt() else 0x4de9c886.toInt()
            renderer.lightGizmo(s, camera, at, light.radius, tint)
            s.rect(camera.screen(at).let { Box(it.x - 2.5f, it.y - 2.5f, 5f, 5f) }, tint, 2.5f)
        }
        if (!active) continue
        obj.chase?.takeIf { obj.parentId == null }?.let { renderer.lightGizmo(s, camera, pose.position, it.radius, 0xccff9c9c.toInt()) }
        obj.patrol?.let { patrol ->
            // A dragged route follows the preview; waypoints stay relative to the authored position.
            val t = (viewport.preview?.takeIf { it.id == obj.id } ?: obj).transform
            val route: List<Point> = patrol.route().map { camera.screen(carried(scene, obj, t.copy(x = t.x + it.x, y = t.y + it.y)).position) }
            for (i in 1 until route.size) s.line(route[i - 1].x, route[i - 1].y, route[i].x, route[i].y, 0xcc78dbff.toInt(), 1.5f)
            s.rect(route[0].let { Box(it.x - 2.5f, it.y - 2.5f, 5f, 5f) }, 0xcc78dbff.toInt(), 2.5f)
            // Right after the start, the route lists the authored waypoints in order.
            for (i in 1..patrol.waypoints.size) s.rect(route[i].let { Box(it.x - 3f, it.y - 3f, 6f, 6f) }, Theme.accent, 1.5f)
        }
    }
}

private fun Workspace.selection(s: Surface, scene: Scene, obj: GameObject) {
    val camera = viewport.camera
    val pose = displayPose(scene, obj)
    val bounds = camera.screen(pose.bounds).inset(-3f)
    val parent = scene.parentOf(obj)?.let { displayPose(scene, it).position }
    if (parent != null) {
        val from = camera.screen(parent)
        val to = camera.screen(pose.position)
        s.line(from.x, from.y, to.x, to.y, 0x9978dbff.toInt(), 1.5f)
    }
    if (obj.components.travels) {
        val other = camera.screen(carried(scene, obj, obj.pose(obj.components.periodMs / 2000.0)).bounds)
        s.line(bounds.cx, bounds.cy, other.cx, other.cy, 0xcc78dbff.toInt(), 2f)
        s.rect(other, 0xcc78dbff.toInt(), 4f, 1.5f)
    }
    s.save()
    s.rotate(pose.rotation, bounds.cx, bounds.cy)
    s.rect(bounds, 0x70000000, stroke = 3f)
    s.rect(bounds, Theme.accent, stroke = 1.5f)
    for (x in listOf(bounds.x, bounds.right)) for (y in listOf(bounds.y, bounds.bottom)) {
        val handle = Box(x - 3f, y - 3f, 6f, 6f)
        s.rect(handle.inset(-1f), Theme.dark, 1f)
        s.rect(handle, Theme.accent, 1f)
    }
    s.restore()
}

private fun drawGrid(s: Surface, stage: Box, pixels: Float) {
    var pitch = pixels
    while (pitch < 9f) pitch *= 2f
    var x = stage.x + pitch
    while (x < stage.right) { s.line(x, stage.y, x, stage.bottom, 0x28ffffff, .85f); x += pitch }
    var y = stage.y + pitch
    while (y < stage.bottom) { s.line(stage.x, y, stage.right, y, 0x28ffffff, .85f); y += pitch }
}
