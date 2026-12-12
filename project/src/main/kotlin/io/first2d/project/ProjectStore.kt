package io.first2d.project

import io.first2d.engine.Project
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*

/** Write next to the destination so the rename stays on one filesystem. */
fun atomicWrite(file: File, bytes: ByteArray) {
    val dir = file.absoluteFile.parentFile!!
    dir.mkdirs()
    val temp = File.createTempFile(".first2d-", ".tmp", dir)
    try {
        FileOutputStream(temp).use { stream -> stream.write(bytes); stream.fd.sync() }
        Files.move(temp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    } finally { temp.delete() }
}

class ProjectStore(val root: File) {
    val assets = root.resolve("assets")
    val document = root.resolve("project.json")
    val backup = root.resolve("previous.json")
    private fun read(file: File): String {
        require(file.length() <= Codec.MAX_DOCUMENT_BYTES) { "Project exceeds 16 MiB" }
        return file.readText()
    }
    fun load() = Codec.decode(read(document))
    fun recover(): Project {
        val previous = read(backup)
        val result = Codec.decode(previous)
        atomicWrite(document, previous.toByteArray())
        return result
    }
    fun save(project: Project) {
        Validation.project(project)
        val next = Codec.encode(project).toByteArray()
        require(next.size <= Codec.MAX_DOCUMENT_BYTES) { "Project exceeds 16 MiB" }
        assets.mkdirs()
        if (document.exists()) {
            val last = read(document)
            if (next.contentEquals(last.toByteArray())) return
            // Preserve the known-good backup on corruption rather than overwriting it.
            Codec.decode(last)
            atomicWrite(backup, last.toByteArray())
        }
        atomicWrite(document, next)
    }
}
