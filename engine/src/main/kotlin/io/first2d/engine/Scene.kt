package io.first2d.engine

const val FORMAT_VERSION = 1
const val PIXELS_PER_METRE = 32f

/** Data only. An editor, a game and an export must never share mutable runtime state. */
class Project(var title: String = "Untitled") {
    var format = FORMAT_VERSION
    var start = 0
    var scenes = arrayListOf(Scene())
    var mix = Mix()
    var android = AndroidSettings()
    var controls = arrayListOf(
        Binding("left", "A"), Binding("right", "D"), Binding("jump", "Space")
    )
}

class Binding(var action: String = "", var key: String = "")

class AndroidSettings {
    var appName = "My Game"
    var packageId = "io.first2d.mygame"
    var versionCode = 1
    var versionName = "1.0"
    var orientation = "sensorLandscape"
    var icon = ""
    var permissions = arrayListOf<String>()
}

class Scene(var name: String = "Level 1") {
    var background = "182238ff"
    var ambient = "ffffffff"
    var gravity = -22f // m/s²
    var viewWidth = 960f
    var viewHeight = 540f
    var postShader = ""
    var entities = arrayListOf<Entity>()

    fun nextId(): Int = (entities.maxOfOrNull { it.id } ?: 0) + 1
    fun add(name: String): Entity = Entity(nextId(), name).also(entities::add)
}

/** A stable row in a scene. Null means the entity does not participate in that system. */
class Entity(var id: Int = 1, var name: String = "Object") {
    var group = ""
    var enabled = true
    var locked = false
    var transform = Transform()
    var sprite: Sprite? = null
    var camera: Camera? = null
    var body: RigidBody? = null
    var joint: Joint? = null
    var animation: Animator? = null
    var tiles: TileLayer? = null
    var emitter: Emitter? = null
    var light: Light? = null
    var sound: AudioSource? = null
    var widget: Widget? = null
    var script = ""
}

class Transform(var x: Float = 0f, var y: Float = 0f) {
    var rotation = 0f
    var scaleX = 1f
    var scaleY = 1f
    var layer = 0
    var z = 0f
}

class Camera {
    var active = true
    var zoom = 1f
    var follow = 0 // 0 = free camera; otherwise another entity's ID
}

enum class Blend { ALPHA, ADD, MULTIPLY }

class Sprite(var image: String = "", var width: Float = 64f, var height: Float = 64f) {
    var tint = "ffffffff"
    var blend = Blend.ALPHA
    var parallax = 1f
    var region = "" // named region for an .atlas asset
    var normal = ""
    var shader = ""
}
