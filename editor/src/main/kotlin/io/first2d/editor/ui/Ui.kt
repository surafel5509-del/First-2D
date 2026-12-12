package io.first2d.editor.ui

import com.badlogic.gdx.utils.Align
import kotlin.math.*

class Option(val title: String, val icon: String, val action: () -> Unit)

/** Handle actions after ending the batch. No widget can destroy resources while a panel iterates. */
class Ui(val pointer: Pointer) : Canvas() {
    private var pending: (() -> Unit)? = null
    private var hint = ""
    private var hintSince = 0L
    private var hovered = ""
    private var options = emptyList<Option>()
    private var mx = 0
    private var my = 0
    var blocked = false
    val menuOpen get() = options.isNotEmpty()
    private val scrolls = HashMap<String, Int>()
    private var origin = 0
    var touch = false
    val row get() = if (touch) 38 else 31
    fun hover(x: Int, y: Int, width: Int, height: Int) = !blocked &&
        pointer.x >= x && pointer.x < x + width && pointer.y >= y && pointer.y < y + height &&
        clip?.contains(pointer.x, pointer.y) != false
    fun hover(area: Area) = hover(area.x, area.y, area.w, area.h)
    fun hit(x: Int, y: Int, width: Int, height: Int) = pointer.click && hover(x, y, width, height)
    fun later(action: () -> Unit) { pending = action; pointer.consumed = true }
    fun menu(items: List<Option>, x: Int = pointer.x, y: Int = pointer.y) {
        mx = x; my = y; options = items; scrolls["@menu"] = 0
    }
    fun closeMenu() { options = emptyList() }
    fun hint(label: String) { hovered = label }
    fun button(name: String, label: String, x: Int, y: Int, active: Boolean = false,
               color: Int = Ink.SOFT, width: Int = 31, height: Int = 30, size: Int = 17, enabled: Boolean = true): Boolean {
        val over = enabled && hover(x, y, width, height)
        if (over) hint(label)
        if (active || over) card(x, y, width, height, if (active) Ink.SELECT else Ink.HOVER)
        icon(name, x + width / 2, y + height / 2, size, when { !enabled -> Ink.DIM; active -> Ink.BLUE; over -> Ink.WHITE; else -> color })
        return over && pointer.click
    }
    fun push(label: String, icon: String, x: Int, y: Int, width: Int, height: Int = 32, main: Boolean = false): Boolean {
        val over = hover(x, y, width, height)
        card(x, y, width, height, if (main) { if (over) 0x5594ff else Ink.ACCENT } else if (over) Ink.HOVER else Ink.EDGE)
        val pad = if (icon.isEmpty()) 0 else 20
        if (pad > 0) icon(icon, x + max(15, (width - label.length * 7) / 2 - 6), y + height / 2, 16, Ink.WHITE)
        text(label, x + pad, y + height / 2, width - pad, Ink.TEXT, 13, true, Align.center)
        return over && pointer.click
    }
    fun search(value: String, placeholder: String, x: Int, y: Int, width: Int): Boolean {
        card(x, y, width, row - 3, Ink.BACK)
        icon("search", x + 15, y + (row - 3) / 2, 15, Ink.MUTED)
        text(value.ifEmpty { placeholder }, x + 30, y + (row - 3) / 2, width - 36,
            if (value.isEmpty()) Ink.MUTED else Ink.TEXT, 12)
        return hit(x, y, width, row - 3)
    }
    fun resetScroll(id: String) { scrolls[id] = 0 }
    fun scroll(id: String, area: Area, content: Int, swipe: Boolean = true): Int {
        val limit = (content - area.h).coerceAtLeast(0)
        var value = scrolls[id] ?: 0
        val p = pointer
        if (hover(area)) {
            value += (p.wheel * row * 1.8f).toInt()
            if (limit > 0 && p.pressed && p.capture.isEmpty() && (swipe || p.x >= area.end - 12)) {
                p.capture = "scroll$id"; origin = value
            }
        }
        if (p.capture == "scroll$id" && p.moved) {
            value = if (p.startX >= area.end - 12) origin + p.dy * content / max(1, area.h) else origin - p.dy
        }
        value = value.coerceIn(0, limit)
        scrolls[id] = value
        if (limit > 0 && area.h > 0) {
            val length = max(18, (area.h.toFloat() / content * area.h).toInt())
            fill(area.end - 4, area.y + ((area.h - length) * (value.toFloat() / limit)).toInt(), 3, length, Ink.DIM)
        }
        return value
    }
    fun begin() {
        pointer.begin(); hovered = ""; blocked = menuOpen
        beginBatch()
    }
    fun finish() {
        blocked = false
        if (menuOpen) popup()
        if (hovered != hint) { hint = hovered; hintSince = System.currentTimeMillis() }
        if (hint.isNotEmpty() && !touch && !menuOpen && System.currentTimeMillis() - hintSince > 550) {
            val width = min(w, hint.length * 7 + 26)
            val x = min(w - width, pointer.x + 12); val y = min(h - 28, pointer.y + 18)
            card(x, y, width, 26, Ink.BASE)
            text(hint, x + 8, y + 13, width - 12, Ink.TEXT, 12)
        }
        endBatch()
        val action = pending
        pending = null
        pointer.end()
        action?.invoke()
    }
    private fun popup() {
        val width = min(258, w - 12)
        val total = row * options.size + 10
        val height = min(h - 22, total)
        val x = mx.coerceIn(5, w - width - 5)
        val y = my.coerceIn(5, h - height - 5)
        val area = Area(x, y, width, height)
        card(x - 4, y, width + 8, height + 6, 0x08090a, .38f)
        card(x - 1, y - 1, width + 2, height + 2, Ink.HOVER)
        card(x, y, width, height, Ink.BAR)
        clip(area)
        var top = y + 5 - scroll("@menu", area, total)
        for (item in options) {
            if (hover(x + 4, top, width - 8, row)) {
                card(x + 4, top, width - 8, row, Ink.SELECT)
                if (pointer.click) { closeMenu(); later(item.action) }
            }
            icon(item.icon, x + 24, top + row / 2, 16)
            text(item.title, x + 45, top + row / 2, width - 54)
            top += row
        }
        clip(null)
        if (pointer.click && !hover(area)) closeMenu()
    }
}
