package com.first2d.core.data

/**
 * File-system abstraction for project storage.
 *
 * The repository only needs read/write/list/delete of relative text files, which
 * keeps it usable on Android (`FileProjectStorage` in the app module), in host
 * tests (`InMemoryProjectStorage`) and in a future desktop build.
 */
interface ProjectStorage {
    /** Reads a UTF-8 text file, or null when it does not exist. */
    fun read(path: String): String?

    /** Writes a UTF-8 text file, creating parent directories as needed. */
    fun write(path: String, text: String)

    /** Lists immediate child names (files and directories) of [path]. */
    fun list(path: String): List<String>

    fun exists(path: String): Boolean

    /** Deletes [path] recursively. Missing paths are ignored. */
    fun delete(path: String)

    /** Reads a binary file (imported images/audio), or null when missing. */
    fun readBytes(path: String): ByteArray?

    /** Writes a binary file, creating parent directories as needed. */
    fun writeBytes(path: String, bytes: ByteArray)
}

/** In-memory storage used by JVM self-checks and previews. */
class InMemoryProjectStorage(initial: Map<String, String> = emptyMap()) : ProjectStorage {
    val files = LinkedHashMap(initial)
    val binaries = LinkedHashMap<String, ByteArray>()

    override fun read(path: String): String? = files[path]

    override fun write(path: String, text: String) {
        files[path] = text
    }

    override fun list(path: String): List<String> {
        val prefix = if (path.isEmpty()) "" else if (path.endsWith("/")) path else "$path/"
        return files.keys
            .filter { it.startsWith(prefix) && it != prefix }
            .map { it.removePrefix(prefix).substringBefore('/') }
            .distinct()
            .sorted()
    }

    override fun exists(path: String): Boolean =
        files.containsKey(path) || binaries.containsKey(path) ||
            files.keys.any { it.startsWith(if (path.endsWith("/")) path else "$path/") }

    override fun delete(path: String) {
        files.keys.removeIf { it == path || it.startsWith("$path/") }
        binaries.keys.removeIf { it == path || it.startsWith("$path/") }
    }

    override fun readBytes(path: String): ByteArray? = binaries[path]

    override fun writeBytes(path: String, bytes: ByteArray) {
        binaries[path] = bytes
    }
}
