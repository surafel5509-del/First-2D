package io.first2d.editor.ui

import com.badlogic.gdx.utils.Align
import kotlin.math.min

/**
 * One searchable entry. [keywords] exists so a designer can find "add particle emitter" by typing
 * "fx", "spark" or "particle" without the menu title having to contain all of them.
 */
class Command(val title: String, val group: String, val icon: String, val keywords: String = "",
              val run: () -> Unit)

/**
 * A searchable launcher for every editor action, opened with Ctrl+K.
 *
 * Every pro editor has one because a menu tree hides its own features: the palette is how a tool
 * stays discoverable once it has more commands than fit on a toolbar. It is keyboard-only by
 * design (type, arrow, Enter) and never mutates the document itself; each [Command] runs through
 * the same `Studio` helpers a menu item uses, so undo and validation are unchanged.
 */
class CommandPalette {
    var open = false
        private set
    var query = ""
        private set
    /** Index into [results], clamped to what is on screen. */
    var cursor = 0
        private set

    private var source: List<Command> = emptyList()

    /** Ranked matches for the current query: prefix hits first, then substring, then keyword. */
    var results: List<Command> = emptyList()
        private set

    fun show(commands: List<Command>) {
        source = commands
        open = true
        query = ""
        cursor = 0
        refresh()
    }

    fun close() { open = false; query = ""; results = emptyList() }

    fun type(character: Char) {
        if (!open || character.code < 32) return
        query += character
        cursor = 0
        refresh()
    }

    fun backspace() {
        if (!open || query.isEmpty()) return
        query = query.dropLast(1)
        cursor = 0
        refresh()
    }

    fun move(delta: Int) {
        if (results.isEmpty()) return
        cursor = (cursor + delta).mod(results.size)
    }

    /** The command Enter would run, or null when nothing matches. */
    fun chosen(): Command? = results.getOrNull(cursor)

    private fun refresh() {
        val needle = query.trim().lowercase()
        results = if (needle.isEmpty()) source
        else source.mapNotNull { command ->
            rank(command, needle)?.let { it to command }
        }.sortedWith(compareBy({ it.first }, { it.second.title })).map { it.second }
        if (cursor >= results.size) cursor = (results.size - 1).coerceAtLeast(0)
    }

    /**
     * Lower is better, null means no match. Prefix beats word-prefix beats substring, and a keyword
     * hit ranks below a title hit so an obviously named command is never buried by a synonym.
     */
    private fun rank(command: Command, needle: String): Int? {
        val title = command.title.lowercase()
        if (title.startsWith(needle)) return 0
        if (title.split(' ', '·', '(', '/').any { it.startsWith(needle) }) return 1
        if (title.contains(needle)) return 2
        val hay = command.keywords.lowercase() + " " + command.group.lowercase()
        if (hay.contains(needle)) return 3
        return null
    }
}

/**
 * Draws the palette over whatever is behind it. Kept separate from [Ui] so the panel code reads as
 * layout, and so the same drawing can be reused by any host that has a Canvas.
 */
fun Ui.drawPalette(palette: CommandPalette) {
    if (!palette.open) return
    val previous = blocked
    blocked = true
    fill(0, 0, w, h, 0x000000, .52f)
    val width = min(w - 40, 620)
    val x = (w - width) / 2
    val top = h - min(h / 4, 150)
    val visible = palette.results.take(9)
    val height = 46 + visible.size.coerceAtLeast(1) * 34 + 10
    val y = top - height
    card(x, y, width, height, 0x11151eff)
    // Search row.
    icon("search", x + 22, top - 24, 17, Ink.BLUE)
    text(palette.query.ifEmpty { "Type a command…" }, x + 42, top - 24, width - 70,
        if (palette.query.isEmpty()) Ink.MUTED else Ink.TEXT, 15)
    fill(x, top - 45, width, 1, Ink.EDGE)
    if (visible.isEmpty()) {
        text("No matching command", x, y + height / 2 - 6, width, Ink.MUTED, 13, align = Align.center)
    }
    for ((index, command) in visible.withIndex()) {
        val itemY = top - 45 - (index + 1) * 34
        val active = index == palette.cursor
        if (active) card(x + 8, itemY + 4, width - 16, 30, Ink.SELECT)
        icon(command.icon, x + 28, itemY + 19, 15, if (active) Ink.WHITE else Ink.SOFT)
        text(command.title, x + 46, itemY + 19, width - 150, if (active) Ink.WHITE else Ink.TEXT, 13,
            active)
        text(command.group, x + width - 130, itemY + 19, 112, Ink.MUTED, 11, align = Align.right)
    }
    text("↑↓ select      Enter run      Esc close", x + 14, y + 16, width - 28, Ink.MUTED, 11)
    blocked = previous
}
