package io.first2d.editor.model

/**
 * The Lua surface the runtime actually binds, described for the editor.
 *
 * This is a hand-kept table because the bindings live as lambdas inside `Scripts.install`, which
 * cannot be reflected. A suite asserts it stays in step with that file, so a binding added without
 * its entry here fails the build rather than quietly missing from autocomplete.
 */
class Hint(val name: String, val signature: String, val summary: String, val group: String)

/** A problem found in the buffer, with the position that caused it. */
class Diagnostic(val row: Int, val column: Int, val message: String, val fatal: Boolean)

object ScriptHints {
    val all: List<Hint> = listOf(
        Hint("update", "update(dt)", "Called every tick with the elapsed seconds.", "Lifecycle"),
        Hint("start", "start()", "Called once when the script attaches.", "Lifecycle"),
        Hint("collision", "collision(other, began)", "A body or sensor began or ended touching this one.", "Lifecycle"),
        Hint("event", "event(name)", "A message was emitted anywhere in the scene.", "Lifecycle"),

        Hint("held", "held(action)", "True while a bound action is held. e.g. \"left\".", "Input"),
        Hint("pressed", "pressed(action)", "True on the tick an action goes down.", "Input"),
        Hint("face", "face(direction)", "Flips the sprite to face -1 or 1.", "Input"),

        Hint("x", "x()", "World x of this entity.", "Transform"),
        Hint("y", "y()", "World y of this entity.", "Transform"),
        Hint("move", "move(x, y)", "Teleport this entity to a world position.", "Transform"),
        Hint("rotation", "rotation()", "Rotation in degrees.", "Transform"),
        Hint("rotate", "rotate(degrees)", "Sets the rotation in degrees.", "Transform"),
        Hint("scale", "scale()", "Uniform scale.", "Transform"),
        Hint("setScale", "setScale(value)", "Sets uniform scale on both axes.", "Transform"),

        Hint("velocity", "velocity(vx, vy)", "Sets the physics velocity.", "Physics"),
        Hint("velocityX", "velocityX()", "Current horizontal velocity.", "Physics"),
        Hint("velocityY", "velocityY()", "Current vertical velocity.", "Physics"),
        Hint("grounded", "grounded()", "True when a short probe under the feet hits something.", "Physics"),
        Hint("ray", "ray(dx, dy)", "Entity id hit along an offset, or 0.", "Physics"),

        Hint("play", "play(file)", "Plays a sound from the project assets.", "Audio"),
        Hint("score", "score(id, value)", "Sets a HUD widget's value, 0..1.", "UI"),
        Hint("text", "text(id, value)", "Sets a HUD widget's label.", "UI"),
        Hint("value", "value(id)", "Reads a HUD widget's value.", "UI"),

        Hint("spawn", "spawn(prefab, x, y)", "Creates a prefab copy; returns its id or 0.", "World"),
        Hint("destroy", "destroy(id)", "Removes an entity from the scene.", "World"),
        Hint("name", "name(id)", "The entity's name, or an empty string.", "World"),
        Hint("distance", "distance(id)", "Distance to another entity, or -1 when it is gone.", "World"),
        Hint("setEnabled", "setEnabled(id, on)", "Shows or hides an entity without destroying it.", "World"),
        Hint("isEnabled", "isEnabled(id)", "Whether an entity is enabled.", "World"),
        Hint("scene", "scene(name)", "Switches scene at the end of the tick.", "World"),
        Hint("emit", "emit(name, value)", "Broadcasts a message to every script.", "World"),

        Hint("burst", "burst(id, amount)", "Fires an emitter once.", "Effects"),
        Hint("setPlaying", "setPlaying(id, on)", "Starts or stops a continuous emitter.", "Effects"),
        Hint("follow", "follow(id)", "Points the camera at an entity; 0 releases it.", "Effects"),
        Hint("shake", "shake(amplitude, seconds)", "Shakes the camera by pixels for a duration.", "Effects"),
        Hint("setTimeScale", "setTimeScale(scale)", "Global simulation rate; 0 freezes, 1 is normal.", "Effects"),

        Hint("time", "time()", "Seconds of simulated time since the session began.", "Utility"),
        Hint("after", "after(delay, fn)", "Runs fn once after a delay.", "Utility"),
        Hint("every", "every(interval, fn)", "Runs fn repeatedly; returns a handle.", "Utility"),
        Hint("cancel", "cancel(handle)", "Cancels a timer from after() or every().", "Utility"),
        Hint("random", "random(min, max)", "A random float in the range.", "Utility"),
        Hint("log", "log(message)", "Writes a line to the console.", "Utility"),

        Hint("save", "save(key, value)", "Stores a primitive that survives a restart.", "Save"),
        Hint("load", "load(key)", "Reads a saved value, or nil.", "Save"),
        Hint("erase", "erase(key)", "Removes a saved key.", "Save"),
    ).sortedBy { it.name }

    private val byName = all.associateBy { it.name }

    fun hint(name: String): Hint? = byName[name]

    /** Everything whose name starts with [prefix], in a stable order, for the completion list. */
    fun completions(prefix: String): List<Hint> =
        if (prefix.isEmpty()) all else all.filter { it.name.startsWith(prefix) }

    /**
     * The identifier being typed at [column] in [line]. Returns the empty string when the caret is
     * not inside an identifier, and never crosses a delimiter, so `foo.bar` completes `bar` only.
     */
    fun tokenAt(line: String, column: Int): String {
        val upto = line.take(column.coerceIn(0, line.length))
        val start = upto.indexOfLast { !(it.isLetterOrDigit() || it == '_') } + 1
        val token = upto.substring(start)
        // A digit first is a number literal, not a call name.
        return if (token.firstOrNull()?.isDigit() == true) "" else token
    }

    /** Delimiters after the caret, so a completion can insert the argument list only once. */
    fun closedAt(line: String, column: Int): Boolean =
        line.drop(column.coerceIn(0, line.length)).trimStart().startsWith("(")

    // --- Diagnostics -------------------------------------------------------

    private val blockOpen = listOf("function", "if", "for", "while", "do")

    /**
     * Structural problems a parser would reject. Deliberately conservative: it reports an
     * unbalanced block or a call to a function that does not exist, and nothing stylistic, because
     * a false warning in an editor is worse than a missing one.
     */
    fun diagnose(text: String): List<Diagnostic> {
        val problems = ArrayList<Diagnostic>()
        val lines = text.split('\n')
        var depth = 0
        var openRow = 0
        var inLongString = false

        // A function the file defines itself is not an unknown global, so definitions are collected
        // before any call is judged, in either direction (a call may precede its definition).
        val defined = Regex("""function\s+([A-Za-z_][A-Za-z0-9_]*)""")
            .findAll(text).map { it.groupValues[1] }.toMutableSet()
        defined.addAll(Regex("""local\s+([A-Za-z_][A-Za-z0-9_]*)\s*=""").findAll(text).map { it.groupValues[1] })

        for ((index, raw) in lines.withIndex()) {
            val line = strip(raw, inLongString).also { inLongString = endsOpen(it, inLongString) }
            val words = line.split(Regex("[^A-Za-z_][^A-Za-z_0-9]*|\\s+")).filter { it.isNotEmpty() }
            // Under an `if`/`for`/`while`, a trailing `do`/`then` is part of the header, not a block.
            var opens = 0
            if (!inLongString) {
                for (word in words) {
                    when {
                        word == "function" -> opens++
                        word == "if" -> opens++
                        word == "for" || word == "while" -> opens++
                        word == "do" || word == "then" -> if (!headerHolds(words)) opens++
                        word == "end" -> opens--
                    }
                }
            }
            if (opens > 0) { if (depth == 0) openRow = index; depth += opens }
            else if (opens < 0) {
                depth += opens
                if (depth < 0) {
                    problems.add(Diagnostic(index, 0, "unexpected 'end'", true))
                    depth = 0
                }
            }
            reportUnknownCalls(line, index, defined, problems)
        }
        if (depth > 0) {
            problems.add(Diagnostic(openRow, 0, "missing 'end' (block opened here, never closed)", true))
        }
        return problems
    }

    /** True when the statement is a `for … do` / `while … do` / `if … then` header. */
    private fun headerHolds(words: List<String>): Boolean {
        val first = words.firstOrNull() ?: return false
        return first in setOf("for", "while", "if", "elseif")
    }

    private val LUA_KEYWORDS = setOf(
        "and", "break", "do", "else", "elseif", "end", "false", "for", "function", "goto",
        "if", "in", "local", "nil", "not", "or", "repeat", "return", "then", "true", "until", "while",
        "pairs", "ipairs", "print", "tostring", "tonumber", "type", "string", "table", "math", "self",
    )

    /**
     * Reports `name(` where [name] is a global call that this engine does not bind. A local
     * function, a method call (`a:b()`) and a table access (`t.f()`) are all left alone.
     */
    private fun reportUnknownCalls(
        line: String,
        row: Int,
        defined: Set<String>,
        into: MutableList<Diagnostic>,
    ) {
        val call = Regex("(^|[^A-Za-z0-9_.:])([A-Za-z_][A-Za-z0-9_]*)\\s*\\(")
        for (match in call.findAll(line)) {
            val name = match.groupValues[2]
            if (name in LUA_KEYWORDS || name in byName || name in defined) continue
            into.add(Diagnostic(row, match.range.first + match.groupValues[1].length,
                "'$name' is not an engine call; see the reference for the available functions", false))
        }
    }

    private fun strip(line: String, inLong: Boolean): String {
        if (inLong) return ""
        val comment = line.indexOf("--")
        return if (comment >= 0) line.substring(0, comment) else line
    }

    private fun endsOpen(line: String, wasIn: Boolean): Boolean {
        // `--[[` opens a long comment; `]]` closes it. Long strings use brackets too.
        val opens = line.contains("--[[") || line.contains("[[")
        if (wasIn) return !line.contains("]]")
        return opens && !line.contains("]]")
    }
}
