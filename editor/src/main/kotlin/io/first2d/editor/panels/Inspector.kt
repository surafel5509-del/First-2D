package io.first2d.editor.panels

import com.badlogic.gdx.utils.Align
import io.first2d.editor.*
import io.first2d.editor.ui.*
import io.first2d.engine.*
import io.first2d.project.Codec
import kotlin.math.abs

class Inspector(val app: Studio) {
    val ui get() = app.ui
    val doc get() = app.doc
    private val closed = hashSetOf("Animation", "Rigid body", "Script")
    private var x = 0
    private var width = 0
    private var y = 0
    private var end = 0
    private var height = 500
    private var previous: Entity? = null
    private val editable get() = app.player == null
    private val step get() = ui.row + 2

    fun draw(a: Area) = with(ui) {
        x = a.x; width = a.w; end = a.end
        clip(a)
        fill(x, a.y, width, a.h, Ink.PANEL)
        icon("sliders-horizontal", x + 21, a.y + 20, 17)
        text("Inspector", x + 39, a.y + 20, width - 92, Ink.TEXT, 14, true)
        val e = doc.primary
        if (button("ellipsis", "Object actions", end - 40, a.y + 5, enabled = editable)) later { app.objectMenu() }
        fill(x, a.y + 39, width, 1, Ink.BASE)
        if (e == null) {
            text("Select an object", x, a.y + 80, width, Ink.MUTED, 13, align = Align.center)
            clip(null); return@with
        }
        if (e !== previous) { resetScroll("inspector"); previous = e }
        val list = Area(x, a.y + 40, width, a.h - 40)
        clip(list)
        val top = list.y - scroll("inspector", list, height)
        y = top + 11
        card(x + 14, y, 37, 37, Ink.SELECT)
        icon("box", x + 32, y + 18, 23, Ink.BLUE)
        text(e.name, x + 63, y + 9, width - 112, Ink.TEXT, 16, true)
        val subtitle = when {
            !editable -> "Read only during Play"
            doc.selected.size > 1 -> "${doc.selected.size} selected · primary"
            e.group.isNotEmpty() -> e.group
            else -> "Game Object  ·  #${e.id}"
        }
        text(subtitle, x + 63, y + 29, width - 105, Ink.MUTED, 12)
        if (editable && hit(x + 56, y, width - 102, 38)) later { app.rename() }
        if (button(if (e.locked) "lock" else "lock-open", "Lock scene picking", end - 41, y + 3,
                active = e.locked, enabled = editable, size = 16)) later { doc.edit { e.locked = !e.locked } }
        y += 50
        components(e)
        if (editable && push("Add Component", "plus", x + 14, y + 7, width - 28, step)) later { addComponent(e) }
        height = y + step + 26 - top
        clip(null)
    }
    fun section(title: String, icon: String, color: Int, remove: (() -> Unit)? = null): Boolean = with(ui) {
        val open = title !in closed
        fill(x, y, width, step + 2, Ink.BAR)
        fill(x, y, width, 1, Ink.BASE)
        val cy = y + step / 2 + 1
        icon(if (open) "chevron-down" else "chevron-right", x + 16, cy, 14)
        icon(icon, x + 39, cy, 17, color)
        text(title, x + 56, cy, width - 100, Ink.TEXT, 13, true)
        if (hit(x, y, width - 45, step)) later { if (!closed.add(title)) closed.remove(title) }
        if (remove != null && button("ellipsis", "Component actions", end - 39, cy - 15, enabled = editable)) later {
            menu(listOf(Option("Remove $title", "trash-2") { doc.edit(remove) }))
        }
        y += step + 2 + if (open) 7 else 0
        open
    }
    private fun value(left: Int, size: Int, string: String, prefix: String = "", color: Int = Ink.MUTED,
                      icon: String = "", choose: () -> Unit) = with(ui) {
        val cy = y + step / 2
        val over = editable && hover(left, y + 2, size, step - 4)
        card(left, y + 3, size, step - 6, if (over) Ink.HOVER else Ink.BACK)
        if (prefix.isNotEmpty()) text(prefix, left + 9, cy, 17, color, 12, true)
        if (icon.isNotEmpty()) icon(icon, left + 15, cy, 14, color)
        val pad = if (prefix.isEmpty() && icon.isEmpty()) 9 else 28
        text(string, left + pad, cy, size - pad - 7, Ink.TEXT, 12)
        if (over && pointer.click) later(choose)
    }
    private val at get() = x + width * 34 / 100
    private val space get() = end - at - 14
    private fun label(key: String) = ui.text(key, x + 16, y + step / 2, at - x - 19, Ink.SOFT, 12)
    fun field(name: String, current: String, set: (String) -> Unit) {
        label(name)
        value(at, space, current.ifBlank { "None" }) { app.ask(name, current) { v -> doc.edit { set(v) } } }
        y += step
    }
    fun number(name: String, current: Float, set: (Float) -> Unit) = field(name, fmt(current)) { set(it.toFloat()) }
    fun pair(name: String, a: Float, b: Float, prefix: String = "XY", set: (Float, Float) -> Unit) {
        label(name)
        val half = (space - 6) / 2
        value(at, half, fmt(a), prefix.take(1), Ink.RED) {
            app.ask("$name ${prefix.first()}", fmt(a)) { doc.edit { set(it.toFloat(), b) } }
        }
        value(at + half + 6, half, fmt(b), prefix.takeLast(1), Ink.GREEN) {
            app.ask("$name ${prefix.last()}", fmt(b)) { doc.edit { set(a, it.toFloat()) } }
        }
        y += step
    }
    fun toggle(name: String, current: Boolean, set: (Boolean) -> Unit) = with(ui) {
        label(name)
        val cy = y + step / 2
        card(at, cy - 9, 18, 18, if (current) Ink.ACCENT else Ink.EDGE)
        if (current) icon("check", at + 9, cy, 14, Ink.WHITE)
        if (editable && hit(x, y, width - 8, step)) later { doc.edit { set(!current) } }
        y += step
    }
    fun <T> choice(name: String, current: T, types: List<T>, set: (T) -> Unit) {
        label(name)
        value(at, space, current.toString(), icon = "chevron-down") {
            ui.menu(types.map { Option(it.toString(), if (it == current) "check" else "circle") { doc.edit { set(it) } } })
        }
        y += step
    }
    fun asset(name: String, file: String, extensions: Set<String>, set: (String) -> Unit) {
        label(name)
        value(at, space, file.substringAfterLast('/').ifEmpty { "None" }, icon = "file-box", color = Ink.BLUE) {
            val files = app.browser.files.filter { it.substringAfterLast('.').lowercase() in extensions }
            ui.menu(listOf(Option("None", "x") { doc.edit { set("") } }) + files.map {
                Option(it, "file") { doc.edit { set(it) } }
            })
        }
        y += step
    }
    fun color(name: String, rgba: String, set: (String) -> Unit) {
        label(name)
        ui.card(at, y + 5, space - 37, step - 10, rgba.take(6).toInt(16))
        ui.icon("pipette", end - 28, y + step / 2, 16)
        if (editable && ui.hit(at, y, space, step)) ui.later { app.ask("$name (RRGGBBAA)", rgba) { doc.edit { set(it) } } }
        y += step
    }
    fun action(name: String, icon: String, click: () -> Unit) {
        if (editable && ui.push(name, icon, x + 15, y + 3, width - 30, step - 4)) ui.later(click)
        y += step
    }
    fun <T : Any> data(name: String, current: T, set: (T) -> Unit) = action("Edit $name data", "file-json") {
        app.ask(name, Codec.encode(current), true) { doc.edit { set(Codec.read(current.javaClass, it)) } }
    }
    fun gap() { y += 9 }
    private fun fmt(value: Float) = if (value % 1f == 0f && abs(value) < 1e8f) value.toInt().toString() else value.toString()
}
