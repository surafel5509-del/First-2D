package dev.first2d.editor

import dev.first2d.engine.scene.Role
import kotlin.test.*

/**
 * Every sheet shares one Close tool from `Ui.modal`, and hit testing favours the control registered last. A control
 * that reaches into the sheet's top right corner would therefore both hide the tool and take its taps.
 */
class SheetCloseTest {
    /** How to reach a sheet: the taps that open it, whether an object is selected first, and what Close leaves open. */
    private class Route(val path: List<String>, val select: Boolean = false, val after: Sheet? = null)

    private val routes = listOf(
        Route(listOf("Scene lighting")),
        Route(listOf("Manage scenes")),
        Route(listOf("Backdrop")),
        Route(listOf("Assets")),
        Route(listOf("Export")),
        Route(listOf("Add object")),
        Route(listOf("Logic")),
        Route(listOf("World")),
        Route(listOf("Animation"), select = true),
        Route(listOf("Components"), select = true),
        Route(listOf("Prefab"), select = true),
        Route(listOf("Layer"), select = true),
        Route(listOf("Role"), select = true),
        Route(listOf("Parent"), select = true),
        Route(listOf("Add behaviour"), select = true),
        Route(listOf("Logic", "Signals"), after = Sheet.LOGIC),
        Route(listOf("Logic", "New link"), after = Sheet.LOGIC),
        Route(listOf("Export", "App icon"), after = Sheet.EXPORT),
    )

    /** A studio with the sheet at the end of [route] open. */
    private fun opened(route: Route, block: StudioHarness.() -> Unit) = StudioHarness(1120, 630).use { rig -> with(rig) {
        studio.prefs.grid = false
        draw(); tap("Open Forest Quest")
        if (route.select) {
            val workspace = studio.workspace!!
            workspace.session.select(workspace.session.scene.objects.first { it.role == Role.SOLID }.id); draw()
        }
        for (step in route.path) tap(step)
        block()
    } }

    @Test fun noControlReachesIntoTheCloseToolOfAnySheet() {
        val intruders = ArrayList<String>()
        for (route in routes) opened(route) {
            val close = studio.actions.single { it.label == "Close" }
            for (control in studio.actions) {
                if (control.label != "Close" && control.bounds.intersects(close.bounds)) intruders += "${route.path.last()}: ${control.label} $control.bounds"
            }
        }
        assertTrue(intruders.isEmpty(), "controls overlap the Close tool: $intruders")
    }

    @Test fun theCloseToolClosesEverySheet() {
        val stuck = ArrayList<String>()
        for (route in routes) opened(route) {
            tap("Close")
            if (studio.workspace!!.sheet != route.after) stuck += "${route.path.last()} left ${studio.workspace!!.sheet} open"
        }
        assertTrue(stuck.isEmpty(), stuck.joinToString())
    }
}
