package dev.first2d.engine.scene

import dev.first2d.engine.core.Box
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
val GameObject.moves get() = canTravel && components.travels

/** Absolute time avoids integrating positional error and gives a precise loop endpoint. */
fun GameObject.pose(time: Double): Transform {
    val settings = components
    if (!moves && settings.spin == 0) return transform
    val t = if (moves) ((1.0 - cos(time * 2000 * PI / settings.periodMs)) * .5).toFloat() else 0f
    return transform.copy(x = transform.x + settings.dx * t, y = transform.y + settings.dy * t,
        rotation = transform.rotation + (time * settings.spin % 360).toFloat())
}

/** The player uses the full body for walking and a configurable inner sensor for triggers. */
fun GameObject.sensor(at: Transform = transform): Box {
    val box = at.bounds
    if (components.hitbox == 100) return box
    val scale = components.hitbox / 100f
    return box.centered(box.w * scale, box.h * scale)
}
