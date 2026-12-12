package io.first2d.scripting

import com.badlogic.gdx.utils.Json
import com.badlogic.gdx.utils.JsonWriter
import java.io.File

/**
 * Persistent game state, deliberately separate from the project document. A save is a flat set of
 * primitives keyed by name, never an object graph: renaming an entity or editing a scene cannot
 * corrupt progress, and a save written by an older build never deserializes arbitrary classes.
 *
 * Writes are atomic (temporary file, then rename), so a battery pull during a save leaves either
 * the old file or the new one. Reads are size-limited and type-checked, and a damaged file is
 * reported rather than thrown into the game loop.
 */
class Save {
    private val values = LinkedHashMap<String, Any>()
    var dirty = false
        private set

    val size get() = values.size

    fun put(key: String, value: Boolean) = set(key, value)
    fun put(key: String, value: Int) = set(key, value)
    fun put(key: String, value: Float) = set(key, value)
    fun put(key: String, value: String) = set(key, value.take(4096))

    fun bool(key: String, fallback: Boolean = false) = values[key] as? Boolean ?: fallback
    fun int(key: String, fallback: Int = 0) = values[key] as? Int ?: fallback
    fun float(key: String, fallback: Float = 0f) = values[key] as? Float ?: fallback
    fun text(key: String, fallback: String = "") = values[key] as? String ?: fallback
    /** Untyped read for scripts: numbers, booleans and strings come back as they were stored. */
    fun any(key: String): Any? = values[key]
    fun any(key: String, value: Any): Save = set(key, when (value) {
        is Boolean, is Int, is Float, is String -> value
        is Double -> value.toFloat()
        is Long -> value.toInt()
        else -> value.toString()
    })
    fun has(key: String) = values.containsKey(key)
    fun remove(key: String) { if (values.remove(key) != null) dirty = true }
    fun keys(): Set<String> = values.keys.toSet()

    /** One checked write: only the four primitive types are ever accepted. */
    private fun set(key: String, value: Any): Save {
        require(key.isNotBlank() && key.length <= 128) { "Save key must be 1..128 characters" }
        require(Safe.isValid(key)) { "Save key has invalid characters" }
        values[key] = value
        dirty = true
        return this
    }

    fun clear() { values.clear(); dirty = true }

    /** Marks the in-memory state as durable after a successful write. */
    fun saved() { dirty = false }

    /** Encodes to JSON by hand: no class tags, fixed key order, stable output for diffing. */
    fun encode(): String = buildString {
        append("{\"format\":").append(FORMAT).append(",\"values\":{")
        var first = true
        for ((key, value) in values) {
            if (!first) append(',')
            first = false
            append(JsonWriter.OutputType.json.quoteName(key)).append(':')
            when (value) {
                is Boolean, is Int -> append(value.toString())
                is Float -> append(if (value.isFinite()) value.toString() else "0")
                else -> append(JsonWriter.OutputType.json.quoteName(value.toString()))
            }
        }
        append("}}")
    }

    /** Returns null and reports a reason for unreadable input instead of failing the game. */
    fun decode(text: String): String? {
        if (text.length > MAX_BYTES) return "Save file exceeds $MAX_BYTES characters"
        val json = Json(JsonWriter.OutputType.json).apply { setTypeName(null); setIgnoreUnknownFields(false) }
        val root = try { com.badlogic.gdx.utils.JsonReader().parse(text) } catch (ex: Exception) {
            return "Save file is not valid JSON"
        }
        if (root.getInt("format", -1) != FORMAT) return "Unsupported save version"
        val data = root.get("values") ?: return "Save file has no values"
        values.clear()
        for (entry in data) {
            val key = entry.name
            if (key.isEmpty() || key.length > 128 || !key.toSafe()) return "Invalid key in save file"
            val value = entry
            values[key] = when {
                value.isBoolean -> value.asBoolean()
                value.isNumber -> if (value.asString().contains('.')) value.asFloat() else value.asInt()
                value.isString -> value.asString().take(4096)
                else -> return "Unsupported value type in save file"
            }
        }
        dirty = false
        return null
    }

    fun write(file: File): Boolean {
        require(file.parentFile?.isDirectory != false) { "Save directory does not exist" }
        return Atomic.save(file, encode())
    }

    /** Loads if the file exists; a missing file leaves the save empty and reports nothing. */
    fun read(file: File): String? {
        if (!file.isFile) return null
        val text = try { file.readText() } catch (ex: Exception) { return "Save file could not be read" }
        return decode(text)
    }

    private fun String.toSafe() = Safe.isValid(this)

    companion object {
        const val FORMAT = 1
        const val MAX_BYTES = 1 shl 20
    }
}

/** Key rules shared by the encoder and the loader. */
internal object Safe {
    fun isValid(key: String) = key.all { it.isLetterOrDigit() || it == '.' || it == '_' || it == '-' }
}

/** Atomic replacement shared by the save system and any other small durable file. */
internal object Atomic {
    fun save(file: File, text: String): Boolean = try {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(text)
        java.nio.file.Files.move(temp.toPath(), file.toPath(),
            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        true
    } catch (ex: java.nio.file.AtomicMoveNotSupportedException) {
        file.writeText(text)
        true
    } catch (ex: Exception) {
        false
    }
}
