package io.first2d.editor.panels

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import io.first2d.editor.*
import io.first2d.editor.ui.*
import io.first2d.engine.Entity

class Hierarchy(private val app: Studio) {
    private val ui get() = app.ui
    private val doc get() = app.doc
    private val p get() = app.pointer
    private val collapsed = mutableSetOf("Environment", "Platforms", "Collectibles", "HUD")
    private var search = ""
    private var tree = true
    private data class Row(val entity: Entity?, val group: String, val count: Int = 0)
    private val rows = ArrayList<Row>()
    private var version = -1
    private var scene = -1
    private fun build() {
        rows.clear()
        val visible = doc.scene.entities.filter { it.name.contains(search, true) || it.group.contains(search, true) }
        val groups = visible.groupBy { it.group }
        for (e in visible) {
            val group = e.group
            if (group.isEmpty()) rows.add(Row(e, group))
            else if (groups.getValue(group).first() === e) {
                val members = groups.getValue(group)
                rows.add(Row(null, group, members.size))
                if (group !in collapsed || search.isNotEmpty()) members.forEach { rows.add(Row(it, group)) }
            }
        }
        version = doc.version; scene = doc.index
    }
    fun draw(a: Area) = with(ui) {
        clip(a)
        val editable = app.player == null
        val x = a.x; val y = a.y; val w = a.w
        fill(x, y, w, a.h, Ink.PANEL)
        icon("list-tree", x + 21, y + 20, 17)
        text("Hierarchy", x + 39, y + 20, w - 96, Ink.TEXT, 14, true)
        if (button("copy", "Multi-select", a.end - 66, y + 5, app.layout.multiple, size = 15, enabled = editable))
            later { app.layout.multiple = !app.layout.multiple }
        if (button("plus", "Add object", a.end - 35, y + 5, size = 19, enabled = editable)) later { app.createMenu() }
        if (search(search, "Search objects", x + 10, y + 42, w - 20)) later {
            app.ask("Filter hierarchy", search) { search = it; version = -1; resetScroll("objects") }
        }
        val top = y + 52 + row
        val cy = top + row / 2
        fill(x, top, w, row, Ink.BAR)
        icon(if (tree) "chevron-down" else "chevron-right", x + 15, cy, 14)
        icon("layers", x + 36, cy, 16, Ink.BLUE)
        text(doc.scene.name, x + 53, cy, w - 94, Ink.TEXT, 13, true)
        if (hit(x, top, w - 34, row)) later { tree = !tree }
        if (button("ellipsis", "Manage scenes", a.end - 34, top, enabled = editable)) later { app.sceneMenu() }
        if (version != doc.version || scene != doc.index) build()
        if (tree) {
            val list = Area(x, top + row + 3, w, a.bottom - top - row - 3)
            clip(list)
            val offset = scroll("objects", list, rows.size * row + 14)
            for (i in rows.indices) {
                val iy = list.y + i * row - offset
                if (iy + row < list.y || iy > list.bottom) continue
                item(rows[i], x, iy, w, editable)
            }
        }
        clip(null)
    }
    private fun item(item: Row, x: Int, y: Int, w: Int, editable: Boolean) = with(ui) {
        val e = item.entity
        val cy = y + row / 2
        val over = hover(x, y, w, row)
        if (e == null) {
            val name = item.group
            val shut = name in collapsed && search.isEmpty()
            if (over) fill(x, y, w, row, Ink.CARD)
            icon(if (shut) "chevron-right" else "chevron-down", x + 22, cy, 13)
            icon(if (shut) "folder" else "folder-open", x + 43, cy, 16, Ink.GOLD)
            text(name, x + 61, cy, w - 99, Ink.SOFT)
            text(item.count.toString(), x + w - 26, cy, 22, Ink.MUTED, 12)
            if (over && p.click) later { if (!collapsed.add(name)) collapsed.remove(name); version = -1 }
            if (editable && over && p.context) later {
                doc.selected.clear(); doc.scene.entities.filter { it.group == name }.forEach { doc.selected.add(it.id) }; app.objectMenu()
            }
            return@with
        }
        val selected = e.id in doc.selected
        if (selected) {
            fill(x, y, w, row, Ink.SELECT); fill(x, y, 3, row, Ink.BLUE)
        } else if (over) fill(x, y, w, row, Ink.CARD)
        val indent = if (item.group.isEmpty()) 43 else 61
        val (icon, color) = when {
            e.camera != null -> "camera" to Ink.BLUE
            e.widget != null -> "panels-top-left" to Ink.CYAN
            e.light != null -> "lightbulb" to Ink.GOLD
            e.emitter != null -> "sparkles" to Ink.VIOLET
            e.script.isNotEmpty() -> "box" to Ink.VIOLET
            e.tiles != null -> "grid-3x3" to Ink.BLUE
            e.body?.sensor == true -> "flag" to Ink.GOLD
            e.sprite != null -> "image" to Ink.GREEN
            else -> "box" to Ink.SOFT
        }
        this.icon(icon, x + indent, cy, 16, if (e.enabled) color else Ink.DIM)
        text(e.name, x + indent + 18, cy, w - indent - 50, if (!e.enabled) Ink.DIM else if (selected) Ink.WHITE else Ink.SOFT, 13, selected)
        if (button(if (e.enabled) "eye" else "eye-off", "Toggle object", x + w - 33, y, color = if (selected) Ink.SOFT else Ink.DIM,
                width = 28, height = row, size = 15, enabled = editable)) later { doc.edit { e.enabled = !e.enabled } }
        if (over && (p.click || p.context) && editable) {
            val context = p.context; val double = p.double
            later {
                val toggle = app.layout.multiple || Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                if (!context || !selected) doc.select(e.id, toggle)
                if (double) app.focus()
                if (context) app.objectMenu()
            }
        }
    }
}
