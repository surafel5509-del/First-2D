package io.first2d.assets

import io.first2d.engine.Project
import io.first2d.project.references
import java.io.File
import java.security.MessageDigest

/** What a file is, derived from its extension. Unknown types are kept but never loaded. */
enum class Kind(val extensions: Set<String>) {
    IMAGE(setOf("png", "jpg", "jpeg", "webp")), ATLAS(setOf("atlas")), FONT(setOf("fnt")),
    AUDIO(setOf("wav", "ogg")), SCRIPT(setOf("lua")), DATA(setOf("json", "tiles", "anim", "fx")),
    SHADER(setOf("frag")), OTHER(emptySet());

    companion object {
        fun of(name: String): Kind {
            val ext = name.substringAfterLast('.', "").lowercase()
            return values().firstOrNull { ext in it.extensions } ?: OTHER
        }
    }
}

class Asset(val path: String, val size: Long, val digest: String) {
    val name get() = path.substringAfterLast('/')
    val kind get() = Kind.of(path)
    val folder get() = path.substringBeforeLast('/', "")
}

class Reference(val scene: String, val entity: String, val field: String)

/**
 * Project asset index: metadata, references, duplicates and dependency tracking. Everything is
 * derived from the document and the file tree, so it cannot drift out of sync.
 */
class Library(private val root: File) {
    private var cache: List<Asset> = emptyList()
    private var stamp = -1L

    fun scan(): List<Asset> {
        val newest = root.walkTopDown().filter { it.isFile }.maxOfOrNull { it.lastModified() } ?: 0L
        val count = root.walkTopDown().count { it.isFile }
        val signature = newest xor (count.toLong() shl 32)
        if (signature == stamp && cache.isNotEmpty()) return cache
        cache = root.walkTopDown().onEnter { !java.nio.file.Files.isSymbolicLink(it.toPath()) }
            .filter { it.isFile && !it.name.startsWith('.') }
            .map { Asset(it.relativeTo(root).invariantSeparatorsPath, it.length(), digest(it)) }
            .sortedBy { it.path.lowercase() }.toList()
        stamp = signature
        return cache
    }

    fun invalidate() { stamp = -1L; cache = emptyList() }

    /** Files with identical bytes, reported once per digest group. */
    fun duplicates(assets: List<Asset> = scan()): Map<String, List<Asset>> =
        assets.groupBy { it.digest }.filter { it.value.size > 1 }

    fun references(project: Project): Map<String, List<Reference>> {
        val out = HashMap<String, MutableList<Reference>>()
        for (scene in project.scenes) for (entity in scene.entities) {
            for (path in entity.references()) {
                out.getOrPut(path) { ArrayList(2) }.add(Reference(scene.name, entity.name, fieldOf(entity, path)))
            }
        }
        return out
    }

    private fun fieldOf(entity: io.first2d.engine.Entity, path: String): String = when (path) {
        entity.script -> "script"
        entity.sprite?.image -> "sprite.image"
        entity.sprite?.normal -> "sprite.normal"
        entity.sprite?.shader -> "sprite.shader"
        entity.sound?.file -> "sound.file"
        entity.tiles?.image -> "tiles.image"
        entity.emitter?.texture -> "particles.texture"
        entity.widget?.image -> "widget.image"
        entity.widget?.font -> "widget.font"
        else -> "reference"
    }

    /** Assets on disk with no reference, ignoring files only read by code paths like fonts. */
    fun unused(project: Project, assets: List<Asset> = scan()): List<Asset> {
        val used = references(project).keys
        return assets.filter { asset -> used.none { it == asset.path } && asset.kind != Kind.ATLAS }
    }

    fun missing(project: Project, assets: List<Asset> = scan()): List<String> {
        val present = assets.map { it.path }.toSet()
        return references(project).keys.filter { it !in present }.sorted()
    }

    private fun digest(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
