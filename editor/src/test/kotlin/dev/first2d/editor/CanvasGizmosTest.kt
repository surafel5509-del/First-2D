package dev.first2d.editor

import dev.first2d.engine.behaviour.Patrol
import dev.first2d.engine.behaviour.PatrolWaypoint
import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import dev.first2d.projects.Project
import dev.first2d.projects.Template
import dev.first2d.runtime.Theme
import kotlin.math.hypot
import kotlin.test.*

/** The authoring aids drawn above the scene: where they are, and that they are there at all. */
class CanvasGizmosTest {
    private val waypoints = listOf(PatrolWaypoint(-120f, -36f), PatrolWaypoint(-40f, -90f))
    private val origin = Point(444f, 300f)
    private val light = PointLight(200f, 120f, 90f, 0xffffba70.toInt(), .8f)

    /** One patroller and one scene light on a flat stage. */
    private fun stage(): Project {
        val blank = Template.BLANK.create("Gizmos")
        val patroller = GameObject("Patroller", Transform(origin.x, origin.y, 22f, 22f), Sprite("gem"),
            behaviours = listOf(Patrol(waypoints, speed = 70f)))
        return blank.copy(scenes = listOf(blank.scene.copy(objects = listOf(patroller), lights = listOf(light))))
    }

    @Test fun waypointMarkersSitExactlyOnTheAuthoredWaypoints() = StudioHarness(1120, 630) { it.load(); it.save(stage()) }.use { rig -> with(rig) {
        studio.prefs.grid = false
        draw(); tap("Open Gizmos")
        val workspace = studio.workspace!!
        val patroller = workspace.session.scene.objects.single()
        workspace.session.select(patroller.id); draw()
        // A waypoint's square is centred on the waypoint itself, carried to the screen once.
        val camera = workspace.viewport.camera
        val marks = waypoints.map { camera.screen(Point(origin.x + it.dx, origin.y + it.dy)) }
        for (mark in marks) for ((dx, dy) in listOf(0 to 0, 1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
            assertEquals(Theme.accent, surface.argb(mark.x.toInt() + dx, mark.y.toInt() + dy), "no marker at $mark")
        }
        // Each marker is a 6 by 6 screen pixel square: its antialiased edge pixels blend with the stage, but its
        // 3 by 3 core is always whole and no more than 36 of its pixels can be exactly the accent. Away from the
        // selection frame there is no other accent on the canvas: no marker was carried to the screen twice.
        val frame = camera.screen(patroller.transform.bounds).inset(-8f)
        val view = camera.view
        var markers = 0
        val strays = ArrayList<Point>()
        for (y in view.y.toInt() until view.bottom.toInt()) for (x in view.x.toInt() until view.right.toInt()) {
            if (surface.argb(x, y) != Theme.accent) continue
            if (x >= frame.x && x <= frame.right && y >= frame.y && y <= frame.bottom) continue
            if (marks.any { hypot(it.x - x, it.y - y) < 6f }) markers++ else strays += Point(x.toFloat(), y.toFloat())
        }
        assertTrue(markers in 18..72, "two 6 by 6 markers hold 18–72 whole pixels, found $markers")
        assertTrue(strays.isEmpty(), "accent pixels away from the waypoints: ${strays.take(8)}")
    } }

    @Test fun sceneLightsShowTheirReachOnTheCanvas() = StudioHarness(1120, 630) { it.load(); it.save(stage()) }.use { rig -> with(rig) {
        studio.prefs.grid = false
        draw(); tap("Open Gizmos")
        val camera = studio.workspace!!.viewport.camera
        val at = camera.screen(Point(light.x, light.y))
        val y = at.y.toInt()
        fun red(x: Float) = channel(surface.argb(x.toInt(), y), 16)
        // Along the row through the light: a thin warm line exactly where its radius lands on screen (the ring is
        // drawn in screen units, so it is the radius times the camera's scale), over a stage it barely reaches.
        val reach = light.radius * camera.scale
        assertTrue((-2..2).maxOf { red(at.x + reach + it) } > 60, "no ring at the light's reach")
        assertTrue(red(at.x + reach - 8f) < 50, "the ring is not thin on the inside")
        assertTrue(red(at.x + reach + 5f) < 50, "the ring is not thin on the outside")
    } }
}
