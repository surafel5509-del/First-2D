package dev.first2d.engine.save

/**
 * Small typed key-value blob that survives scene loads and app restarts. Keys are snake_case and at
 * most 32 characters; values are numbers, flags or short text. The encoded form is plain UTF-8 lines
 * so a host can store it in preferences or a tiny file without a JSON dependency.
 */
data class SaveData private constructor(val version: Int, val entries: Map<String, String>) {
    fun number(key: String, default: Float = 0f): Float = entries[key]?.removePrefix(NUMBER)?.toFloatOrNull() ?: default
    fun flag(key: String, default: Boolean = false): Boolean = when (entries[key]?.removePrefix(FLAG)) {
        "1" -> true; "0" -> false; else -> default
    }
    fun text(key: String, default: String = ""): String = entries[key]?.let { if (it.startsWith(TEXT)) it.removePrefix(TEXT).unescape() else default } ?: default
    fun has(key: String) = key in entries
    val size get() = entries.size

    fun with(key: String, value: Float): SaveData = put(key, NUMBER, validateNumber(value))
    fun with(key: String, value: Boolean): SaveData = put(key, FLAG, if (value) "1" else "0")
    fun with(key: String, value: String): SaveData = put(key, TEXT, validateText(value).escape())
    fun without(key: String): SaveData = SaveData(version, entries - key)

    private fun put(key: String, prefix: String, value: String): SaveData {
        validateKey(key)
        require(entries.size < MAX_KEYS || key in entries) { "A save holds at most $MAX_KEYS keys." }
        val result = SaveData(version, entries + (key to prefix + value))
        require(result.encode().length <= MAX_CHARS) { "Save data exceeds $MAX_CHARS characters." }
        return result
    }

    fun encode(): String = buildString { append(HEADER).append(version).append('\n'); entries.forEach { (k, v) -> append(k).append('=').append(v).append('\n') } }

    companion object {
        const val VERSION = 1
        const val MAX_KEYS = 128
        const val MAX_CHARS = 8_192
        const val MAX_VALUE = 256
        private const val HEADER = "first2d-save:"
        private const val NUMBER = "n:"
        private const val FLAG = "b:"
        private const val TEXT = "s:"
        private val KEY = Regex("[a-z0-9_]{1,32}")
        val EMPTY = SaveData(VERSION, emptyMap())

        fun isValidKey(key: String) = KEY.matches(key)
        private fun validateKey(key: String) { require(isValidKey(key)) { "Save keys use 1–32 lower-case letters, digits or underscores." } }
        private fun validateNumber(value: Float): String { require(value.isFinite() && value in -1e9f..1e9f) { "Saved numbers must be finite." }; return value.toString() }

        private fun validateText(value: String): String {
            require(value.length <= MAX_VALUE && value.none { it.isISOControl() && it != '\n' }) { "Saved text is limited to $MAX_VALUE printable characters." }
            return value
        }
        private fun String.escape() = buildString(length + 8) {
            for (c in this@escape) when (c) {
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                else -> append(c)
            }
        }
        private fun String.unescape(): String {
            val out = StringBuilder(length)
            var i = 0
            while (i < length) {
                val c = this[i]
                if (c == '\\') {
                    require(i + 1 < length) { "Malformed text." }
                    when (this[i + 1]) { 'n' -> out.append('\n'); '\\' -> out.append('\\'); else -> throw IllegalArgumentException("Malformed text.") }
                    i += 2
                } else { out.append(c); i++ }
            }
            return out.toString()
        }

        /** Parse an encoded blob. Unknown versions, bad keys and oversize input are rejected. */
        fun decode(text: String): SaveData {
            require(text.length <= MAX_CHARS + 128) { "Save data is too large." }
            val lines = text.split('\n')
            val header = lines.first()
            require(header.startsWith(HEADER)) { "Not a First2D save." }
            val version = header.removePrefix(HEADER).toIntOrNull() ?: throw IllegalArgumentException("Unknown save version.")
            require(version in 1..VERSION) { "Save version $version is newer than this engine." }
            val entries = LinkedHashMap<String, String>()
            for (line in lines.drop(1)) {
                if (line.isEmpty()) continue
                val eq = line.indexOf('=')
                require(eq > 0 && entries.size < MAX_KEYS) { "Malformed save entry." }
                val key = line.substring(0, eq)
                validateKey(key)
                val value = line.substring(eq + 1)
                require(value.length <= MAX_VALUE * 2 + 4) { "Malformed save value." }
                when {
                    value.startsWith(NUMBER) -> validateNumber(value.removePrefix(NUMBER).toFloatOrNull() ?: throw IllegalArgumentException("Malformed number."))
                    value.startsWith(FLAG) -> require(value.removePrefix(FLAG) == "0" || value.removePrefix(FLAG) == "1") { "Malformed flag." }
                    value.startsWith(TEXT) -> value.removePrefix(TEXT).unescape()
                    else -> throw IllegalArgumentException("Malformed save value.")
                }
                entries[key] = value
            }
            return SaveData(version, entries)
        }
    }
}

/** Mutable store used by the running game. [modified] flips on the first write so hosts can persist lazily. */
class SaveStore(initial: SaveData = SaveData.EMPTY) {
    var data: SaveData = initial
        private set
    var modified: Boolean = false
        private set
    var writes = 0L
        private set

    fun number(key: String, default: Float = 0f) = data.number(key, default)
    fun flag(key: String, default: Boolean = false) = data.flag(key, default)
    fun text(key: String, default: String = "") = data.text(key, default)

    fun setNumber(key: String, value: Float): Boolean = update { it.with(key, value) }
    fun setFlag(key: String, value: Boolean): Boolean = update { it.with(key, value) }
    fun setText(key: String, value: String): Boolean = update { it.with(key, value) }
    fun erase(key: String): Boolean = update { it.without(key) }

    private inline fun update(change: (SaveData) -> SaveData): Boolean = try {
        data = change(data); modified = true; writes++; true
    } catch (_: IllegalArgumentException) { false }

    fun clear() { data = SaveData.EMPTY; modified = true }

    /** Encoded snapshot and acknowledgement of the modification. */
    fun snapshot(): String { modified = false; return data.encode() }

    fun load(text: String): Boolean = try { data = SaveData.decode(text); modified = false; true } catch (_: IllegalArgumentException) { false }
}
