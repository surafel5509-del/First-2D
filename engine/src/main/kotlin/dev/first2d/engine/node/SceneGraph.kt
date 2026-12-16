package dev.first2d.engine.node

import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.GameObject
import dev.first2d.engine.scene.Layer
import dev.first2d.engine.scene.Role
import dev.first2d.engine.scene.Scene
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

/** Typed node kinds matching a modern 2D game engine scene tree. */
enum class NodeKind(val title: String) {
    NODE2D("Node2D"),
    SPRITE2D("Sprite2D"),
    ANIMATED_SPRITE2D("AnimatedSprite2D"),
    CAMERA2D("Camera2D"),
    CHARACTER_BODY2D("CharacterBody2D"),
    STATIC_BODY2D("StaticBody2D"),
    RIGID_BODY2D("RigidBody2D"),
    COLLISION_SHAPE2D("CollisionShape2D"),
    AREA2D("Area2D"),
    TILEMAP("TileMap"),
    AUDIO_PLAYER("AudioPlayer"),
    CANVAS_LAYER("CanvasLayer"),
    CONTROL("Control"),
    PARTICLE_EMITTER2D("ParticleEmitter2D"),
}

data class Transform2D(
    var position: Point = Point(0f, 0f),
    var rotationDeg: Float = 0f,
    var scaleX: Float = 1f,
    var scaleY: Float = 1f,
) {
    /** Compose this local transform beneath a parent world transform. */
    fun combine(parent: Transform2D): Transform2D {
        val rad = Math.toRadians(parent.rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val sx = position.x * parent.scaleX
        val sy = position.y * parent.scaleY
        val wx = parent.position.x + sx * c - sy * s
        val wy = parent.position.y + sx * s + sy * c
        return Transform2D(
            position = Point(wx, wy),
            rotationDeg = parent.rotationDeg + rotationDeg,
            scaleX = parent.scaleX * scaleX,
            scaleY = parent.scaleY * scaleY,
        )
    }
}

/**
 * Hierarchical scene node supporting parent-child transform inheritance, z-index sorting,
 * groups, visibility propagation, and typed pub/sub signals.
 */
class SceneNode(
    val id: String = UUID.randomUUID().toString(),
    var name: String,
    val kind: NodeKind = NodeKind.NODE2D,
    var localTransform: Transform2D = Transform2D(),
    var layer: Layer = Layer.MAIN,
    var zIndex: Int = 0,
    var visible: Boolean = true,
    val groups: MutableSet<String> = linkedSetOf(),
    val metadata: MutableMap<String, String> = linkedMapOf(),
) {
    var parent: SceneNode? = null
        private set
    private val _children = mutableListOf<SceneNode>()
    val children: List<SceneNode> get() = _children

    private val listeners = mutableMapOf<String, MutableList<(Any?) -> Unit>>()

    fun addChild(child: SceneNode) {
        require(child !== this) { "A node cannot be its own parent." }
        var cur: SceneNode? = this
        while (cur != null) {
            require(cur !== child) { "Cycle detected while reparenting '${child.name}' under '$name'." }
            cur = cur.parent
        }
        child.parent?._children?.remove(child)
        child.parent = this
        _children += child
    }

    fun removeChild(child: SceneNode): Boolean {
        if (!_children.remove(child)) return false
        child.parent = null
        return true
    }

    fun detach(): Boolean = parent?.removeChild(this) ?: false

    fun worldTransform(): Transform2D {
        val p = parent ?: return localTransform
        return localTransform.combine(p.worldTransform())
    }

    fun isVisibleInTree(): Boolean = visible && (parent?.isVisibleInTree() ?: true)

    fun on(signal: String, listener: (Any?) -> Unit) {
        listeners.getOrPut(signal) { mutableListOf() } += listener
    }

    fun emit(signal: String, payload: Any? = null) {
        listeners[signal]?.toList()?.forEach { it(payload) }
    }

    fun clearSignals() = listeners.clear()

    fun findById(targetId: String): SceneNode? {
        if (id == targetId) return this
        for (c in _children) c.findById(targetId)?.let { return it }
        return null
    }

    fun findByName(targetName: String): SceneNode? {
        if (name == targetName) return this
        for (c in _children) c.findByName(targetName)?.let { return it }
        return null
    }

    fun findByGroup(group: String): List<SceneNode> {
        val out = mutableListOf<SceneNode>()
        visit { if (group in it.groups) out += it }
        return out
    }

    fun visit(block: (SceneNode) -> Unit) {
        block(this)
        for (c in _children) c.visit(block)
    }

    /** Flatten visible nodes in deterministic layer -> zIndex -> tree order. */
    fun sortedDrawList(): List<SceneNode> {
        val all = mutableListOf<SceneNode>()
        visit { if (it.isVisibleInTree()) all += it }
        return all.sortedWith(compareBy({ it.layer.ordinal }, { it.zIndex }))
    }

    /** Returns true if `candidateAncestor` is this node or above it in the tree. */
    fun hasAncestor(candidateAncestorId: String): Boolean {
        var cur: SceneNode? = this
        while (cur != null) {
            if (cur.id == candidateAncestorId) return true
            cur = cur.parent
        }
        return false
    }
}

/**
 * Reusable scene tree wrapper owning a root Node2D and group/signal helpers.
 * Also converts cleanly from First2D's existing `Scene` data format so zero legacy projects break.
 */
class SceneTree(val root: SceneNode = SceneNode(id = "root", name = "Root", kind = NodeKind.NODE2D)) {
    fun byGroup(group: String): List<SceneNode> = root.findByGroup(group)
    fun byId(id: String): SceneNode? = root.findById(id)
    fun byName(name: String): SceneNode? = root.findByName(name)
    fun drawOrder(): List<SceneNode> = root.sortedDrawList()

    fun nodeCount(): Int {
        var count = 0
        root.visit { count++ }
        return count
    }

    companion object {
        fun inferKind(obj: GameObject): NodeKind = when {
            obj.sprite.animation != null -> NodeKind.ANIMATED_SPRITE2D
            obj.role == Role.PLAYER -> NodeKind.CHARACTER_BODY2D
            obj.role == Role.SOLID || obj.role == Role.BLOCK -> NodeKind.STATIC_BODY2D
            obj.role == Role.PICKUP || obj.role == Role.GOAL || obj.role == Role.HAZARD ||
                obj.role == Role.BEACON || obj.role == Role.SPRING -> NodeKind.AREA2D
            obj.components.emission != dev.first2d.engine.effects.Emission.NONE -> NodeKind.PARTICLE_EMITTER2D
            else -> NodeKind.SPRITE2D
        }

        fun fromScene(scene: Scene, parentMap: Map<String, String> = emptyMap(), zMap: Map<String, Int> = emptyMap()): SceneTree {
            val root = SceneNode(id = scene.id, name = scene.name, kind = NodeKind.NODE2D)
            val nodes = scene.objects.associate { obj ->
                obj.id to SceneNode(
                    id = obj.id,
                    name = obj.name,
                    kind = inferKind(obj),
                    localTransform = Transform2D(
                        position = Point(obj.transform.x, obj.transform.y),
                        rotationDeg = obj.transform.rotation,
                    ),
                    layer = obj.layer,
                    zIndex = zMap[obj.id] ?: 0,
                    visible = obj.visible,
                    groups = linkedSetOf(obj.role.name.lowercase()),
                )
            }
            for (obj in scene.objects) {
                val node = nodes.getValue(obj.id)
                val pid = parentMap[obj.id]
                val pNode = pid?.let { nodes[it] }
                if (pNode != null && !pNode.hasAncestor(node.id)) pNode.addChild(node)
                else root.addChild(node)
            }
            return SceneTree(root)
        }
    }
}
