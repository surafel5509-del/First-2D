package com.first2d.core.export

import com.first2d.core.data.ProjectFormat
import com.first2d.core.json.Json
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Metadata describing a successfully written game bundle. */
data class BundleResult(
    val fileName: String,
    val bytesWritten: Long,
    val entryCount: Int,
    val assetCount: Int,
    val sceneCount: Int,
)

/**
 * Writes a First2D game package: a single `.f2d` file (a ZIP) that a player
 * runtime can open without the editor.
 *
 * Layout:
 * ```
 * project.json            same schema the editor uses
 * scenes/<id>.json        one entry per scene
 * assets/<file>           imported images and audio (built-ins are procedural)
 * build/manifest.xml      the exact Android manifest the APK packager will use
 * build/export.json       machine-readable build report
 * README.txt              what this file is and how it is consumed
 * ```
 *
 * This is a real, verifiable artefact today. Turning it into an installable APK
 * requires the packaging step described in `docs/EXPORT.md`; this writer never
 * reports an APK as produced.
 */
object GameBundle {

    const val EXTENSION = "f2d"

    fun fileNameFor(prepared: PreparedExport): String {
        val base = prepared.appName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "game" }
        return "$base-${prepared.versionName}.$EXTENSION"
    }

    /**
     * Streams the bundle to [out]. [openAsset] resolves an asset source path to
     * bytes, or null when the file is missing (the bundle then records a
     * warning instead of failing: art can be regenerated, the game can still be
     * inspected).
     */
    fun write(
        prepared: PreparedExport,
        out: OutputStream,
        openAsset: (String) -> ByteArray? = { null },
    ): BundleResult {
        var bytes = 0L
        var entries = 0
        var copiedAssets = 0
        val assetWarnings = mutableListOf<String>()

        val zip = ZipOutputStream(out)
        fun put(path: String, text: String) {
            val bytesUtf8 = text.toByteArray(Charsets.UTF_8)
            zip.putNextEntry(ZipEntry(path))
            zip.write(bytesUtf8)
            zip.closeEntry()
            bytes += bytesUtf8.size
            entries++
        }

        put("README.txt", readme(prepared))
        put("project.json", prepared.projectJson)
        for ((sceneId, sceneJson) in prepared.scenes) {
            put("scenes/$sceneId.json", sceneJson)
        }
        for ((assetId, source) in prepared.assets) {
            val data = openAsset(source)
            if (data == null) {
                assetWarnings += "Missing asset file for '$assetId' ($source)"
                continue
            }
            zip.putNextEntry(ZipEntry("assets/${source.substringAfterLast('/')}"))
            zip.write(data)
            zip.closeEntry()
            bytes += data.size
            entries++
            copiedAssets++
        }
        put("build/manifest.xml", GameExporter.manifest(prepared))
        put(
            "build/export.json",
            Json.stringify(
                Json.obj(
                    "format" to Json.of("first2d.gameBundle"),
                    "formatVersion" to Json.of(1),
                    "projectId" to Json.of(prepared.projectId),
                    "appName" to Json.of(prepared.appName),
                    "packageId" to Json.of(prepared.packageId),
                    "versionName" to Json.of(prepared.versionName),
                    "versionCode" to Json.of(prepared.versionCode),
                    "orientation" to Json.of(prepared.orientation),
                    "startSceneId" to Json.of(prepared.startSceneId),
                    "sceneCount" to Json.of(prepared.scenes.size),
                    "assetCount" to Json.of(prepared.assets.size),
                    "warnings" to Json.arrOfStrings(assetWarnings),
                    // Engine features the runtime must support to play this game.
                    "engine" to Json.obj(
                        "format" to Json.of("first2d.project"),
                        "formatVersion" to Json.of(ProjectFormat.FORMAT_VERSION),
                        "physics" to Json.of("platformer-v2"),
                        "components" to Json.arrOfStrings(
                            com.first2d.core.model.Component.TYPES,
                        ),
                        "lives" to Json.of(prepared.settings.lives),
                        "timeLimit" to Json.of(prepared.settings.levelTimeLimit),
                        "masterVolume" to Json.of(prepared.settings.masterVolume),
                    ),
                    "producedBy" to Json.of("First2D editor"),
                ),
            ),
        )
        zip.finish()
        zip.flush()
        return BundleResult(
            fileName = fileNameFor(prepared),
            bytesWritten = bytes,
            entryCount = entries,
            assetCount = copiedAssets,
            sceneCount = prepared.scenes.size,
        )
    }

    private fun readme(prepared: PreparedExport): String = buildString {
        appendLine("First2D game package")
        appendLine("====================")
        appendLine()
        appendLine("Game:      ${prepared.appName}")
        appendLine("Package:   ${prepared.packageId}")
        appendLine("Version:   ${prepared.versionName} (${prepared.versionCode})")
        appendLine("Scenes:    ${prepared.scenes.size}")
        appendLine("Start:     ${prepared.startSceneId}")
        appendLine("Orientation: ${prepared.orientation}")
        appendLine()
        appendLine("This archive contains the complete game data in the First2D JSON format,")
        appendLine("the Android manifest that the packager will use, and a build report.")
        appendLine()
        appendLine("It is NOT an APK. To produce an installable APK, the packaging step")
        appendLine("(runtime DEX + resources + signing) must run; see docs/EXPORT.md.")
        appendLine()
        appendLine("Format version: ${ProjectFormat.FORMAT_VERSION}")
    }
}
