package dev.first2d.engine.physics

import dev.first2d.engine.core.Box
import dev.first2d.engine.scene.GameObject
import dev.first2d.engine.scene.pose
import dev.first2d.engine.scene.sensor
import kotlin.math.abs

/** Store the previous pose as well as the new one: collision is relative, even on vertical lifts. */
internal class MovingLedges(private val objects: List<GameObject>) {
    private val previous = objects.map { it.sensor() }.toMutableList()
    val current = previous.toMutableList()
    var rider = -1
        private set

    fun advance(time: Double, feet: Box, riding: Boolean): Float {
        rider = -1
        for (i in objects.indices) {
            val old = current[i]
            previous[i] = old
            current[i] = objects[i].sensor(objects[i].pose(time))
            if (riding && feet.right > old.x && feet.x < old.right && abs(feet.bottom - old.y) < .02f) rider = i
        }
        return if (rider < 0) 0f else current[rider].x - previous[rider].x
    }

    /** The minimum intersected surface wins, independently of hierarchy order. */
    fun landing(body: Box, dy: Float): Float? {
        var nearest: Float? = null
        for (i in objects.indices) {
            val next = current[i]
            if (body.right <= next.x || body.x >= next.right || body.bottom > previous[i].y + .02f) continue
            if (body.bottom + dy >= next.y || i == rider) {
                val offset = next.y - body.bottom
                if (nearest == null || offset < nearest) nearest = offset
            }
        }
        return nearest
    }
}
