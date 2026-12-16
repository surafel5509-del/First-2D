package dev.first2d.engine.scene

import dev.first2d.engine.behaviour.Chase
import dev.first2d.engine.behaviour.Patrol
import dev.first2d.engine.behaviour.RigidBody
import dev.first2d.engine.behaviour.Text
import dev.first2d.engine.behaviour.Light
import dev.first2d.engine.physics.BodyType
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.effects.Emission
import kotlin.math.PI
import kotlin.math.cos

/** Serializable object modules. Zero travel and spin values are no-ops, including on legacy objects. */
data class Components(
    val dx: Int = 0,
    val dy: Int = 0,
    val periodMs: Int = 3000,
    val spin: Int = 0,
    val hitbox: Int = 100,
    val emission: Emission = Emission.NONE,
    val rate: Int = 12,
) {
    init {
        require(dx in -4096..4096 && dy in -4096..4096 && periodMs in 500..60000)
        require(spin in -720..720 && hitbox in 10..100 && rate in 1..100)
    }
    val travels get() = dx != 0 || dy != 0
}

val GameObject.canTravel get() = role != Role.PLAYER && role != Role.BLOCK
val GameObject.patrol get() = behaviours.filterIsInstance<Patrol>().firstOrNull()
val GameObject.rigid get() = behaviours.filterIsInstance<RigidBody>().firstOrNull()
val GameObject.text get() = behaviours.filterIsInstance<Text>().firstOrNull()
val GameObject.light get() = behaviours.filterIsInstance<Light>().firstOrNull()
val GameObject.chase get() = behaviours.filterIsInstance<Chase>().firstOrNull()
/** Rigid bodies are placed by the solver; travel components and patrols on the same object are ignored. */
val GameObject.simulated get() = rigid != null && rigid!!.type != BodyType.STATIC && role != Role.PLAYER
val GameObject.moves get() = canTravel && (components.travels || patrol != null)

/** Absolute time avoids integrating positional error and gives a precise loop endpoint. */
fun GameObject.pose(time: Double): Transform {
    val settings = components
    val route = if (canTravel) patrol else null
    if (!moves && settings.spin == 0) return transform
    val t = if (canTravel && settings.travels) ((1.0 - cos(time * 2000 * PI / settings.periodMs)) * .5).toFloat() else 0f
    val along = route?.offset(time) ?: Point.ZERO
    return transform.copy(x = transform.x + settings.dx * t + along.x, y = transform.y + settings.dy * t + along.y,
        rotation = transform.rotation + (time * settings.spin % 360).toFloat())
}

/** The player uses the full body for walking and a configurable inner sensor for triggers. */
fun GameObject.sensor(at: Transform = transform): Box {
    val box = at.bounds
    if (components.hitbox == 100) return box
    val scale = components.hitbox / 100f
    return box.centered(box.w * scale, box.h * scale)
}
