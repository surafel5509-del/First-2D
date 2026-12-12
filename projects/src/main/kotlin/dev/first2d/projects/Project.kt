package dev.first2d.projects

import dev.first2d.engine.audio.Cue
import dev.first2d.engine.scene.Scene
import java.util.UUID

private val identifier = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
internal fun checkedId(id: String): String {
    require(identifier.matches(id)) { "Invalid ID" }
    return id
}

const val NAME_LIMIT = 48

fun projectName(input: String, existing: Collection<Project>, exceptId: String? = null): String {
    val name = input.trim()
    require(name.isNotEmpty()) { "Enter a project name." }
    require(name.length <= NAME_LIMIT && !name.any { it.isISOControl() }) { "Use up to $NAME_LIMIT printable characters." }
    require(existing.none { it.id != exceptId && it.name.equals(name, ignoreCase = true) }) {
        "A project with that name already exists."
    }
    return name
}

fun suggestName(base: String, existing: Collection<Project>): String {
    var name = base.take(NAME_LIMIT).trim()
    var number = 2
    while (existing.any { it.name.equals(name, ignoreCase = true) }) {
        val suffix = " ${number++}"
        name = base.take(NAME_LIMIT - suffix.length).trimEnd() + suffix
    }
    return name
}

data class ImageAsset(val name: String, val width: Int, val height: Int, val id: String = UUID.randomUUID().toString()) {
    init { checkedId(id); require(name.isNotBlank() && width > 0 && height > 0) }
}

const val MAX_AUDIO_BYTES = 16 * 1024 * 1024

enum class SoundPreset(val label: String, val suggested: Cue, val file: String) {
    EVENING("Evening lights", Cue.MUSIC, "audio/evening.wav"),
    LIFT("Jet lift", Cue.JUMP, "audio/lift.wav"),
    GLEAM("Gem chime", Cue.PICKUP, "audio/gleam.wav"),
    SUMMIT("Summit", Cue.CLEAR, "audio/summit.wav");

    fun asset(cue: Cue = suggested) = SoundAsset(label, cue, if (this == EVENING) .48f else .68f, preset = this)
}

data class SoundAsset(
    val name: String,
    val cue: Cue = Cue.NONE,
    val volume: Float = .75f,
    val preset: SoundPreset? = null,
    val id: String = UUID.randomUUID().toString(),
) {
    init { checkedId(id); require(name.isNotBlank() && volume in 0f..1f) }
    fun path(projectId: String) = preset?.file ?: "projects/${checkedId(projectId)}/sounds/$id.audio"
}
class ImportedSound(val info: SoundAsset, val data: ByteArray)
class ImportedImage(val info: ImageAsset, val png: ByteArray)

enum class Orientation { LANDSCAPE, PORTRAIT, AUTO }

data class GameConfig(
    val title: String,
    val packageId: String,
    val orientation: Orientation = Orientation.LANDSCAPE,
    val icon: String? = null,
)

data class Project(
    val name: String,
    val scenes: List<Scene>,
    val active: String = scenes.first().id,
    val images: List<ImageAsset> = emptyList(),
    val sounds: List<SoundAsset> = emptyList(),
    val config: GameConfig? = null,
    val prefabs: List<Prefab> = emptyList(),
    val modified: Long = System.currentTimeMillis(),
    val id: String = UUID.randomUUID().toString(),
) {
    init {
        checkedId(id)
        require(scenes.any { it.id == active }) { "No active scene" }
        require(scenes.map { it.id }.distinct().size == scenes.size) { "Duplicate scene ID" }
        require(images.map { it.id }.distinct().size == images.size) { "Duplicate image ID" }
        require(sounds.map { it.id }.distinct().size == sounds.size) { "Duplicate sound ID" }
        val recipes = prefabs.map { it.id }.toSet()
        require(recipes.size == prefabs.size) { "Duplicate prefab ID" }
        require(scenes.all { scene -> scene.objects.all { it.prefabId == null || it.prefabId in recipes } }) {
            "An instance refers to a missing prefab."
        }
        projectName(name, emptyList())
    }
    val scene get() = scenes.first { it.id == active }

    fun usesImage(key: String) = prefabs.any { it.prototype.sprite.key == key } || scenes.any { scene ->
        key in scene.tiles.keys || scene.objects.any { it.sprite.key == key }
    }
    fun replace(scene: Scene) = copy(scenes = scenes.map { if (it.id == scene.id) scene else it })
}
