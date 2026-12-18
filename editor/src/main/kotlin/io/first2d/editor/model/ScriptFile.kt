package io.first2d.editor.model

/**
 * A Lua file open in the script editor.
 *
 * Editing text is not a document transaction: a script is a file on disk, not part of `project.json`,
 * so it keeps its own undo stack and its own dirty flag. [lines] is the editing surface and [text]
 * is the single string the save path writes, so the two can never disagree.
 */
class ScriptFile(val path: String, original: String) {
    val lines = ArrayList<String>()
    private val undo = ArrayDeque<List<String>>()
    private val redo = ArrayDeque<List<String>>()
    var row = 0
        private set
    var column = 0
        private set
    var dirty = false
        private set

    init {
        // Always end on a real line so the caret has somewhere to sit in an empty file.
        val parts = original.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        lines.addAll(parts)
        if (lines.isEmpty()) lines.add("")
    }

    var original = original.replace("\r\n", "\n").replace('\r', '\n')
        private set
    val text: String get() = lines.joinToString("\n")
    val lineCount: Int get() = lines.size
    fun line(i: Int): String = lines.getOrElse(i) { "" }
    fun canUndo() = undo.isNotEmpty()
    fun canRedo() = redo.isNotEmpty()

    /** Caret placement, clamped so neither index can point outside the buffer. */
    fun caret(row: Int, column: Int) {
        this.row = row.coerceIn(0, lines.lastIndex)
        this.column = column.coerceIn(0, lines[this.row].length)
    }

    fun moveRow(delta: Int) = caret(row + delta, column)
    fun moveColumn(delta: Int) = caret(row, column + delta)
    /** End of line, then start of line: one key does both, like most editors. */
    fun home() = caret(row, if (column == 0) 0 else 0)
    fun end() = caret(row, line(row).length)

    private fun snapshot() {
        undo.addLast(ArrayList(lines))
        while (undo.size > MAX_UNDO) undo.removeFirst()
        redo.clear()
        dirty = true
    }

    fun insert(value: String) {
        if (value.isEmpty()) return
        snapshot()
        val plain = value.replace("\n", "").replace("\r", "").replace("\t", "    ")
        val current = lines[row]
        lines[row] = current.substring(0, column) + plain + current.substring(column)
        column += plain.length
    }

    /** Replace the whole buffer as one undoable edit, for the native multiline editor. */
    fun replaceAll(value: String) {
        require(validate(value) == null) { validate(value) ?: "Invalid text" }
        val normalized = value.replace("\r\n", "\n").replace('\r', '\n')
        if (normalized == text) return
        snapshot()
        lines.clear()
        lines.addAll(normalized.split('\n'))
        caret(row, column)
    }

    /**
     * Replaces [start, end) on the current line with [value] and leaves the caret after it, as one
     * undo step. Completion and any future refactor uses this rather than replaying keypresses.
     */
    fun replaceRange(start: Int, end: Int, value: String) {
        val current = lines[row]
        val from = start.coerceIn(0, current.length)
        val to = end.coerceIn(from, current.length)
        if (from == to && value.isEmpty()) return
        snapshot()
        lines[row] = current.substring(0, from) + value + current.substring(to)
        column = from + value.length
    }

    /** Enter: splits the line at the caret. Indentation is not guessed; that belongs to a formatter. */
    fun newline() {
        snapshot()
        val current = lines[row]
        lines[row] = current.substring(0, column)
        lines.add(row + 1, current.substring(column))
        row += 1
        column = 0
    }

    /** Backspace at column 0 joins with the previous line. */
    fun backspace() {
        if (column == 0) {
            if (row == 0) return
            snapshot()
            val previous = lines[row - 1]
            lines[row - 1] = previous + lines[row]
            lines.removeAt(row)
            row -= 1
            column = previous.length
            return
        }
        snapshot()
        val current = lines[row]
        lines[row] = current.substring(0, column - 1) + current.substring(column)
        column -= 1
    }

    fun delete() {
        val current = lines[row]
        if (column >= current.length) {
            if (row == lines.lastIndex) return
            snapshot()
            lines[row] = current + lines[row + 1]
            lines.removeAt(row + 1)
            return
        }
        snapshot()
        lines[row] = current.substring(0, column) + current.substring(column + 1)
    }

    fun undoEdit(): Boolean {
        if (undo.isEmpty()) return false
        redo.addLast(ArrayList(lines))
        val previous = undo.removeLast()
        lines.clear(); lines.addAll(previous)
        dirty = true
        caret(row, column)
        return true
    }

    fun redoEdit(): Boolean {
        if (redo.isEmpty()) return false
        undo.addLast(ArrayList(lines))
        val next = redo.removeLast()
        lines.clear(); lines.addAll(next)
        dirty = true
        caret(row, column)
        return true
    }

    /** Accepts whatever is on screen: the file is the source of truth and the dirty flag clears. */
    fun saved() { original = text; dirty = false }

    fun revert() {
        if (!dirty) return
        lines.clear()
        lines.addAll(original.split('\n'))
        if (lines.isEmpty()) lines.add("")
        caret(row, column)
        dirty = false
    }

    /** Lua has no reserved word list worth colouring here; this only marks comments for scrolling. */
    fun isComment(i: Int) = line(i).trimStart().startsWith("--")

    companion object {
        const val MAX_UNDO = 128
        /** One screen of text; a script longer than this is a bug in the content, not the editor. */
        const val MAX_LINES = 4000
        const val MAX_CHARACTERS = 256 * 1024

        /** Returns a reason the text cannot be stored, or null when it is fine. */
        fun validate(text: String): String? = when {
            text.toByteArray().size > MAX_CHARACTERS -> "Script exceeds 256 KiB"
            text.count { it == '\n' } + 1 > MAX_LINES -> "Script exceeds $MAX_LINES lines"
            text.contains('\u0000') -> "Script contains a NUL byte"
            else -> null
        }
    }
}
