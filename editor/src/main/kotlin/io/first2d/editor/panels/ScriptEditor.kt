package io.first2d.editor.panels

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input.Keys
import com.badlogic.gdx.utils.Align
import io.first2d.editor.Studio
import io.first2d.editor.model.ScriptFile
import io.first2d.editor.ui.Area
import io.first2d.editor.ui.Ink
import io.first2d.editor.ui.Ui
import io.first2d.project.Archive
import io.first2d.project.atomicWrite
import java.io.File

/**
 * Full-window Lua editor.
 *
 * It is a modal over the scene rather than a dock panel because typing needs every key and the
 * canvas keyboard routes to a focused text field only, never to a hidden one. While it is open the
 * studio treats it like a menu: shortcuts are suppressed, the scene is not editable and Play cannot
 * start, so a script can never be half-saved while the game runs it.
 */
class ScriptEditor(val app: Studio) {
    private val ui get() = app.ui
    var file: ScriptFile? = null
        private set
    var scrollRow = 0
        private set
    var scrollColumn = 0
        private set
    private var caretBlink = 0f
    private var message = ""
    /** The completion list as it was last drawn, so a click can pick from it. */
    var completions: List<io.first2d.editor.model.Hint> = emptyList()
        private set
    private var chosen = 0
    /** Diagnostics for the current buffer, recomputed only when the text changes. */
    var diagnostics: List<io.first2d.editor.model.Diagnostic> = emptyList()
        private set
    private var analysed = ""

    val isOpen get() = file != null
    val path get() = file?.path ?: ""

    fun open(path: String) {
        val root = app.store.assets
        val target = root.resolve(path).canonicalFile
        // A path from the asset index must not escape the assets directory.
        require(target.startsWith(root.canonicalFile)) { "Script path is outside the project: $path" }
        require(target.isFile) { "No such script: $path" }
        require(target.length() <= ScriptFile.MAX_CHARACTERS) { "Script exceeds 256 KiB" }
        val existing = file
        if (existing != null && existing.path == path) return
        if (existing != null && existing.dirty) { message = "Save or revert ${existing.path} first"; return }
        val text = target.readText()
        ScriptFile.validate(text)?.let { message = it; return }
        close()
        file = ScriptFile(path, text)
        message = ""
    }

    fun close() { file = null; scrollRow = 0; scrollColumn = 0; message = "" }

    fun save(): Boolean {
        val current = file ?: return false
        ScriptFile.validate(current.text)?.let { message = it; return false }
        var wrote = false
        app.attempt {
            val root = app.store.assets.canonicalFile
            val target = root.resolve(current.path).canonicalFile
            require(target.startsWith(root)) { "Script path is outside the project" }
            atomicWrite(target, current.text.toByteArray())
            current.saved()
            app.browser.refresh()
            wrote = true
        }
        message = if (wrote) "Saved ${current.path}" else "Could not save ${current.path}"
        return wrote
    }

    fun revert(): Boolean {
        val current = file ?: return false
        current.revert()
        message = "Reverted ${current.path}"
        return true
    }

    /** Keeps a click on the canvas from moving the caret behind a scrim. */
    fun handleKey(key: Int, typed: Char): Boolean {
        val current = file ?: return false
        hideMenu()
        when (key) {
            Keys.ESCAPE, Keys.BACK -> if (current.dirty) message = "Save or revert before closing" else close()
            Keys.UP -> current.moveRow(-1)
            Keys.DOWN -> current.moveRow(1)
            Keys.LEFT -> if (current.column == 0) current.caret(current.row - 1, current.line(current.row - 1).length) else current.moveColumn(-1)
            Keys.RIGHT -> if (current.column >= current.line(current.row).length) current.caret(current.row + 1, 0) else current.moveColumn(1)
            Keys.HOME -> current.home()
            Keys.END -> current.end()
            Keys.PAGE_UP -> current.moveRow(-VISIBLE_LINES)
            Keys.PAGE_DOWN -> current.moveRow(VISIBLE_LINES)
            Keys.TAB -> if (!complete(current)) current.insert("    ")
            Keys.ENTER, Keys.NUMPAD_ENTER -> current.newline()
            Keys.BACKSPACE, Keys.DEL -> current.backspace()
            Keys.FORWARD_DEL -> current.delete()
            else -> if (typed.code >= 32 && typed != '\u007f') current.insert(typed.toString())
        }
        caretBlink = 0f
        revealCaret()
        refreshCompletions()
        return true
    }

    fun handleShortcut(key: Int, ctrl: Boolean, shift: Boolean): Boolean {
        val current = file ?: return false
        if (!ctrl) return false
        when (key) {
            Keys.S -> save()
            Keys.Z -> if (shift) current.redoEdit() else current.undoEdit()
            Keys.Y -> current.redoEdit()
            Keys.W -> if (current.dirty) message = "Save or revert before closing" else close()
        }
        revealCaret()
        return true
    }

    /**
     * Replaces the identifier under the caret with the best completion. Returns false when there is
     * nothing to complete, so TAB still indents in the common case.
     */
    private fun complete(current: io.first2d.editor.model.ScriptFile): Boolean {
        val line = current.line(current.row)
        val token = io.first2d.editor.model.ScriptHints.tokenAt(line, current.column)
        if (token.isEmpty()) return false
        val options = io.first2d.editor.model.ScriptHints.completions(token)
        if (options.isEmpty()) return false
        val pick = options.getOrNull(chosen) ?: options.first()
        val start = current.column - token.length
        // Insert the argument list only when the caret is not already inside one.
        val insert = if (io.first2d.editor.model.ScriptHints.closedAt(line, current.column)) pick.name
        else pick.name + pick.signature.substringAfter('(')
        current.replaceRange(start, current.column, insert)
        chosen = 0
        message = pick.summary
        refreshCompletions()
        return true
    }

    /** Diagnostics for the open buffer, recomputed only when its text actually changed. */
    fun analyse(): List<io.first2d.editor.model.Diagnostic> {
        val text = file?.text ?: return emptyList()
        if (text != analysed) {
            analysed = text
            diagnostics = io.first2d.editor.model.ScriptHints.diagnose(text)
        }
        return diagnostics
    }

    private fun refreshCompletions() {
        val current = file ?: run { completions = emptyList(); return }
        val token = io.first2d.editor.model.ScriptHints.tokenAt(current.line(current.row), current.column)
        completions = if (token.isEmpty()) emptyList() else io.first2d.editor.model.ScriptHints.completions(token)
        if (completions.isEmpty()) chosen = 0
    }

    private fun revealCaret() {
        val current = file ?: return
        if (current.row < scrollRow) scrollRow = current.row
        if (current.row > scrollRow + VISIBLE_LINES - 1) scrollRow = current.row - VISIBLE_LINES + 1
        scrollRow = scrollRow.coerceIn(0, maxOf(0, current.lineCount - 1))
        if (current.column < scrollColumn) scrollColumn = current.column
        if (current.column > scrollColumn + VISIBLE_COLUMNS - 2) scrollColumn = current.column - VISIBLE_COLUMNS + 2
        scrollColumn = scrollColumn.coerceAtLeast(0)
    }

    /** A click anywhere in the modal moved the caret, so no widget behind it should react. */
    private fun hideMenu() = app.ui.closeMenu()

    fun draw(a: Area) = with(ui) {
        val current = file ?: return@with
        val problems = analyse()
        caretBlink += Gdx.graphics.deltaTime
        fill(0, 0, w, h, 0x0a0c11, .92f)
        val pad = if (w < 700) 10 else 22
        val area = Area(pad, pad, w - pad * 2, h - pad * 2)
        fill(area.x, area.y, area.w, area.h, Ink.BACK)
        border(area.x, area.y, area.w, area.h, Ink.EDGE)
        val bar = 44
        icon("file-code-2", area.x + 22, area.y + bar / 2, 17, Ink.BLUE)
        text(current.path, area.x + 40, area.y + bar / 2, area.w - 300, Ink.TEXT, 14, true)
        if (current.dirty) text("●", area.x + 10, area.y + bar / 2, 14, Ink.BLUE, 13)
        var rx = area.end - 12
        if (button("x", "Close   Esc", rx - 26, area.y + bar / 2 - 13, size = 17)) later {
            if (current.dirty) message = "Save or revert before closing" else close()
        }
        rx -= 34
        if (button("rotate-ccw", "Revert to the file on disk", rx - 26, area.y + bar / 2 - 13,
                size = 17, enabled = current.dirty)) later { revert() }
        rx -= 34
        if (button("save", "Save   Ctrl+S", rx - 26, area.y + bar / 2 - 13, size = 17,
                color = if (current.dirty) Ink.BLUE else Ink.SOFT)) later { save() }
        rx -= 34
        if (button("keyboard", "Edit with keyboard", rx - 26, area.y + bar / 2 - 13, size = 17)) later {
            app.ask("Edit ${current.path}", current.text, true) { text ->
                current.replaceAll(text)
                refreshCompletions()
                revealCaret()
            }
        }
        fill(area.x, area.y + bar, area.w, 1, Ink.EDGE)
        val status = when {
            message.isNotEmpty() -> message
            current.dirty -> "Unsaved changes"
            problems.isNotEmpty() -> "${problems.size} problem${if (problems.size == 1) "" else "s"} · Tab completes"
            else -> "${current.lineCount} lines · Ctrl+Z undo · Tab completes"
        }
        text(status, area.x + 16, area.bottom - 14, area.w - 200, if (message.isEmpty()) Ink.MUTED else Ink.BLUE, 12)
        text("Ln ${current.row + 1}, Col ${current.column + 1}", area.end - 150, area.bottom - 14, 134,
            Ink.MUTED, 12, align = Align.right)
        val gutter = if (area.w < 520) 34 else 44
        val body = Area(area.x, area.y + bar + 1, area.w, area.h - bar - 30)
        val lineHeight = LINE
        clip(body)
        fill(body.x, body.y, gutter, body.h, Ink.BAR)
        val visible = kotlin.math.min(kotlin.math.max(1, body.h / lineHeight), VISIBLE_LINES)
        for (i in 0 until visible) {
            val index = scrollRow + i
            if (index >= current.lineCount) break
            val y = body.y + 8 + i * lineHeight
            val active = index == current.row
            if (active) fill(body.x, y - 2, body.w, lineHeight, Ink.CARD, .8f)
            // A line with a problem is marked in the gutter, so an error is visible without
            // opening the console or scrolling to a message.
            val flag = problems.firstOrNull { it.row == index }
            text("${index + 1}", body.x + 6, y + lineHeight / 2 - 4, gutter - 12,
                when {
                    flag?.fatal == true -> 0xff6b6b
                    flag != null -> Ink.GOLD
                    active -> Ink.BLUE
                    else -> Ink.MUTED
                }, 12)
            val line = current.line(index)
            val shown = if (line.length > scrollColumn) line.substring(scrollColumn) else ""
            val color = if (current.isComment(index)) Ink.MUTED else Ink.TEXT
            text(shown, body.x + gutter + 8, y + lineHeight / 2 - 4, body.w - gutter - 16, color, 13)
            // The caret is a one-pixel rule at the text column, not a glyph that can wrap.
            if (active && caretBlink % 1.06f < .55f) {
                val cx = body.x + gutter + 8 + (current.column - scrollColumn).coerceAtLeast(0) * CHAR
                fill(cx, y - 1, 2, lineHeight - 4, Ink.BLUE)
            }
        }
        clip(null)
        // The first problem spelled out, because a coloured line number alone is a puzzle.
        if (problems.isNotEmpty()) {
            val first = problems.first()
            text("Ln ${first.row + 1}: ${first.message}", area.x + 16, area.bottom - 14, area.w - 220,
                if (first.fatal) 0xff6b6b else Ink.GOLD, 12)
        } else {
            text("Tap a line to place the caret · Tab completes · Esc closes",
                body.x + 12, area.bottom - 14, body.w - 24, Ink.MUTED, 11)
        }
        // Completion popup, anchored under the caret's line and never off the right edge.
        val options = completions.take(6)
        if (options.isNotEmpty() && current.line(current.row).isNotEmpty()) {
            val rowOnScreen = current.row - scrollRow
            val popY = (body.y + 8 + rowOnScreen * lineHeight - options.size * 22 - 6)
                .coerceAtLeast(body.y + 4)
            val popW = 300
            val popX = (body.x + gutter + 20).coerceAtMost((area.end - popW - 8).coerceAtLeast(body.x))
            val popH = options.size * 22 + 8
            clip(null)
            card(popX, popY, popW, popH, 0x141922ff)
            border(popX, popY, popW, popH, Ink.EDGE)
            for ((i, hint) in options.withIndex()) {
                val oy = popY + popH - 8 - (i + 1) * 22
                if (i == chosen) fill(popX + 4, oy, popW - 8, 20, Ink.SELECT)
                text(hint.name, popX + 12, oy + 10, 110, if (i == chosen) Ink.WHITE else Ink.TEXT, 12, true)
                text(hint.signature, popX + 118, oy + 10, popW - 130, Ink.MUTED, 11)
            }
        }
    }

    /**
     * Pointer handling is separate from [draw] so the studio can route clicks before the panels see
     * them: the editor is modal, so a click anywhere in it must not also select something behind it.
     */
    fun click(x: Int, y: Int) {
        val current = file ?: return
        val pad = if (ui.w < 700) 10 else 22
        val area = Area(pad, pad, ui.w - pad * 2, ui.h - pad * 2)
        val gutter = if (area.w < 520) 34 else 44
        val bodyTop = area.y + 45
        val row = scrollRow + ((y - bodyTop - 8) / LINE).coerceAtLeast(0)
        val column = scrollColumn + ((x - area.x - gutter - 8) / CHAR).coerceAtLeast(0)
        if (x < area.x + gutter) current.caret(row, 0) else current.caret(row, column)
        caretBlink = 0f
    }

    companion object {
        const val LINE = 20
        const val CHAR = 8
        const val VISIBLE_LINES = 22
        const val VISIBLE_COLUMNS = 96
    }
}

/** Files the browser offers to open with the script editor. */
fun isScript(path: String) = path.substringAfterLast('.', "").lowercase() in setOf("lua", "json", "frag")

/** The reason a path cannot be opened, or null. Used by the browser before it offers Edit. */
fun scriptBlocker(root: File, path: String): String? {
    val target = runCatching { root.resolve(path).canonicalFile }.getOrNull() ?: return "Bad path"
    if (!target.startsWith(root.canonicalFile)) return "Outside the project"
    if (!target.isFile) return "Missing"
    if (target.length() > ScriptFile.MAX_CHARACTERS) return "Larger than 256 KiB"
    Archive.checkPath("assets/$path")
    return null
}

/** Ui helper so a panel can ask for the editor without reaching through Studio internals. */
fun Ui.openScript(app: Studio, path: String) {
    val blocker = scriptBlocker(app.store.assets, path)
    if (blocker != null) app.report("Cannot edit $path: $blocker") else app.scriptEditor.open(path)
}
