package com.first2d.app.storage

import com.first2d.core.data.ProjectStorage
import java.io.File

/**
 * Android implementation of [ProjectStorage] backed by the app's private files
 * directory.
 *
 * Why private storage: projects belong to the user, must survive app restarts
 * without permissions, and are small (JSON plus imported assets). The root is
 * `filesDir/first2d`, which the system keeps until the user uninstalls or clears
 * app data. Paths passed in are always relative to that root and are normalised
 * so `..` can never escape it.
 */
class FileProjectStorage(private val rootDir: File) : ProjectStorage {

    init {
        if (!rootDir.exists()) rootDir.mkdirs()
    }

    private fun resolve(path: String): File {
        val normalized = path.trim().trimStart('/')
        val file = File(rootDir, normalized)
        val canonicalRoot = rootDir.canonicalPath
        val canonicalFile = file.canonicalPath
        require(canonicalFile == canonicalRoot || canonicalFile.startsWith("$canonicalRoot${File.separator}")) {
            "Path escapes project storage: $path"
        }
        return file
    }

    override fun read(path: String): String? {
        val file = resolve(path)
        return if (file.isFile) runCatching { file.readText() }.getOrNull() else null
    }

    override fun write(path: String, text: String) {
        val file = resolve(path)
        file.parentFile?.mkdirs()
        // Write to a sibling and rename so a crash mid-save cannot truncate an
        // existing project file. This is the autosave safety net.
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }

    override fun list(path: String): List<String> {
        val dir = resolve(path)
        if (!dir.isDirectory) return emptyList()
        return (dir.list() ?: emptyArray()).sorted()
    }

    override fun exists(path: String): Boolean = resolve(path).exists()

    override fun delete(path: String) {
        resolve(path).deleteRecursively()
    }

    override fun readBytes(path: String): ByteArray? {
        val file = resolve(path)
        return if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null
    }

    override fun writeBytes(path: String, bytes: ByteArray) {
        val file = resolve(path)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file)) {
            file.writeBytes(bytes)
            tmp.delete()
        }
    }

    /** Absolute file for an asset source, used by the texture cache. */
    fun fileFor(relativePath: String): File = resolve(relativePath)
}
