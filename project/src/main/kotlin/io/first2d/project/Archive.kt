package io.first2d.project

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Portable .f2d files contain data only. No workspace, backups, build scripts or signing files. */
object Archive {
    const val MAX_BYTES = 256L * 1024 * 1024
    const val MAX_ENTRIES = 8192
    val extensions = setOf("png", "jpg", "jpeg", "webp", "atlas", "fnt", "wav", "ogg", "lua", "json", "tiles", "anim", "fx", "frag")

    fun checkPath(path: String) {
        if (path == "project.json") return
        require(path.startsWith("assets/") && path.substringAfterLast('.').lowercase() in extensions) { "Unsupported file: $path" }
        Validation.asset(path.removePrefix("assets/"))
    }

    fun pack(store: ProjectStore, output: OutputStream) {
        store.load()
        val files = store.assets.walkTopDown().onEnter { !Files.isSymbolicLink(it.toPath()) }
            .filter { it.isFile && !it.name.startsWith('.') }.take(MAX_ENTRIES).toList() + store.document
        require(files.size <= MAX_ENTRIES && files.sumOf { it.length() } <= MAX_BYTES) { "Archive too large" }
        ZipOutputStream(output.buffered()).use { zip ->
            for (file in files) {
                require(!Files.isSymbolicLink(file.toPath()))
                val path = file.relativeTo(store.root).invariantSeparatorsPath
                checkPath(path)
                zip.putNextEntry(ZipEntry(path))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Always extract into a new, private directory. Remove partial imports on any failure. */
    fun unpack(input: InputStream, destination: File): ProjectStore {
        require(!destination.exists() && destination.mkdirs()) { "Choose a new project directory" }
        try {
            val names = HashSet<String>()
            var total = 0L
            ZipInputStream(input.buffered()).use { zip ->
                val buffer = ByteArray(32768)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    checkPath(entry.name)
                    require(names.size < MAX_ENTRIES && names.add(entry.name.lowercase())) { "Duplicate or excessive entries" }
                    val file = destination.resolve(entry.name)
                    file.parentFile!!.mkdirs()
                    file.outputStream().use { out ->
                        while (true) {
                            val n = zip.read(buffer)
                            if (n == -1) break
                            total += n
                            require(total <= MAX_BYTES) { "Archive too large" }
                            out.write(buffer, 0, n)
                        }
                    }
                }
            }
            return ProjectStore(destination).also { it.load(); it.assets.mkdirs() }
        } catch (error: Throwable) {
            destination.deleteRecursively()
            throw error
        }
    }
}
