package com.first2d.core.export

import com.first2d.core.data.ProjectFormat
import com.first2d.core.model.BuildSettings
import com.first2d.core.model.GameProject
import com.first2d.core.model.GameSettings
import com.first2d.core.model.Ids

/** A problem that prevents a game from being packaged. */
data class BuildIssue(val message: String, val fatal: Boolean = true)

/** File produced by a build, with a short human description. */
data class BuildArtifact(val path: String, val description: String, val bytes: Long)

/**
 * Everything a builder needs to turn a First2D project into a playable package.
 *
 * The pipeline is split into pure preparation here and platform specifics
 * (signing, manifest, ZIP) in the app module:
 *
 *  1. [GameExporter.validate] — refuse to build broken games.
 *  2. [GameExporter.prepare] — freeze project + scenes into the export format.
 *  3. The Android builder writes the manifest/AAB resources, packages and signs.
 *
 * Nothing in this file claims success; it only describes the validated payload.
 */
data class PreparedExport(
    val projectId: String,
    val appName: String,
    val packageId: String,
    val versionName: String,
    val versionCode: Int,
    val orientation: String,
    val iconAssetId: String?,
    val startSceneId: String,
    /** project.json text for the runtime, already validated. */
    val projectJson: String,
    /** sceneId -> scene json text. */
    val scenes: List<Pair<String, String>>,
    /** Files that will be copied into the package (asset id -> source path). */
    val assets: Map<String, String>,
    val settings: GameSettings,
) {
    val sceneCount: Int get() = scenes.size
}

/**
 * Pure validation and preparation of a game export.
 *
 * Kept in the core so the build rules are unit-tested on the JVM, and so the
 * build screen can show problems before the user taps Export.
 */
object GameExporter {

    /** Checks a project and returns every issue, most serious first. */
    fun validate(project: GameProject): List<BuildIssue> {
        val issues = mutableListOf<BuildIssue>()

        if (project.name.isBlank()) {
            issues += BuildIssue("Project needs a name")
        }
        if (project.scenes.isEmpty()) {
            issues += BuildIssue("Project has no scenes; create a scene before exporting")
        }
        if (!Ids.isValidPackageId(project.build.packageId)) {
            issues += BuildIssue(
                "Package id '${project.build.packageId}' is invalid. Use a reverse-domain id like com.yourname.game",
            )
        }
        if (project.build.appName.isBlank()) {
            issues += BuildIssue("App name cannot be empty")
        }
        if (project.build.appName.length > 32) {
            issues += BuildIssue("App name is longer than 32 characters")
        }
        if (project.build.versionCode < 1) {
            issues += BuildIssue("Version code must be 1 or higher")
        }
        val expectedOrientation = setOf(
            BuildSettings.ORIENTATION_LANDSCAPE,
            BuildSettings.ORIENTATION_PORTRAIT,
            BuildSettings.ORIENTATION_AUTO_LANDSCAPE,
        )
        if (project.build.orientation !in expectedOrientation) {
            issues += BuildIssue("Orientation '${project.build.orientation}' is not supported")
        }
        if (project.sceneById(project.startSceneId) == null) {
            issues += BuildIssue("Start scene is missing; pick another start scene")
        }

        // Gameplay checks: a level you cannot play is not shippable.
        for (scene in project.scenes) {
            val players = scene.objects.count { obj ->
                obj.components.any { it is com.first2d.core.model.Component.PlatformerController }
            }
            if (players == 0) {
                issues += BuildIssue("Scene '${scene.name}' has no Player; add one from the + menu", fatal = false)
            }
            if (players > 1) {
                issues += BuildIssue("Scene '${scene.name}' has $players players; only one is supported")
            }
            val hasGoal = scene.objects.any { obj ->
                obj.components.any { it is com.first2d.core.model.Component.Goal }
            }
            if (!hasGoal) {
                issues += BuildIssue("Scene '${scene.name}' has no Goal; players cannot finish it", fatal = false)
            }
            if (scene.objects.isEmpty()) {
                issues += BuildIssue("Scene '${scene.name}' is empty", fatal = false)
            }
        }

        // Asset checks: missing images are recoverable (fallback color), but a
        // corrupted asset entry should be reported once, not per object.
        val assetIds = project.assets.map { it.id }.toSet()
        val referenced = project.scenes.flatMap { scene ->
            scene.objects.flatMap { obj ->
                obj.components.filterIsInstance<com.first2d.core.model.Component.SpriteRenderer>()
                    .mapNotNull { it.assetId }
            }
        }.distinct()
        val missing = referenced.filterNot { it in assetIds }
        if (missing.isNotEmpty()) {
            issues += BuildIssue("${missing.size} sprite reference(s) point to deleted assets; they render as colored blocks", fatal = false)
        }
        if (project.build.iconAssetId != null && project.build.iconAssetId !in assetIds) {
            issues += BuildIssue("Launch icon points to a deleted asset; the default First2D icon is used", fatal = false)
        }
        // Scene music referencing a missing asset would fail silently at runtime.
        for (scene in project.scenes) {
            val music = scene.musicAssetId ?: continue
            if (music !in assetIds) {
                issues += BuildIssue("Scene '${scene.name}' has music that points to a deleted asset", fatal = false)
            }
        }
        // A time limit shorter than a minute is almost always a mistake.
        if (project.settings.levelTimeLimit in 0.01f..14.9f) {
            issues += BuildIssue(
                "Time limit is ${project.settings.levelTimeLimit.toInt()}s; levels shorter than 15s are usually unintentional",
                fatal = false,
            )
        }

        return issues.sortedByDescending { it.fatal }
    }

    fun canBuild(project: GameProject): Boolean = validate(project).none { it.fatal }

    /**
     * Serialises the project for packaging. Fails when validation finds fatal
     * issues, so an export can never silently produce a broken game.
     */
    fun prepare(project: GameProject): PreparedExport {
        val issues = validate(project)
        val fatal = issues.filter { it.fatal }
        if (fatal.isNotEmpty()) {
            throw ExportException(fatal.joinToString("; ") { it.message })
        }
        val scenes = project.scenes.map { it.id to ProjectFormat.encodeScene(it) }
        return PreparedExport(
            projectId = project.id,
            appName = project.build.appName.trim(),
            packageId = project.build.packageId.trim(),
            versionName = project.build.versionName,
            versionCode = project.build.versionCode,
            orientation = project.build.orientation,
            iconAssetId = project.build.iconAssetId,
            startSceneId = project.startSceneId,
            projectJson = ProjectFormat.encodeProject(project, project.scenes.map { it.id }),
            scenes = scenes,
            assets = project.assets.filterNot { it.isBuiltin }.associate { it.id to it.source },
            settings = project.settings,
        )
    }

    /**
     * Manifest XML for the game runtime (used by the APK packager).
     * The package id/app name only contain validated characters.
     */
    fun manifest(prepared: PreparedExport): String {
        val orientation = when (prepared.orientation) {
            BuildSettings.ORIENTATION_PORTRAIT -> "portrait"
            BuildSettings.ORIENTATION_AUTO_LANDSCAPE -> "sensorLandscape"
            else -> "landscape"
        }
        return """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="${prepared.packageId}">
                <application
                    android:label="${escapeXml(prepared.appName)}"
                    android:icon="@mipmap/ic_launcher"
                    android:isGame="true"
                    android:hardwareAccelerated="true">
                    <activity
                        android:name="com.first2d.player.First2DPlayerActivity"
                        android:exported="true"
                        android:screenOrientation="$orientation"
                        android:configChanges="orientation|screenSize|screenLayout|keyboardHidden|density|uiMode">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent()
    }

    fun escapeXml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}

class ExportException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
