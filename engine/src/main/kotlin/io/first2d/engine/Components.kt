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

/**
 * How a particle's colour and opacity change over its life.
 *
 * INSIDE_OUT starts at [from] and fades to [to]; OUTSIDE_IN is the reverse; FLASH reaches [to] at
 * the halfway point and returns; FADE_IN reaches full opacity before fading; RANDOM picks a
 * per-particle constant colour between the two ends.
 */
enum class Ramp { INSIDE_OUT, OUTSIDE_IN, FLASH, FADE_IN, RANDOM }

/**
 * A particle emitter. Defaults reproduce the oldest documents exactly, so adding a field never
 * changes how an existing effect looks until the field is edited.
 */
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

    // --- Professional controls. Each has a neutral default. ---

    /** Direction the cone points, in degrees. 90 is straight up, which is the historical behaviour. */
    var angle = 90f
    /** Per-particle variance applied to [speed], as a fraction of it. 0 keeps the old fixed speed. */
    var speedSpread = 0f
    /** Per-particle variance applied to [life], as a fraction of it. */
    var lifeSpread = 0.5f
    /** Per-particle variance applied to [startSize], as a fraction of it. */
    var sizeSpread = 0f
    /** Rotation velocity is randomised within this fraction of [spin]. */
    var spinSpread = 1f
    /** Drag as a fraction of velocity shed per second. */
    var damping = 0f
    /** Horizontal acceleration, added to [gravity]. */
    var wind = 0f
    /** Radius around the emitter origin that particles spawn inside. */
    var radius = 0f
    /** Colour and opacity curve over the particle's life. */
    var ramp = Ramp.INSIDE_OUT
    /** Emission begins immediately; cleared to start the effect from a script or an event. */
    var playing = true
    /** Particles already alive when the scene loads, so an ambient effect does not fade up. */
    var prewarm = 0f
    /**
     * Hard cap on particles alive at once, per emitter.
     *
     * The default matches the pool's own historical ceiling, so a document written before this
     * field existed behaves exactly as it did: a huge burst is clamped at 4096, never silently
     * cut to a smaller number a designer never asked for.
     */
    var maxParticles = 4096
    /** Modulates the launch speed over time. 0 disables; 1 pulses at [pulseRate]. */
    var pulse = 0f
    var pulseRate = 1f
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
