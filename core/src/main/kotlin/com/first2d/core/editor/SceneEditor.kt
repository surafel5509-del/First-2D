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

/** Objects offered by the editor's "+ Add" menu. */
enum class ObjectTemplate(val displayName: String, val icon: String, val hint: String) {
    Rectangle("Rectangle", "▭", "Solid colored block"),
    Platform("Platform", "▬", "Solid you can stand on"),
    Player("Player", "◆", "Keyboard/touch controlled hero"),
    Coin("Coin", "●", "Collectible pickup"),
    Goal("Goal", "▮", "Ends the level"),
    Trigger("Trigger", "◈", "Sensor zone (no collision)");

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
    }
}
