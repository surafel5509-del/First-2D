package dev.first2d.projects

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.UUID

/** All access is serialized on the host's disk worker. Project names are never used as paths. */
class ProjectStore(private val directory: File) {
    val archive = ProjectArchive(directory)
    data class Library(val projects: List<Project>, val failures: List<String>)

    private fun folder(id: String) = directory.resolve(checkedId(id))
    private fun file(id: String) = folder(id).resolve("project.json")
    fun imageFile(projectId: String, imageId: String) = folder(projectId).resolve("images/${checkedId(imageId)}.png")

    fun soundFile(projectId: String, sound: SoundAsset) = folder(projectId).resolve("sounds/${sound.id}.audio")
    fun saveSound(projectId: String, sound: ImportedSound) {
        require(sound.data.size in 1..MAX_AUDIO_BYTES) { "Audio must be 16 MB or smaller." }
        atomicWrite(soundFile(projectId, sound.info), sound.data)
    }

    fun load(): Library {
        val newInstall = !directory.exists()
        ensureFolder(directory)
        if (newInstall) {
            val now = System.currentTimeMillis()
            Template.entries.filter { it != Template.BLANK && it != Template.TANK }.forEachIndexed { index, template ->
                save(template.create(template.title).copy(modified = now - index))
            }
        }
        val failures = mutableListOf<String>()
        val folders = directory.listFiles() ?: throw IOException("Cannot read projects folder.")
        folders.filter { it.name.startsWith(".deleting-") || it.name.startsWith(".restoring-") }.forEach { it.deleteRecursively() }
        val projects = folders.filter { it.isDirectory && !it.name.startsWith('.') }.mapNotNull { folder ->
            try {
                val project = ProjectJson.decode(file(folder.name).readText())
                require(project.id == folder.name) { "Mismatched project ID" }
                project
            } catch (error: Exception) {
                // Preserve broken/future files verbatim, and keep unrelated projects available.
                failures += "${folder.name.take(8)}: ${error.message}"
                null
            }
        }
        return Library(projects.sortedByDescending { it.modified }, failures)
    }

    fun save(project: Project) = atomicWrite(file(project.id), ProjectJson.encode(project).toByteArray())

    fun saveImage(projectId: String, image: ImportedImage) {
        val file = imageFile(projectId, image.info.id)
        require(!file.exists()) { "Image already exists." }
        atomicWrite(file, image.png)
    }

    /** Only after the session closes. An undo snapshot may refer to a removed image while editing. */
    fun pruneAssets(project: Project) {
        val sounds = project.sounds.map { "${it.id}.audio" }.toSet()
        folder(project.id).resolve("sounds").listFiles()?.forEach { file ->
            if (file.name.endsWith(".audio") && file.name !in sounds) file.delete()
        }
        val keep = project.images.map { "${it.id}.png" }.toSet()
        folder(project.id).resolve("images").listFiles()?.forEach { file ->
            if (file.name.endsWith(".png") && file.name !in keep) file.delete()
        }
    }

    fun duplicate(original: Project, name: String): Project {
        val copy = original.copy(id = UUID.randomUUID().toString(), name = name, config = null, modified = System.currentTimeMillis())
        try {
            for (sound in original.sounds.filter { it.preset == null }) soundFile(original.id, sound).copyTo(soundFile(copy.id, sound))
            for (image in original.images) {
                imageFile(original.id, image.id).copyTo(imageFile(copy.id, image.id))
            }
            save(copy)
            return copy
        } catch (error: Exception) {
            folder(copy.id).deleteRecursively()
            throw error
        }
    }

    fun delete(project: Project) {
        val target = folder(project.id)
        val trash = directory.resolve(".deleting-${project.id}")
        Files.move(target.toPath(), trash.toPath(), ATOMIC_MOVE)
        // The atomic move commits the removal. A failed cleanup can be retried on the next load.
        trash.deleteRecursively()
    }

    private fun ensureFolder(dir: File) {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create ${dir.name}.")
    }

    private fun atomicWrite(target: File, data: ByteArray) {
        ensureFolder(target.parentFile!!)
        val pending = File.createTempFile("pending-", ".tmp", target.parentFile)
        try {
            pending.outputStream().use { out -> out.write(data); out.fd.sync() }
            Files.move(pending.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            pending.delete()
        }
    }
}
