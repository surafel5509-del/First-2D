package dev.first2d.engine.ai

import dev.first2d.engine.behaviour.Chase
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.GameObject
import dev.first2d.engine.scene.Role
import dev.first2d.engine.scene.Scene
import dev.first2d.engine.scene.chase
import kotlin.math.abs

/**
 * Grid pursuit for root objects carrying a Chase behaviour. Each pursuer holds a route that is
 * recomputed on its own cadence; between route updates it walks the waypoints it already has, so
 * many pursuers share one grid without per-frame searches.
 */
class Chasers(private val scene: Scene, objects: List<GameObject>, extra: List<Box> = emptyList()) {
    private class Pursuer(val obj: GameObject, val chase: Chase, var route: List<Point> = emptyList(), var next: Int = 0, var until: Float = 0f, val spawn: Point)

    private val pursuers = ArrayList<Pursuer>()
    val nav: NavGrid?
    val count get() = pursuers.size

    init {
        val candidates = objects.filter { obj -> obj.chase != null && obj.parentId == null && obj.role != Role.PLAYER }
        nav = if (candidates.isEmpty()) null else {
            var region: Box? = null
            for (obj in candidates) region = (region ?: obj.transform.bounds).union(obj.transform.bounds.inset(-obj.chase!!.radius))
            val world = scene.world.bounds
            val area = region!!.intersect(world)
            val inflate = candidates.maxOf { minOf(it.transform.width, it.transform.height) } / 2f
            NavGrid.of(scene, area, NavGrid.fittingCell(area), inflate, extra)
        }
        for (obj in candidates) pursuers += Pursuer(obj, obj.chase!!, spawn = obj.transform.position)
    }

    /** Advance every pursuer; [poses] receives world transforms for the ones that moved this step. */
    fun step(dt: Float, player: Point, poses: MutableMap<String, dev.first2d.engine.scene.Transform>) {
        if (pursuers.isEmpty()) return
        for (p in pursuers) {
            val origin = poses[p.obj.id] ?: p.obj.transform
            val at = origin.position
            val distance = at.distanceTo(player)
            if (distance > p.chase.radius) continue
            p.until -= dt
            if (p.until <= 0f || p.route.isEmpty() || p.next >= p.route.size) {
                // The route never includes the current position, so the first waypoint is the next corner.
                p.route = nav?.findPath(at, player) ?: emptyList()
                p.next = 0
                p.until = p.chase.repath
            }
            val target = p.route.getOrNull(p.next) ?: player
            val delta = target - at
            val length = delta.length
            val stride = p.chase.speed * dt
            val moved = if (length <= stride || length < 1e-3f) {
                if (p.next < p.route.lastIndex) p.next++
                target
            } else {
                if (length <= stride * 1.5f && p.next < p.route.lastIndex) p.next++
                at + delta * (stride / length)
            }
            val dx = moved.x - at.x; val dy = moved.y - at.y
            val heading = if (abs(dx) + abs(dy) > 1e-4f) Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f else origin.rotation
            val next = origin.copy(x = moved.x, y = moved.y, rotation = heading)
            poses[p.obj.id] = next
        }
    }

    /** Called when a wall changed: routes are stale and will be recomputed on the next step. */
    fun invalidate() { for (p in pursuers) p.until = 0f }
}
