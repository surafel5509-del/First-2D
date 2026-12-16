package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.scene.PointLight
import dev.first2d.engine.render.Weight
import dev.first2d.engine.render.Align
import dev.first2d.runtime.*

internal fun Workspace.lightingPanel(ui: Ui) = with(ui) {
    val area = modal("Scene lighting", 650f, 470f) { sheet = null }
    val lights = session.scene.lights
    val ambient = session.scene.ambientLight
    val x = area.x + 24f
    val w = area.w - 48f
    s.text("Ambient", x, area.y + 73f, 15f, Theme.text, Weight.MEDIUM)
    val values = listOf(.25f to "Night", .5f to "Low", .75f to "Bright", 1f to "Off")
    val gap = 8f
    val bw = (w - 3 * gap) / 4f
    values.forEachIndexed { i, (value, title) ->
        val button = Box(x + i * (bw + gap), area.y + 85f, bw, 42f)
        button(button, title, primary = kotlin.math.abs(ambient - value) < .001f, font = 14f) {
            session.lighting(value, lights)
        }
    }
    // Right edge 64 in from the sheet's, as in every other sheet: clear of the Close tool at area.right - 56.
    val add = Box(area.right - 200f, area.y + 18f, 136f, 42f)
    button(add, "Add point light", "plus", primary = true, font = 13f) {
        if (lights.size >= 16) studio.inform("A scene can have up to 16 editable point lights.")
        else session.lighting(ambient, lights + PointLight(session.scene.world.width / 2f,
            session.scene.world.height / 2f, 280f, 0xffffba70.toInt(), .8f))
    }
    val listTop = area.y + 148f
    if (lights.isEmpty()) {
        val empty = Box(x, listTop, w, 116f)
        s.rect(empty, Theme.bg, 10f)
        s.text("No point lights yet", empty.cx, empty.cy - 9f, 16f, Theme.text, Weight.MEDIUM, Align.CENTER)
        s.text("Add one to light the scene around a point, previewed on the canvas as in play mode.", empty.cx, empty.cy + 17f, 13f, Theme.muted, align = Align.CENTER)
    } else {
        val rowHeight = 54f
        lights.take(6).forEachIndexed { i, light ->
            val row = Box(x, listTop + i * (rowHeight + 5f), w, rowHeight)
            s.rect(row, Theme.panel, 9f)
            s.rect(Box(row.x + 10f, row.y + 12f, 28f, 28f), light.color, 14f)
            label("Point ${i + 1}  ·  ${light.x.toInt()}, ${light.y.toInt()}  ·  radius ${light.radius.toInt()}",
                row.x + 48f, row.cy, row.w - 207f, 14f, Theme.text, Weight.MEDIUM)
            button(Box(row.right - 150f, row.y + 8f, 64f, 38f), "Edit") {
                studio.host.input("Light X", light.x.toInt().toString(), numeric = true) { rawX ->
                    val nx = rawX.toFloatOrNull()
                    if (nx == null || nx !in 0f..session.scene.world.width.toFloat()) studio.inform("X must be inside the world.")
                    else studio.host.input("Light Y", light.y.toInt().toString(), numeric = true) { rawY ->
                        val ny = rawY.toFloatOrNull()
                        if (ny == null || ny !in 0f..session.scene.world.height.toFloat()) studio.inform("Y must be inside the world.")
                        else studio.host.input("Light radius", light.radius.toInt().toString(), numeric = true) { rawRadius ->
                            val radius = rawRadius.toFloatOrNull()
                            if (radius == null || radius !in 32f..1200f) studio.inform("Radius must be 32–1200.")
                            else session.lighting(ambient, lights.mapIndexed { index, current ->
                                if (index == i) current.copy(x = nx, y = ny, radius = radius) else current
                            })
                        }
                    }
                }
            }
            button(Box(row.right - 80f, row.y + 8f, 34f, 38f), "◉") {
                val palette = listOf(0xffffba70.toInt(), 0xff7dc8ff.toInt(), 0xff8dffb2.toInt(), 0xffff83a6.toInt())
                val color = palette[(palette.indexOf(light.color).coerceAtLeast(-1) + 1) % palette.size]
                session.lighting(ambient, lights.mapIndexed { index, current -> if (index == i) current.copy(color = color) else current })
            }
            tool(Box(row.right - 42f, row.y + 7f, 36f, 40f), "trash-2", "Remove point light ${i + 1}", size = 17f) {
                session.lighting(ambient, lights.filterIndexed { index, _ -> index != i })
            }
        }
        if (lights.size > 6) label("Showing the first 6 of ${lights.size} lights.", x, area.bottom - 20f, w, 13f, Theme.muted)
    }
    if (lights.size <= 6) label("Scene lights are saved with the scene; a Light behaviour lets an object carry its own.",
        x, area.bottom - 20f, w, 13f, Theme.muted)
}
