package com.first2d.core.json

/**
 * Minimal, dependency-free JSON support for First2D project files.
 *
 * The engine core has no third-party runtime dependencies so that project data,
 * scene data and engine logic can run on any JVM (unit tests, future desktop
 * export runner) and inside Android without pulling a JSON library into the
 * engine itself. Values map 1:1 onto JSON, with Kotlin conveniences for building
 * documents.
 *
 * Parsing rejects malformed input with [JsonParseException]; nothing is silently
 * coerced, so a corrupted project file surfaces as an editor error instead of
 * loading as empty data.
 */
sealed interface Json {
    data class Obj(val fields: LinkedHashMap<String, Json> = LinkedHashMap()) : Json {
        operator fun get(key: String): Json? = fields[key]
        fun has(key: String): Boolean = fields.containsKey(key)

        /** Returns a copy with [key] set, for fluent document building. */
        fun with(key: String, value: Json): Obj = Obj(LinkedHashMap(fields).apply { put(key, value) })
        fun with(key: String, value: String): Obj = with(key, Json.of(value))
        fun with(key: String, value: Int): Obj = with(key, Json.of(value))
        fun with(key: String, value: Long): Obj = with(key, Json.of(value))
        fun with(key: String, value: Double): Obj = with(key, Json.of(value))
        fun with(key: String, value: Boolean): Obj = with(key, Json.of(value))
    }

    data class Arr(val items: MutableList<Json> = ArrayList()) : Json {
        val size: Int get() = items.size
        operator fun get(index: Int): Json = items[index]
        fun with(item: Json): Arr = Arr(ArrayList(items).apply { add(item) })
    }

    data class Str(val value: String) : Json
    data class Num(val value: Double) : Json {
        val isIntegral: Boolean get() = value == Math.floor(value) && !value.isInfinite()
        fun toInt(): Int = value.toInt()
    }
    data class Bool(val value: Boolean) : Json

    /** JSON null. Also used by the object accessors as "absent". */
    data object Null : Json

    companion object {
        fun of(value: String): Json = Str(value)
        fun of(value: Int): Json = Num(value.toDouble())
        fun of(value: Long): Json = Num(value.toDouble())
        fun of(value: Double): Json = Num(value)
        fun of(value: Float): Json = Num(value.toDouble())
        fun of(value: Boolean): Json = Bool(value)

        fun obj(vararg pairs: Pair<String, Json>): Obj {
            val map = LinkedHashMap<String, Json>()
            for ((k, v) in pairs) map[k] = v
            return Obj(map)
        }

        fun arr(vararg items: Json): Arr = Arr(items.toMutableList())

        fun arrOfStrings(values: Iterable<String>): Arr =
            Arr(values.map { Str(it) }.toMutableList())

        fun parse(text: String): Json = JsonParser(text).parseDocument()

        /** Pretty-prints with two-space indentation, stable field order. */
        fun stringify(json: Json): String = buildString { JsonWriter(this).write(json, 0) }
    }
}

// ---------------------------------------------------------------------------
// Typed accessors. These keep project/scene readers short and make corrupted or
// hand-edited files fail loudly at the point of use.
// ---------------------------------------------------------------------------

class JsonParseException(message: String) : RuntimeException(message)

data class JsonTypeException(val path: String, val expected: String) :
    RuntimeException("Expected $expected at '$path'")

fun Json.asObj(path: String = "$"): Json.Obj =
    this as? Json.Obj ?: throw JsonTypeException(path, "object")

fun Json.asArr(path: String = "$"): Json.Arr =
    this as? Json.Arr ?: throw JsonTypeException(path, "array")

fun Json.asString(path: String = "$"): String =
    (this as? Json.Str)?.value ?: throw JsonTypeException(path, "string")

fun Json.asDouble(path: String = "$"): Double =
    (this as? Json.Num)?.value ?: throw JsonTypeException(path, "number")

fun Json.asInt(path: String = "$"): Int = asDouble(path).toInt()

fun Json.asLong(path: String = "$"): Long = asDouble(path).toLong()

fun Json.asFloat(path: String = "$"): Float = asDouble(path).toFloat()

fun Json.asBoolean(path: String = "$"): Boolean =
    (this as? Json.Bool)?.value ?: throw JsonTypeException(path, "boolean")

/** Null-safe helpers used by readers that support schema evolution. */
fun Json.Obj.str(key: String): String? = (fields[key] as? Json.Str)?.value
fun Json.Obj.num(key: String): Double? = (fields[key] as? Json.Num)?.value
fun Json.Obj.int(key: String): Int? = num(key)?.toInt()
fun Json.Obj.float(key: String): Float? = num(key)?.toFloat()
fun Json.Obj.bool(key: String): Boolean? = (fields[key] as? Json.Bool)?.value
fun Json.Obj.obj(key: String): Json.Obj? = fields[key] as? Json.Obj
fun Json.Obj.arr(key: String): Json.Arr? = fields[key] as? Json.Arr
fun Json.Obj.strOr(key: String, fallback: String): String = str(key) ?: fallback
fun Json.Obj.intOr(key: String, fallback: Int): Int = int(key) ?: fallback
fun Json.Obj.floatOr(key: String, fallback: Float): Float = float(key) ?: fallback
fun Json.Obj.boolOr(key: String, fallback: Boolean): Boolean = bool(key) ?: fallback

/** Maps every item of the array, which must all be strings. */
fun Json.Arr.strings(path: String = "$"): List<String> =
    items.mapIndexed { i, item -> item.asString("$path[$i]") }

/** Maps every item of the array to Json.Obj values. */
fun Json.Arr.objects(path: String = "$"): List<Json.Obj> =
    items.mapIndexed { i, item -> item.asObj("$path[$i]") }
