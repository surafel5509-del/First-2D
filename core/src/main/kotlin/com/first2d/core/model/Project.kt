package com.first2d.core.model

/** What an imported file is used for. */
enum class AssetKind { IMAGE, AUDIO }

/**
 * A file that belongs to a project.
 *
 * [source] is either `assets/<file>` (imported from the device) or
 * `builtin:<key>` (procedural art shipped with First2D, e.g. the starter hero).
 * Storing a stable [id] means scenes refer to assets even after a rename.
 */
data class AssetInfo(
    val id: String,
    val name: String,
    val kind: AssetKind,
    val source: String,
    val width: Int = 0,
    val height: Int = 0,
    val sizeBytes: Long = 0,
    val importedAt: Long = 0,
) {
    val isBuiltin: Boolean get() = source.startsWith("builtin:")
}

/** How the finished game should be packaged. Used by the build/export screen. */
data class BuildSettings(
    val packageId: String,
    val appName: String,
    val versionName: String = "1.0.0",
    val versionCode: Int = 1,
    val orientation: String = "landscape",
    val iconAssetId: String? = null,
    val includeDebugOverlay: Boolean = false,
) {
    val orientationLabel: String
        get() = when (orientation) {
            "portrait" -> "Portrait"
            "sensorLandscape" -> "Auto landscape"
            else -> "Landscape"
        }

    companion object {
        const val ORIENTATION_LANDSCAPE = "landscape"
        const val ORIENTATION_PORTRAIT = "portrait"
        const val ORIENTATION_AUTO_LANDSCAPE = "sensorLandscape"
    }
}

/** Engine-level knobs that affect every scene in the project. */
data class GameSettings(
    val designWidth: Int = 1920,
    val designHeight: Int = 1080,
    val gravity: Float = 2400f,
    val targetFps: Int = 60,
    val pixelsPerUnit: Float = 1f,
    /** Starting lives; 0 means a single life with no death counter. */
    val lives: Int = 3,
    /** Play-time limit in seconds; 0 disables the timer. */
    val levelTimeLimit: Float = 0f,
    /** Draw a simple sky gradient behind parallax layers. */
    val showSky: Boolean = true,
    /** Master volume multiplier applied to every sound. */
    val masterVolume: Float = 1f,
)

/**
 * A complete First2D game project: metadata, scenes and assets.
 *
 * This is the in-memory form the editor mutates. On disk it is split into a
 * `project.json` plus one file per scene, see `ProjectFormat`.
 */
data class GameProject(
    val id: String,
    val name: String,
    val build: BuildSettings,
    val scenes: List<Scene>,
    val assets: List<AssetInfo> = emptyList(),
    val startSceneId: String,
    val settings: GameSettings = GameSettings(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    fun sceneById(sceneId: String?): Scene? =
        if (sceneId == null) null else scenes.firstOrNull { it.id == sceneId }

    fun assetById(assetId: String?): AssetInfo? =
        if (assetId == null) null else assets.firstOrNull { it.id == assetId }

    val startScene: Scene? get() = sceneById(startSceneId) ?: scenes.firstOrNull()

    fun indexOfScene(sceneId: String): Int = scenes.indexOfFirst { it.id == sceneId }

    fun replaceScene(scene: Scene): GameProject {
        val index = indexOfScene(scene.id)
        if (index == -1) return copy(scenes = scenes + scene, updatedAt = System.currentTimeMillis())
        return copy(scenes = scenes.toMutableList().also { it[index] = scene }, updatedAt = System.currentTimeMillis())
    }

    fun withSceneAdded(scene: Scene): GameProject =
        copy(scenes = scenes + scene, updatedAt = System.currentTimeMillis())

    fun withSceneRemoved(sceneId: String): GameProject {
        if (scenes.size <= 1) return this
        val remaining = scenes.filterNot { it.id == sceneId }
        val start = if (startSceneId == sceneId) remaining.first().id else startSceneId
        return copy(
            scenes = remaining,
            startSceneId = start,
            updatedAt = System.currentTimeMillis(),
        )
    }

    fun withAsset(asset: AssetInfo): GameProject =
        copy(assets = assets.filterNot { it.id == asset.id } + asset, updatedAt = System.currentTimeMillis())

    fun withAssetRemoved(assetId: String): GameProject =
        copy(assets = assets.filterNot { it.id == assetId }, updatedAt = System.currentTimeMillis())

    fun touch(): GameProject = copy(updatedAt = System.currentTimeMillis())

    /** Number of objects across all scenes, for the dashboard. */
    val objectCount: Int get() = scenes.sumOf { it.objects.size }
}
