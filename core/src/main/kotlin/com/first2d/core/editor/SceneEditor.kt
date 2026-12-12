package com.first2d.core.editor

import com.first2d.core.model.Component
import com.first2d.core.model.GameObject
import com.first2d.core.model.Ids
import com.first2d.core.model.Rect2
import com.first2d.core.model.Scene
import com.first2d.core.model.Transform2D
import com.first2d.core.model.Vec2
import com.first2d.core.model.collectible
import com.first2d.core.model.platformer
import com.first2d.core.model.without
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Editor commands that change scenes.
 *
 * The editor UI never mutates a scene directly: it builds a [SceneEdit] and
 * applies it. Keeping edits as data gives three things for free — undo/redo
 * history, an auditable console log, and unit-testable editing rules without a
 * UI toolkit.
 */
sealed interface SceneEdit {
    data class MoveObject(val objectId: String, val dx: Float, val dy: Float) : SceneEdit
    data class SetTransform(val objectId: String, val transform: Transform2D) : SceneEdit
    data class RenameObject(val objectId: String, val name: String) : SceneEdit
    data class DeleteObject(val objectId: String) : SceneEdit
    data class DuplicateObject(val objectId: String) : SceneEdit
    data class AddObject(val obj: GameObject) : SceneEdit
    data class AddComponent(val objectId: String, val component: Component) : SceneEdit
    data class RemoveComponent(val objectId: String, val type: String) : SceneEdit
    /** Puts the object on top of the draw stack without changing its order in code. */
    data class BringForward(val objectId: String) : SceneEdit
    data class SendBackward(val objectId: String) : SceneEdit
    data class SetLayer(val objectId: String, val layer: Int) : SceneEdit
    data class SetVisible(val objectId: String, val visible: Boolean) : SceneEdit
    data class SetLocked(val objectId: String, val locked: Boolean) : SceneEdit
    data class RenameScene(val name: String) : SceneEdit
    data class ResizeScene(val width: Int, val height: Int) : SceneEdit
    data class SetSky(val top: String, val bottom: String) : SceneEdit
    data class NudgeAll(val dx: Float, val dy: Float) : SceneEdit
    /** Duplicates every listed object; used by multi-selection copy/paste. */
    data class DuplicateMany(val objectIds: List<String>, val dx: Float = 64f, val dy: Float = 64f) : SceneEdit
    data class DeleteMany(val objectIds: List<String>) : SceneEdit
    /** Moves objects as a group, preserving their relative offsets. */
    data class MoveMany(val objectIds: List<String>, val dx: Float, val dy: Float) : SceneEdit
    /** Replaces all objects; used by generators and align operations. */
    data class SetObjects(val objects: List<GameObject>, val label: String? = null) : SceneEdit
    /** Scene camera settings (follow, deadzone, look-ahead). */
    data class SetCamera(val camera: com.first2d.core.model.SceneCamera) : SceneEdit
    data class SetMusic(val assetId: String?) : SceneEdit
}

/**
 * Result of applying an edit: the new scene plus an optional log line.
 *
 * Returning a new scene (instead of mutating) makes undo a matter of keeping the
 * previous value and keeps Compose recomposition predictable.
 */
data class EditResult(val scene: Scene, val message: String? = null, val changed: Boolean = true) {

    companion object {
        fun unchanged(scene: Scene, message: String? = null) = EditResult(scene, message, changed = false)
    }
}

/**
 * Pure scene editing engine.
 *
 * Every operation can be performed from a button, a drag gesture, an inspector
 * field or a future visual-script node; all of them funnel through here. Object
 * ids are stable, so edits remain safe while the user has an object selected.
 */
class SceneEditor(val scene: Scene) {

    /** Additional spacing added by grid snapping, in world units. */
    var gridSize: Int = 64
    var gridVisible: Boolean = true
    var snappingEnabled: Boolean = true

    fun snap(value: Float): Float {
        if (!snappingEnabled || gridSize <= 0) return value
        return Math.round(value / gridSize) * gridSize.toFloat()
    }

    fun snapPoint(point: Vec2): Vec2 = Vec2(snap(point.x), snap(point.y))

    /** Object under [worldPoint] on the highest layer, respecting lock state. */
    fun hitTest(worldPoint: Vec2): GameObject? = scene.objects
        .filter { it.visible && !it.locked }
        .sortedWith(compareByDescending<GameObject> { it.layer })
        .firstOrNull { it.transform.containsWorld(worldPoint) }

    /** All objects fully inside [worldRect], used by future marquee selection. */
    fun objectsIn(worldRect: Rect2): List<GameObject> = scene.objects.filter { obj ->
        val r = obj.transform.rect()
        r.left >= worldRect.left && r.right <= worldRect.right &&
            r.top >= worldRect.top && r.bottom <= worldRect.bottom
    }

    fun apply(edit: SceneEdit): EditResult = when (edit) {
        is SceneEdit.MoveObject -> move(edit.objectId, edit.dx, edit.dy)
        is SceneEdit.SetTransform -> setTransform(edit.objectId, edit.transform)
        is SceneEdit.RenameObject -> updateObject(edit.objectId, "Renamed object") {
            it.copy(name = edit.name.trim().ifBlank { it.name })
        }
        is SceneEdit.DeleteObject -> delete(edit.objectId)
        is SceneEdit.DuplicateObject -> duplicate(edit.objectId)
        is SceneEdit.AddObject -> EditResult(
            scene.copy(objects = scene.objects + edit.obj),
            "Added '${edit.obj.name}'",
        )
        is SceneEdit.AddComponent -> addComponent(edit.objectId, edit.component)
        is SceneEdit.RemoveComponent -> updateObject(edit.objectId, "Removed ${edit.type}") {
            it.copy(components = it.components.without(edit.type))
        }
        is SceneEdit.BringForward -> reorder(edit.objectId, +1)
        is SceneEdit.SendBackward -> reorder(edit.objectId, -1)
        is SceneEdit.SetLayer -> updateObject(edit.objectId, "Layer set to ${edit.layer}") {
            it.copy(layer = edit.layer.coerceIn(0, 99))
        }
        is SceneEdit.SetVisible -> updateObject(edit.objectId, null) { it.copy(visible = edit.visible) }
        is SceneEdit.SetLocked -> updateObject(edit.objectId, null) { it.copy(locked = edit.locked) }
        is SceneEdit.RenameScene -> EditResult(
            scene.copy(name = edit.name.trim().ifBlank { scene.name }),
            "Scene renamed",
        )
        is SceneEdit.ResizeScene -> EditResult(
            scene.copy(width = edit.width.coerceIn(320, 16_000), height = edit.height.coerceIn(180, 16_000)),
            "World size ${edit.width} x ${edit.height}",
        )
        is SceneEdit.SetSky -> EditResult(scene.copy(skyTop = edit.top, skyBottom = edit.bottom), "Sky updated")
        is SceneEdit.DuplicateMany -> duplicateMany(edit.objectIds, edit.dx, edit.dy)
        is SceneEdit.DeleteMany -> deleteMany(edit.objectIds)
        is SceneEdit.MoveMany -> moveMany(edit.objectIds, edit.dx, edit.dy)
        is SceneEdit.SetObjects -> EditResult(
            scene.copy(objects = edit.objects),
            edit.label ?: "Objects updated",
        )
        is SceneEdit.SetCamera -> EditResult(scene.copy(camera = edit.camera), "Camera updated")
        is SceneEdit.SetMusic -> EditResult(
            scene.copy(musicAssetId = edit.assetId),
            if (edit.assetId == null) "Scene music cleared" else "Scene music set",
        )
        is SceneEdit.NudgeAll -> {
            if (edit.dx == 0f && edit.dy == 0f) {
                EditResult.unchanged(scene)
            } else {
                EditResult(
                    scene.copy(objects = scene.objects.map { it.withTransform { t -> t.movedBy(edit.dx, edit.dy) } }),
                    "Moved all objects",
                )
            }
        }
    }

    private fun duplicateMany(ids: List<String>, dx: Float, dy: Float): EditResult {
        val originals = scene.objects.filter { it.id in ids }
        if (originals.isEmpty()) return EditResult.unchanged(scene, "Nothing selected")
        val copies = originals.map { obj ->
            obj.copy(
                id = Ids.objectId(),
                name = uniqueName(obj.name),
                transform = obj.transform.movedBy(dx, dy),
                layer = scene.nextLayer(),
                components = obj.components.filterNot { it is Component.PlatformerController },
            )
        }
        return EditResult(
            scene.copy(objects = scene.objects + copies),
            "Duplicated ${copies.size} object${if (copies.size == 1) "" else "s"}",
        )
    }

    private fun deleteMany(ids: List<String>): EditResult {
        val removable = scene.objects.filter { it.id in ids && !it.locked }
        if (removable.isEmpty()) return EditResult.unchanged(scene, "Nothing deletable selected")
        val removableIds = removable.map { it.id }.toSet()
        return EditResult(
            scene.copy(objects = scene.objects.filterNot { it.id in removableIds }),
            "Deleted ${removable.size} object${if (removable.size == 1) "" else "s"}",
        )
    }

    private fun moveMany(ids: List<String>, dx: Float, dy: Float): EditResult {
        if (dx == 0f && dy == 0f) return EditResult.unchanged(scene)
        val movableIds = scene.objects.filter { it.id in ids && !it.locked }.map { it.id }.toSet()
        if (movableIds.isEmpty()) return EditResult.unchanged(scene, "Selection is locked")
        return EditResult(
            scene.copy(
                objects = scene.objects.map { obj ->
                    if (obj.id in movableIds) obj.withTransform { it.movedBy(dx, dy) } else obj
                },
            ),
        )
    }

    // ------------------------------------------------------------------
    // Bulk tools (align, distribute, tile, generator)
    // ------------------------------------------------------------------

    /** Aligns objects on the x (left/center/right) or y axis. */
    fun align(ids: List<String>, edge: AlignEdge): EditResult {
        val targets = scene.objects.filter { it.id in ids }
        if (targets.size < 2) return EditResult.unchanged(scene, "Select at least two objects")
        val rects = targets.map { it.transform.rect() }
        val minLeft = rects.minOf { it.left }
        val maxRight = rects.maxOf { it.right }
        val minTop = rects.minOf { it.top }
        val maxBottom = rects.maxOf { it.bottom }
        val centerX = (minLeft + maxRight) / 2f
        val centerY = (minTop + maxBottom) / 2f
        val ids = targets.map { it.id }.toSet()
        val updated = scene.objects.map { obj ->
            if (obj.id !in ids) return@map obj
            val rect = obj.transform.rect()
            when (edge) {
                AlignEdge.Left -> obj.withTransform { it.movedBy(minLeft - rect.left, 0f) }
                AlignEdge.Right -> obj.withTransform { it.movedBy(maxRight - rect.right, 0f) }
                AlignEdge.CenterX -> obj.withTransform { it.movedBy(centerX - rect.centerX, 0f) }
                AlignEdge.Top -> obj.withTransform { it.movedBy(0f, minTop - rect.top) }
                AlignEdge.Bottom -> obj.withTransform { it.movedBy(0f, maxBottom - rect.bottom) }
                AlignEdge.CenterY -> obj.withTransform { it.movedBy(0f, centerY - rect.centerY) }
            }
        }
        return EditResult(scene.copy(objects = updated), "Aligned ${targets.size} objects")
    }

    /** Spaces three or more objects evenly between the extremes on an axis. */
    fun distribute(ids: List<String>, horizontal: Boolean): EditResult {
        val targets = scene.objects.filter { it.id in ids }
        if (targets.size < 3) return EditResult.unchanged(scene, "Select at least three objects")
        val sorted = targets.sortedBy {
            if (horizontal) it.transform.rect().centerX else it.transform.rect().centerY
        }
        val first = sorted.first().transform.rect()
        val last = sorted.last().transform.rect()
        val start = if (horizontal) first.centerX else first.centerY
        val end = if (horizontal) last.centerX else last.centerY
        val step = (end - start) / (sorted.size - 1)
        val moves = HashMap<String, Float>()
        sorted.forEachIndexed { index, obj ->
            val current = if (horizontal) obj.transform.rect().centerX else obj.transform.rect().centerY
            moves[obj.id] = start + step * index - current
        }
        val updated = scene.objects.map { obj ->
            val delta = moves[obj.id] ?: return@map obj
            if (horizontal) obj.withTransform { it.movedBy(delta, 0f) } else obj.withTransform { it.movedBy(0f, delta) }
        }
        return EditResult(scene.copy(objects = updated), "Distributed ${targets.size} objects")
    }

    /** Repeats a template across a grid; used by the tile/generator tool. */
    fun generate(
        template: ObjectTemplate,
        origin: Vec2,
        columns: Int,
        rows: Int,
        spacingX: Float,
        spacingY: Float,
    ): EditResult {
        val colCount = columns.coerceIn(1, 64)
        val rowCount = rows.coerceIn(1, 64)
        val created = ArrayList<GameObject>(colCount * rowCount)
        for (row in 0 until rowCount) {
            for (col in 0 until colCount) {
                val point = Vec2(origin.x + col * spacingX, origin.y + row * spacingY)
                val base = template.create(point)
                created += base.copy(name = uniqueNameFor("${base.name} ${row + 1}-${col + 1}"))
            }
        }
        return EditResult(
            scene.copy(objects = scene.objects + created),
            "Generated ${created.size} objects",
        )
    }

    /**
     * Paints a tile grid: objects whose world rectangles cover cells of a
     * `cellWidth` x `cellHeight` grid inside [bounds]. This is the "level
     * brush": drag over a region, get real colliders and sprites.
     */
    fun paintGrid(
        template: ObjectTemplate,
        bounds: Rect2,
        cellWidth: Float,
        cellHeight: Float,
        erase: Boolean,
    ): EditResult {
        val cellW = cellWidth.coerceIn(8f, 1024f)
        val cellH = cellHeight.coerceIn(8f, 1024f)
        val left = min(bounds.left, bounds.right)
        val right = max(bounds.left, bounds.right)
        val top = min(bounds.top, bounds.bottom)
        val bottom = max(bounds.top, bounds.bottom)
        val startCol = floor(left / cellW).toInt()
        val endCol = floor(right / cellW).toInt()
        val startRow = floor(top / cellH).toInt()
        val endRow = floor(bottom / cellH).toInt()

        val created = ArrayList<GameObject>()
        var removed = 0
        val remaining = if (erase) {
            scene.objects.filterNot { obj ->
                // Cells are inclusive on both edges (a 1-cell drag paints one
                // cell), so erasing uses the same inclusive overlap test.
                val rect = obj.transform.rect()
                val overlaps = obj.name.startsWith("Tile ") &&
                    rect.right >= left && rect.left <= right && rect.bottom >= top && rect.top <= bottom
                if (overlaps) removed++
                overlaps
            }
        } else {
            scene.objects
        }

        if (!erase) {
            var col = startCol
            while (col <= endCol) {
                var row = startRow
                while (row <= endRow) {
                    val cx = col * cellW + cellW / 2f
                    val cy = row * cellH + cellH / 2f
                    val occupied = remaining.any { it.transform.rect().contains(Vec2(cx, cy)) }
                    if (!occupied) {
                        val base = template.create(Vec2(cx, cy))
                        created += base.copy(
                            name = uniqueNameFor("Tile ${row}-${col}"),
                            transform = base.transform.copy(width = cellW, height = cellH),
                        )
                    }
                    row++
                }
                col++
            }
        }

        return when {
            erase && removed == 0 -> EditResult.unchanged(scene, "No tiles to erase")
            !erase && created.isEmpty() -> EditResult.unchanged(scene, "No free cells to paint")
            erase -> EditResult(
                scene.copy(objects = remaining),
                "Erased $removed tiles",
            )
            else -> EditResult(
                scene.copy(objects = remaining + created),
                "Painted ${created.size} tiles",
            )
        }
    }

    private fun move(objectId: String, dx: Float, dy: Float): EditResult {
        val obj = scene.objectById(objectId)
            ?: return EditResult.unchanged(scene, "Object not found")
        if (obj.locked) return EditResult.unchanged(scene, "'${obj.name}' is locked")
        if (dx == 0f && dy == 0f) return EditResult.unchanged(scene)
        val moved = obj.withTransform { it.movedBy(dx, dy) }
        return EditResult(scene.copy(objects = scene.objects.mapping(objectId, moved)))
    }

    private fun setTransform(objectId: String, transform: Transform2D): EditResult {
        val obj = scene.objectById(objectId) ?: return EditResult.unchanged(scene, "Object not found")
        val safe = transform.copy(
            width = transform.width.coerceAtLeast(1f),
            height = transform.height.coerceAtLeast(1f),
            scaleX = transform.scaleX.coerceIn(0.01f, 100f),
            scaleY = transform.scaleY.coerceIn(0.01f, 100f),
        )
        return EditResult(scene.copy(objects = scene.objects.mapping(objectId, obj.copy(transform = safe))))
    }

    fun delete(objectId: String): EditResult {
        val obj = scene.objectById(objectId) ?: return EditResult.unchanged(scene, "Object not found")
        if (obj.locked) return EditResult.unchanged(scene, "'${obj.name}' is locked")
        return EditResult(
            scene.copy(objects = scene.objects.filterNot { it.id == objectId }),
            "Deleted '${obj.name}'",
        )
    }

    fun duplicate(objectId: String): EditResult {
        val obj = scene.objectById(objectId) ?: return EditResult.unchanged(scene, "Object not found")
        // "Only one player per scene" is a hard rule in the engine: duplicating
        // the controlled character yields a plain sprite, not a second player.
        val copy = obj.copy(
            id = Ids.objectId(),
            name = uniqueName(obj.name),
            transform = obj.transform.movedBy(gridSize.toFloat(), gridSize.toFloat()),
            layer = scene.nextLayer(),
            components = obj.components.filterNot { it is Component.PlatformerController },
        )
        return EditResult(scene.copy(objects = scene.objects + copy), "Duplicated '${obj.name}'")
    }

    private fun uniqueName(base: String): String {
        var candidate = "$base copy"
        var n = 2
        while (scene.objects.any { it.name == candidate }) {
            candidate = "$base copy $n"
            n++
        }
        return candidate
    }

    private fun addComponent(objectId: String, component: Component): EditResult {
        val obj = scene.objectById(objectId) ?: return EditResult.unchanged(scene, "Object not found")
        if (obj.components.any { it.type == component.type }) {
            return EditResult.unchanged(scene, "'${obj.name}' already has ${component.type}")
        }
        // A second platformer controller would fight the first one for input.
        if (component is Component.PlatformerController && scene.objects.any { it.platformer() != null }) {
            val owner = scene.objects.first { it.platformer() != null }
            return EditResult.unchanged(scene, "'${owner.name}' is already the player — only one is supported")
        }
        val updated = obj.withComponent(component)
        return EditResult(
            scene.copy(objects = scene.objects.mapping(objectId, updated)),
            "Added ${component.type} to '${obj.name}'",
        )
    }

    /** Moves an object one step up/down the render order within its layer. */
    private fun reorder(objectId: String, direction: Int): EditResult {
        val obj = scene.objectById(objectId) ?: return EditResult.unchanged(scene, "Object not found")
        val targetLayer = (obj.layer + direction).coerceIn(0, 99)
        if (targetLayer == obj.layer) return EditResult.unchanged(scene)
        return EditResult(
            scene.copy(objects = scene.objects.mapping(objectId, obj.copy(layer = targetLayer))),
            if (direction > 0) "Moved '${obj.name}' forward" else "Moved '${obj.name}' backward",
        )
    }

    private fun updateObject(objectId: String, message: String?, block: (GameObject) -> GameObject): EditResult {
        val obj = scene.objectById(objectId) ?: return EditResult.unchanged(scene, "Object not found")
        return EditResult(scene.copy(objects = scene.objects.mapping(objectId, block(obj))), message)
    }

    private fun List<GameObject>.mapping(objectId: String, updated: GameObject): List<GameObject> =
        map { if (it.id == objectId) updated else it }

    // ------------------------------------------------------------------
    // High-level helpers used by the editor
    // ------------------------------------------------------------------

    /**
     * Creates an object centered on a point, snapped to the grid, with a name
     * that does not collide with existing objects.
     */
    fun addAt(type: ObjectTemplate, worldPoint: Vec2): Pair<GameObject, EditResult> {
        val pos = snapPoint(worldPoint)
        val base = type.create(pos)
        val named = base.copy(name = uniqueNameFor(base.name))
        return named to apply(SceneEdit.AddObject(named))
    }

    private fun uniqueNameFor(base: String): String {
        if (scene.objects.none { it.name == base }) return base
        var n = 2
        while (scene.objects.any { it.name == "$base $n" }) n++
        return "$base $n"
    }

    /** Scene camera focus after "Fit level" in the viewport. */
    fun fitZoom(viewportWidth: Float, viewportHeight: Float): Float {
        if (viewportWidth <= 0f || viewportHeight <= 0f) return 1f
        val zx = viewportWidth / scene.width.toFloat()
        val zy = viewportHeight / scene.height.toFloat()
        return kotlin.math.max(0.05f, kotlin.math.min(zx, zy) * 0.94f)
    }
}

/** Alignment targets for the inspector's align row. */
enum class AlignEdge(val label: String) {
    Left("Left"), CenterX("Center"), Right("Right"),
    Top("Top"), CenterY("Middle"), Bottom("Bottom"),
}

/** Objects offered by the editor's "+ Add" menu. */
enum class ObjectTemplate(val displayName: String, val icon: String, val hint: String) {
    Rectangle("Rectangle", "▭", "Solid colored block"),
    Platform("Platform", "▬", "Solid you can stand on"),
    Player("Player", "◆", "Keyboard/touch controlled hero"),
    Coin("Coin", "●", "Collectible pickup"),
    Goal("Goal", "▮", "Ends the level"),
    Trigger("Trigger", "◈", "Sensor zone (no collision)"),
    Crate("Crate", "▣", "Solid box you can push against"),
    Spike("Spike", "▲", "Hazard that costs a life"),
    Enemy("Walker", "☾", "Patrolling enemy, stomp to defeat"),
    Flyer("Flyer", "✦", "Flying enemy on a patrol path"),
    Checkpoint("Checkpoint", "⚑", "Sets the respawn point"),
    MovingPlatform("Lift", "⇅", "Platform that moves up and down");

    fun create(position: Vec2): GameObject = when (this) {
        Rectangle -> GameObject.rectangle(
            name = "Rectangle",
            x = position.x,
            y = position.y,
            width = 160f,
            height = 160f,
            color = "#8B5CF6",
        )
        Platform -> GameObject.solid(
            name = "Platform",
            x = position.x,
            y = position.y,
            width = 512f,
            height = 96f,
            color = "#4B8B4A",
        )
        Player -> GameObject.player(x = position.x, y = position.y)
        Coin -> GameObject.coin(x = position.x, y = position.y)
        Goal -> GameObject.goal(x = position.x, y = position.y)
        Trigger -> GameObject(
            id = Ids.objectId(),
            name = "Trigger",
            layer = 5,
            transform = Transform2D(x = position.x, y = position.y, width = 200f, height = 200f),
            components = listOf(
                Component.SpriteRenderer(color = "#22C55E", alpha = 0.25f, rounded = true),
                Component.BoxCollider(solid = false, trigger = "zone"),
            ),
        )
        Crate -> GameObject.solid(
            name = "Crate",
            x = position.x,
            y = position.y,
            width = 96f,
            height = 96f,
            color = "#C08552",
            layer = 3,
        )
        Spike -> GameObject(
            id = Ids.objectId(),
            name = "Spikes",
            layer = 3,
            transform = Transform2D(x = position.x, y = position.y, width = 160f, height = 56f),
            components = listOf(
                Component.SpriteRenderer(color = "#E05959", rounded = false),
                Component.BoxCollider(solid = false, trigger = "hazard"),
                Component.Hazard(damage = 1),
            ),
        )
        Enemy -> GameObject(
            id = Ids.objectId(),
            name = "Walker",
            layer = 4,
            transform = Transform2D(x = position.x, y = position.y, width = 84f, height = 84f),
            components = listOf(
                Component.SpriteRenderer(color = "#B65BD4", rounded = true),
                Component.BoxCollider(solid = false, trigger = "enemy"),
                Component.Enemy(speed = 130f, patrolWidth = 320f),
            ),
        )
        Flyer -> GameObject(
            id = Ids.objectId(),
            name = "Flyer",
            layer = 4,
            transform = Transform2D(x = position.x, y = position.y, width = 80f, height = 80f),
            components = listOf(
                Component.SpriteRenderer(color = "#6C8CF5", rounded = true),
                Component.BoxCollider(solid = false, trigger = "enemy"),
                Component.Enemy(speed = 0f, patrolWidth = 360f, flying = true, patrolHeight = 120f),
            ),
        )
        Checkpoint -> GameObject(
            id = Ids.objectId(),
            name = "Checkpoint",
            layer = 3,
            transform = Transform2D(x = position.x, y = position.y, width = 64f, height = 128f),
            components = listOf(
                Component.SpriteRenderer(color = "#57C7E3", rounded = true),
                Component.BoxCollider(solid = false, trigger = "checkpoint"),
                Component.Checkpoint(),
            ),
        )
        MovingPlatform -> GameObject(
            id = Ids.objectId(),
            name = "Lift",
            layer = 2,
            transform = Transform2D(x = position.x, y = position.y, width = 256f, height = 48f),
            components = listOf(
                Component.SpriteRenderer(color = "#8A6D3B", rounded = true),
                Component.BoxCollider(solid = true),
                Component.Mover(dx = 0f, dy = -300f, durationSeconds = 2.4f),
            ),
        )
    }
}
