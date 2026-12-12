package io.first2d.engine

enum class Motion { STATIC, DYNAMIC, KINEMATIC }
enum class Collider { BOX, CIRCLE, POLYGON }
enum class JointType { DISTANCE, REVOLUTE }

class RigidBody(var motion: Motion = Motion.STATIC) {
    var collider = Collider.BOX
    var width = 64f
    var height = 64f
    var points = floatArrayOf(-32f, -32f, 32f, -32f, 0f, 32f)
    var density = 1f
    var friction = 0.4f
    var restitution = 0f
    var gravityScale = 1f
    var sensor = false
    var lockRotation = false
    var category = 1
    var mask = 65535
}

class Joint(var other: Int = 0, var type: JointType = JointType.DISTANCE) {
    var length = 96f
}

enum class Bus { SFX, MUSIC }
class Mix(var master: Float = 1f, var music: Float = 0.6f, var sfx: Float = 1f)

class AudioSource(var file: String = "") {
    var bus = Bus.SFX
    var volume = 1f
    var loop = false
    var autoPlay = false
    var fadeIn = 0f
    var range = 0f // linear falloff and stereo pan in pixels; zero disables spatialization
}

class Light {
    var directional = false
    var color = "ffde94ff"
    var radius = 192f
    var intensity = 1f
    var shadows = true
    var mask = 65535
    var rays = 64
}

class Emitter {
    var texture = ""
    var burst = 12
    var rate = 10f
    var life = 1.5f
    var speed = 90f
    var spread = 60f
    var gravity = -50f
    var spin = 45f
    var startSize = 10f
    var endSize = 2f
    var from = "ffc969ff"
    var to = "ff895000"
}

enum class WidgetKind { LABEL, BUTTON, IMAGE, PANEL, PROGRESS, SLIDER, INPUT, COLUMN, ROW, SCROLL }
enum class Anchor { CENTER, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, TOP, BOTTOM }

class Widget(var kind: WidgetKind = WidgetKind.LABEL) {
    var anchor = Anchor.CENTER
    var parent = 0
    var text = "Label"
    var image = ""
    var font = "" // optional .fnt
    var color = "ffffffff"
    var background = "25374aff"
    var width = 160f
    var height = 48f
    var value = 0.5f
    var event = "click"
}
