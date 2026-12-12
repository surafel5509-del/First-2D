package com.first2d.core.model

import java.security.SecureRandom

/**
 * Identifier factory for projects, scenes, objects and assets.
 *
 * Ids are short, URL/file-safe and prefixed by kind so a stray id in a log or a
 * saved file is self-describing. They are generated randomly rather than from a
 * counter so duplicated projects never share object ids.
 */
object Ids {
    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
    private val random = SecureRandom()

    fun new(prefix: String): String {
        val sb = StringBuilder(prefix).append('_')
        repeat(10) { sb.append(ALPHABET[random.nextInt(ALPHABET.length)]) }
        return sb.toString()
    }

    fun project(): String = new("prj")
    fun scene(): String = new("scn")
    fun objectId(): String = new("obj")
    fun asset(): String = new("ast")

    /** Trims and normalises user input for file-system-safe names. */
    fun sanitizeFileName(name: String): String {
        val cleaned = name.trim().replace(Regex("[^A-Za-z0-9._ -]"), "").replace(Regex("\\s+"), "_")
        return cleaned.ifBlank { "untitled" }.take(64)
    }

    fun isValidPackageId(packageId: String): Boolean {
        val parts = packageId.split('.')
        if (parts.size < 2) return false
        val segment = Regex("^[a-zA-Z][a-zA-Z0-9_]*$")
        return parts.all { it.isNotEmpty() && segment.matches(it) }
    }
}
