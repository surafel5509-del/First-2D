package dev.first2d.engine.scene

import dev.first2d.engine.behaviour.Behaviour
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.core.Polygon
import dev.first2d.engine.script.Link
import dev.first2d.engine.script.Signal
import dev.first2d.engine.script.platformer
import dev.first2d.engine.sprite.Sprite
import dev.first2d.engine.tile.TileMap
import java.util.UUID

val STAGE = Box(0f, 0f, 960f, 540f)

/** Longest parent chain a scene accepts. Longer chains are rejected as cyclic by construction. */
const val MAX_HIERARCHY_DEPTH = 16

enum class Backdrop(val title: String, val image: String?) {
    NONE("Solid", null), GROVE("Forest", "art/grove.jpg"), NEON("City", "art/neon.jpg"), SKIES("Sky", "art/skies.jpg"),
    RIDGE("Ridge", "art/starfall.jpg"), DUSK("Dusk", "art/welcome.jpg")
}

enum class Layer(val title: String) { BACK("Background"), MAIN("Gameplay"), FRONT("Foreground") }
enum class Role(val title: String) {
    DECOR("Decoration"), SOLID("Platform"), PLAYER("Player"), PICKUP("Collectible"), GOAL("Exit"),
    BLOCK("Wall"), HAZARD("Hazard"), BEACON("Checkpoint"), SPRING("Spring")
}

/** The pivot is the center. Positions and dimensions are in stage units, rotation in clockwise degrees. */
data class Transform(val x: Float, val y: Float, val width: Float, val height: Float, val rotation: Float = 0f) {
    init {
        require(x.isFinite() && y.isFinite() && rotation.isFinite())
        require(width in 1f..4096f && height in 1f..4096f)
    }
    val bounds get() = Box(x - width / 2, y - height / 2, width, height)
    val position get() = Point(x, y)

    /**
     * Place this local pose under a parent's world pose. The offset rotates with the parent; size is not
     * inherited, which keeps every authored dimension meaningful on its own.
     */
    fun parentedBy(parent: Transform): Transform {
        if (parent.rotation == 0f) return copy(x = parent.x + x, y = parent.y + y, rotation = rotation)
        val offset = position.rotated(parent.rotation)
        return copy(x = parent.x + offset.x, y = parent.y + offset.y, rotation = normalizeRotation(parent.rotation + rotation))
    }
    fun translated(by: Point) = copy(x = x + by.x, y = y + by.y)
}

fun normalizeRotation(degrees: Float): Float = ((degrees % 360f) + 360f) % 360f

data class GameObject(
    val name: String,
    val transform: Transform,
    val sprite: Sprite,
    val role: Role = Role.DECOR,
    val layer: Layer = Layer.MAIN,
    val visible: Boolean = true,
    val components: Components = Components(),
    val prefabId: String? = null,
    val id: String = UUID.randomUUID().toString(),
    /** Parent pivot in world placement. Null is a root. Cycles are rejected when the scene is built. */
    val parentId: String? = null,
    val behaviours: List<Behaviour> = emptyList(),
)

data class Scene(
    val name: String = "Main scene",
    val backdrop: Backdrop = Backdrop.NONE,
    val objects: List<GameObject> = emptyList(),
    val script: List<Link> = platformer,
    val world: World = World(),
    val tiles: TileMap = TileMap(),
    val signals: List<Signal> = emptyList(),
    val id: String = UUID.randomUUID().toString(),
    val ambientLight: Float = 1f,
    val lights: List<PointLight> = emptyList(),
    val luaScript: String = "",
) {
    init {
        require(name.isNotBlank())
        require(signals.size <= 128) { "Up to 128 signals per level." }
        require(ambientLight in 0f..1f && lights.size <= 256) { "Invalid scene lighting settings." }
        require(luaScript.length <= 65_536) { "Lua script exceeds 64 KiB." }
        require(tiles.fits(world.bounds)) { "Terrain is outside the world." }
        require(script.distinctBy { it.event to it.condition }.size == script.size) { "Ambiguous script connection" }
        require(objects.map { it.id }.toSet().size == objects.size) { "Duplicate object ID" }
        validateHierarchy()
    }

    private fun validateHierarchy() {
        val lookup = objects.associateBy { it.id }
        for (obj in objects) {
            require(obj.parentId != obj.id) { "An object cannot be its own parent." }
            require(obj.behaviours.size <= Behaviour.MAX_PER_OBJECT && obj.behaviours.distinctBy { it::class }.size == obj.behaviours.size) {
                "${obj.name}: attach each behaviour kind at most once (${Behaviour.MAX_PER_OBJECT} total)."
            }
            var cursor = obj
            var depth = 0
            while (cursor.parentId != null) {
                val parent = lookup[cursor.parentId] ?: throw IllegalArgumentException("${obj.name}: parent object is missing.")
                depth++
                require(depth <= MAX_HIERARCHY_DEPTH && parent != obj) { "${obj.name}: object hierarchy is cyclic or deeper than $MAX_HIERARCHY_DEPTH." }
                cursor = parent
            }
        }
    }

    /** Identity lookup shared by hierarchy, scripting and the editor. Rebuilt lazily after each copy(). */
    val index: Map<String, GameObject> by lazy { objects.associateBy { it.id } }
    fun objectById(id: String) = index[id]
}

/** Corners of the rectangle, clockwise from the top-left in local space, in world placement. */
fun Transform.corners(): Polygon {
    val half = Point(width / 2, height / 2)
    val local = listOf(Point(-half.x, -half.y), Point(half.x, -half.y), half, Point(-half.x, half.y))
    return local.map { position + it.rotated(rotation) }
}

/** Within each layer the last item is the front-most. Picking traverses the same order in reverse. */
fun Scene.drawOrder(): List<GameObject> = objects.sortedBy { it.layer }

fun Scene.parentOf(obj: GameObject): GameObject? = obj.parentId?.let { index[it] }
fun Scene.childrenOf(id: String): List<GameObject> = objects.filter { it.parentId == id }
fun Scene.isRoot(obj: GameObject) = obj.parentId == null

/** Number of ancestors. Roots have depth zero. */
fun Scene.depthOf(obj: GameObject): Int {
    var depth = 0
    var cursor = parentOf(obj)
    while (cursor != null && depth <= MAX_HIERARCHY_DEPTH) { depth++; cursor = parentOf(cursor) }
    return depth
}

fun Scene.isDescendant(obj: GameObject, ofId: String): Boolean {
    var cursor = parentOf(obj)
    var guard = 0
    while (cursor != null && guard++ <= MAX_HIERARCHY_DEPTH) {
        if (cursor.id == ofId) return true
        cursor = parentOf(cursor)
    }
    return false
}

/** Whether `obj` can become a child of `candidate` without breaking the existing hierarchy. */
fun Scene.canParent(obj: GameObject, candidate: GameObject?): Boolean =
    candidate == null || (candidate.id != obj.id && !isDescendant(candidate, obj.id))

/** World placement at a moment in time. Movers and patrols along the chain contribute their own pose. */
fun Scene.worldPose(obj: GameObject, time: Double = 0.0, local: Transform? = null): Transform {
    var result = local ?: obj.pose(time)
    var cursor = parentOf(obj)
    var guard = 0
    while (cursor != null && guard++ <= MAX_HIERARCHY_DEPTH) {
        result = result.parentedBy(cursor.pose(time))
        cursor = parentOf(cursor)
    }
    return result
}

fun Scene.pick(point: Point, margin: Float = 0f): GameObject? =
    drawOrder().lastOrNull { it.visible && worldPose(it).contains(point, margin) }

fun Transform.contains(point: Point, margin: Float = 0f): Boolean {
    val rad = Math.toRadians(-rotation.toDouble())
    val cos = kotlin.math.cos(rad).toFloat()
    val sin = kotlin.math.sin(rad).toFloat()
    val dx = point.x - x
    val dy = point.y - y
    return kotlin.math.abs(cos * dx - sin * dy) <= width / 2 + margin &&
        kotlin.math.abs(sin * dx + cos * dy) <= height / 2 + margin
}
