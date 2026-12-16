package dev.first2d.engine.scene

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.script.Link
import dev.first2d.engine.script.Signal
import dev.first2d.engine.script.platformer
import dev.first2d.engine.sprite.Sprite
import dev.first2d.engine.tile.TileMap
import java.util.UUID

val STAGE = Box(0f, 0f, 960f, 540f)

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
}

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
    val parentId: String? = null,
    val zIndex: Int = 0,
    val tags: List<String> = emptyList(),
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
    }
}

/** Within each layer, sorted by zIndex then insertion order. Picking traverses the same order in reverse. */
fun Scene.drawOrder(): List<GameObject> = objects.sortedWith(compareBy({ it.layer }, { it.zIndex }))

fun Scene.pick(point: Point, margin: Float = 0f): GameObject? =
    drawOrder().lastOrNull { it.visible && it.transform.contains(point, margin) }

fun Transform.contains(point: Point, margin: Float = 0f): Boolean {
    val rad = Math.toRadians(-rotation.toDouble())
    val cos = kotlin.math.cos(rad).toFloat()
    val sin = kotlin.math.sin(rad).toFloat()
    val dx = point.x - x
    val dy = point.y - y
    return kotlin.math.abs(cos * dx - sin * dy) <= width / 2 + margin &&
        kotlin.math.abs(sin * dx + cos * dy) <= height / 2 + margin
}
