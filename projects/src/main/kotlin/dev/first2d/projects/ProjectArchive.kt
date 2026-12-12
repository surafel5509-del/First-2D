package dev.first2d.projects

import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.util.UUID
import java.util.zip.*

/** A portable, editable document. Only the manifest and its declared media travel, never a signing key. */
class ProjectArchive internal constructor(private val root: File) {
    private companion object {
        const val LIMIT = 128 * 1024 * 1024
        const val JSON_LIMIT = 8 * 1024 * 1024
        const val IMAGE_LIMIT = 6 * 1024 * 1024
        const val INVALID = "Choose a First2D project backup (.first2d.zip)."
    }
    private data class Asset(val name: String, val image: ImageAsset? = null) {
        val maximum get() = if (image != null) IMAGE_LIMIT else MAX_AUDIO_BYTES
    }

    private fun Project.contents(): List<Asset> {
        require(images.size + sounds.size <= 1024) { "A backup supports up to 1024 media files." }
        require(scenes.size <= 256 && scenes.sumOf { it.objects.size } <= 20000) { "Too many scenes or objects." }
        for (level in scenes) {
            require(level.tiles.keys.all { spritePath(it) != null }) { "Unknown terrain image." }
            require(level.objects.all { spritePath(it.sprite.key) != null }) { "Unknown sprite in ${level.name}." }
            require(level.objects.all { it.transform.x in 0f..level.world.bounds.w && it.transform.y in 0f..level.world.bounds.h }) {
                "An object is outside ${level.name}."
            }
        }
        require(prefabs.all { spritePath(it.prototype.sprite.key) != null }) { "Unknown prefab sprite." }
        return images.map { Asset("images/${it.id}.png", it) } + sounds.filter { it.preset == null }.map { Asset("sounds/${it.id}.audio") }
    }

    fun write(project: Project, out: OutputStream) {
        ZipOutputStream(out.buffered()).use { zip ->
            val json = ProjectJson.encode(project).toByteArray()
            require(json.size <= JSON_LIMIT) { "Project JSON is larger than 8 MiB." }
            zip.putNextEntry(ZipEntry("project.json")); zip.write(json); zip.closeEntry()
            var remaining = LIMIT - json.size
            for (asset in project.contents()) {
                val source = root.resolve(project.id).resolve(asset.name)
                require(source.isFile) { "A media file is missing. Backup canceled." }
                zip.putNextEntry(ZipEntry(asset.name))
                source.inputStream().use { remaining -= it.copyChecked(zip, minOf(remaining, asset.maximum)) }
                zip.closeEntry()
            }
        }
    }

    /** Restore as a new project, even on the source device. A failed import never exposes a partial folder. */
    fun restore(input: InputStream, existing: List<Project>): Project {
        val id = UUID.randomUUID().toString()
        val stage = root.resolve(".restoring-$id")
        check(stage.mkdirs()) { "Not enough space to restore this project." }
        try {
            val project = ZipInputStream(input.buffered()).use { zip ->
                require(zip.nextEntry?.name == "project.json") { INVALID }
                val json = ByteArrayOutputStream()
                var remaining = LIMIT - zip.copyChecked(json, JSON_LIMIT)
                val source = ProjectJson.decode(json.toString("UTF-8"))
                val needed = source.contents().associateBy { it.name }.toMutableMap()
                while (true) {
                    val entry = zip.nextEntry ?: break
                    // Resolve the canonical, ID-derived path, never a path supplied by the archive.
                    val asset = requireNotNull(needed.remove(entry.name)) { "Unexpected or duplicate file in backup." }
                    val file = stage.resolve(asset.name)
                    file.parentFile!!.mkdirs()
                    file.outputStream().use { output ->
                        remaining -= zip.copyChecked(output, minOf(remaining, asset.maximum))
                        output.fd.sync()
                    }
                    asset.image?.let { checkImage(file, it) }
                }
                require(needed.isEmpty()) { "This backup is missing media files." }
                source.copy(id = id, name = suggestName(source.name, existing), modified = System.currentTimeMillis())
            }
            stage.resolve("project.json").outputStream().use { stream ->
                stream.write(ProjectJson.encode(project).toByteArray()); stream.fd.sync()
            }
            Files.move(stage.toPath(), root.resolve(id).toPath(), ATOMIC_MOVE)
            return project
        } finally { if (stage.exists()) stage.deleteRecursively() }
    }

    private fun InputStream.copyChecked(to: OutputStream, maximum: Int): Int {
        val buffer = ByteArray(32 * 1024)
        var size = 0
        while (true) {
            val n = read(buffer)
            if (n < 0) break
            size += n
            require(size <= maximum) { "File or project exceeds the backup size limit (128 MiB total)." }
            to.write(buffer, 0, n)
        }
        require(size > 0) { "A backup entry is empty." }
        return size
    }
    private fun checkImage(file: File, asset: ImageAsset) {
        DataInputStream(file.inputStream().buffered()).use { data ->
            require(data.readInt() == 0x89504e47.toInt() && data.readInt() == 0x0d0a1a0a &&
                data.readInt() == 13 && data.readInt() == 0x49484452 &&
                asset.width in 1..1024 && asset.height in 1..1024 &&
                data.readInt() == asset.width && data.readInt() == asset.height) { "Invalid image: ${asset.name}." }
        }
    }
}
