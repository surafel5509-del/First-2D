package com.first2d.core.json

/**
 * Hand-written recursive-descent JSON parser (RFC 8259).
 *
 * Why not a library: the engine core stays free of Android and third-party
 * dependencies, and project files are small (kilobytes), so a compact parser is
 * cheaper than a dependency. It is strict: trailing commas, comments, single
 * quotes and leading zeros are rejected because project files are written by
 * First2D itself, and strictness catches corrupted saves early.
 */
internal class JsonParser(private val text: String) {
    private var pos = 0

    fun parseDocument(): Json {
        skipWhitespace()
        val value = parseValue()
        skipWhitespace()
        if (pos != text.length) fail("Unexpected trailing content")
        return value
    }

    private fun parseValue(): Json = when (val c = peek()) {
        '{' -> parseObject()
        '[' -> parseArray()
        '"' -> Json.Str(parseString())
        't' -> parseKeyword("true", Json.Bool(true))
        'f' -> parseKeyword("false", Json.Bool(false))
        'n' -> parseKeyword("null", Json.Null)
        else -> if (c == '-' || c in '0'..'9') parseNumber() else fail("Unexpected '$c'")
    }

    private fun parseObject(): Json.Obj {
        expect('{')
        val fields = LinkedHashMap<String, Json>()
        skipWhitespace()
        if (peek() == '}') {
            pos++
            return Json.Obj(fields)
        }
        while (true) {
            skipWhitespace()
            if (peek() != '"') fail("Expected string key")
            val key = parseString()
            skipWhitespace()
            expect(':')
            skipWhitespace()
            fields[key] = parseValue()
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return Json.Obj(fields)
                }
                else -> fail("Expected ',' or '}'")
            }
        }
    }

    private fun parseArray(): Json.Arr {
        expect('[')
        val items = ArrayList<Json>()
        skipWhitespace()
        if (peek() == ']') {
            pos++
            return Json.Arr(items)
        }
        while (true) {
            skipWhitespace()
            items.add(parseValue())
            skipWhitespace()
            when (peek()) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return Json.Arr(items)
                }
                else -> fail("Expected ',' or ']'")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val sb = StringBuilder()
        while (true) {
            if (pos >= text.length) fail("Unterminated string")
            val c = text[pos++]
            when {
                c == '"' -> return sb.toString()
                c == '\\' -> {
                    if (pos >= text.length) fail("Unterminated escape")
                    when (val esc = text[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > text.length) fail("Truncated unicode escape")
                            val hex = text.substring(pos, pos + 4)
                            val code = hex.toIntOrNull(16) ?: fail("Bad unicode escape '$hex'")
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> fail("Bad escape '\\$esc'")
                    }
                }
                c < ' ' -> fail("Control character in string")
                else -> sb.append(c)
            }
        }
    }

    private fun parseNumber(): Json.Num {
        val start = pos
        if (peek() == '-') pos++
        if (peek() == '0') {
            pos++
            if (pos < text.length && text[pos].isDigit()) fail("Leading zero in number")
        } else {
            requireDigits()
        }
        if (pos < text.length && text[pos] == '.') {
            pos++
            requireDigits()
        }
        if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
            pos++
            if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
            requireDigits()
        }
        val raw = text.substring(start, pos)
        val value = raw.toDoubleOrNull() ?: fail("Bad number '$raw'")
        return Json.Num(value)
    }

    private fun requireDigits() {
        val start = pos
        while (pos < text.length && text[pos].isDigit()) pos++
        if (start == pos) fail("Expected digit")
    }

    private fun parseKeyword(word: String, value: Json): Json {
        if (!text.startsWith(word, pos)) fail("Expected '$word'")
        pos += word.length
        return value
    }

    private fun skipWhitespace() {
        while (pos < text.length) {
            when (text[pos]) {
                ' ', '\t', '\n', '\r' -> pos++
                else -> return
            }
        }
    }

    private fun expect(c: Char) {
        if (pos >= text.length || text[pos] != c) fail("Expected '$c'")
        pos++
    }

    private fun peek(): Char =
        if (pos < text.length) text[pos] else fail("Unexpected end of input")

    private fun fail(message: String): Nothing {
        // Report a small window around the failure to make editor errors useful.
        val lo = (pos - 20).coerceAtLeast(0)
        val hi = (pos + 20).coerceAtMost(text.length)
        throw JsonParseException("$message at offset $pos near '${text.substring(lo, hi)}'")
    }
}

/** Streaming writer with two-space pretty printing for human-editable saves. */
internal class JsonWriter(private val out: StringBuilder) {

    fun write(json: Json, indent: Int) {
        when (json) {
            is Json.Obj -> writeObject(json, indent)
            is Json.Arr -> writeArray(json, indent)
            is Json.Str -> writeString(json.value)
            is Json.Num -> writeNumber(json.value)
            is Json.Bool -> out.append(if (json.value) "true" else "false")
            Json.Null -> out.append("null")
        }
    }

    private fun writeObject(obj: Json.Obj, indent: Int) {
        if (obj.fields.isEmpty()) {
            out.append("{}")
            return
        }
        out.append("{\n")
        val keys = obj.fields.keys.toList()
        for ((i, key) in keys.withIndex()) {
            indent(indent + 1)
            writeString(key)
            out.append(": ")
            write(obj.fields.getValue(key), indent + 1)
            if (i != keys.lastIndex) out.append(',')
            out.append('\n')
        }
        indent(indent)
        out.append('}')
    }

    private fun writeArray(arr: Json.Arr, indent: Int) {
        if (arr.items.isEmpty()) {
            out.append("[]")
            return
        }
        // Arrays of primitives stay on one line; they are long and read better.
        if (arr.items.all { it is Json.Num || it is Json.Str || it is Json.Bool }) {
            out.append('[')
            arr.items.forEachIndexed { i, item ->
                if (i > 0) out.append(", ")
                write(item, indent)
            }
            out.append(']')
            return
        }
        out.append("[\n")
        for ((i, item) in arr.items.withIndex()) {
            indent(indent + 1)
            write(item, indent + 1)
            if (i != arr.items.lastIndex) out.append(',')
            out.append('\n')
        }
        indent(indent)
        out.append(']')
    }

    private fun writeString(value: String) {
        out.append('"')
        for (c in value) {
            when (c) {
                '"' -> out.append("\\\"")
                '\\' -> out.append("\\\\")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\u000C' -> out.append("\\f")
                else -> if (c < ' ') out.append("\\u%04x".format(c.code)) else out.append(c)
            }
        }
        out.append('"')
    }

    private fun writeNumber(value: Double) {
        if (!value.isFinite()) {
            // JSON has no NaN/Infinity. Project data treats them as 0 so a bad
            // maths result can never produce an unreadable project file.
            out.append('0')
            return
        }
        if (value == Math.floor(value) && Math.abs(value) < 1e15) {
            out.append(value.toLong().toString())
        } else {
            out.append(value.toString())
        }
    }

    private fun indent(level: Int) {
        repeat(level * 2) { out.append(' ') }
    }
}
