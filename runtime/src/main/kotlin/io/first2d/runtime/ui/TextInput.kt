package io.first2d.runtime.ui

import io.first2d.engine.Controls
import io.first2d.engine.GameEvent
import io.first2d.engine.Widget
import io.first2d.engine.WidgetKind
import io.first2d.engine.World

/**
 * Text entry for `WidgetKind.INPUT`. A field is focused by a touch or by `focus(id)`, accepts
 * characters through [typeChar], edits with [backspace]/[submit], and emits `ui` events carrying
 * the action (`submit`, `cancel`) so a script can react without polling.
 *
 * The buffer is bounded, so a stuck key or a hostile paste cannot grow the widget without end.
 */
class TextInput(private val world: World, private val controls: Controls) {
    /** Focused entity id, or zero when no field is active. */
    var focused = 0
        private set
    /** Text committed when the field took focus; cancel restores exactly this. */
    private var committed = ""
    var buffer = ""
        private set

    private val field: Widget? get() = world[focused]?.widget?.takeIf { it.kind == WidgetKind.INPUT }

    /** Focuses a field and seeds the buffer with its current text. Returns false if it is not a field. */
    fun focus(id: Int): Boolean {
        val widget = world[id]?.widget ?: return false
        if (widget.kind != WidgetKind.INPUT) return false
        // Re-focusing the active field restarts the edit from its committed text, which is what
        // every text field does; going through commit() would submit the abandoned buffer.
        if (id == focused) { commit(); } else commit()
        focused = id
        buffer = widget.text.take(MAX_LENGTH)
        committed = buffer
        widget.value = 1f
        // Focus itself marks the field active so a script can suppress movement immediately,
        // not only once the first character arrives.
        controls.set(FIELD_ACTION, true)
        return true
    }

    /** Moves the caret out of the field, keeping the typed text. */
    fun blur() {
        finish("submit")
    }

    /** Esc cancels: the typed text is discarded and the original is restored. */
    fun cancel() {
        finish("cancel")
    }

    private fun finish(action: String) {
        val widget = field ?: run { focused = 0; buffer = ""; return }
        val id = focused
        // Cancel rolls the widget back to what it showed before the edit began; the buffer copy
        // must not survive as the visible text.
        widget.text = if (action == "submit") buffer.take(MAX_LENGTH) else committed
        widget.value = 0f
        buffer = ""
        focused = 0
        controls.set(FIELD_ACTION, false)
        world.events.emit(GameEvent("ui", id, 0, action))
    }

    /** Switching focus keeps what was typed: the previous field is submitted, not dropped. */
    private fun commit() {
        val widget = field ?: return
        val id = focused
        widget.text = buffer.take(MAX_LENGTH)
        widget.value = 0f
        world.events.emit(GameEvent("ui", id, 0, "submit"))
    }

    /** Text currently in the editing buffer, for a caret or character counter. */
    val length get() = buffer.length

    /** Returns true when the field consumed the character. */
    fun typeChar(c: Char): Boolean {
        val widget = field ?: return false
        if (c.code < 0x20 || c.code == 0x7f) return false
        if (buffer.length >= MAX_LENGTH) return true
        buffer += c
        widget.text = buffer
        controls.set(FIELD_ACTION, true)
        return true
    }

    fun backspace(): Boolean {
        val widget = field ?: return false
        if (buffer.isNotEmpty()) buffer = buffer.dropLast(1)
        widget.text = buffer
        return true
    }

    fun submit(): Boolean {
        if (field == null) return false
        finish("submit")
        return true
    }

    fun isFocused(id: Int) = focused == id

    companion object {
        const val MAX_LENGTH = 256
        /** Action reported while a field has focus, so scripts can suppress movement. */
        const val FIELD_ACTION = "typing"
    }
}
