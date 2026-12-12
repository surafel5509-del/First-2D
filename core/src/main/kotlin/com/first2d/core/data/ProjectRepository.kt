package com.first2d.core.data

import com.first2d.core.model.GameProject
import com.first2d.core.model.Ids
import com.first2d.core.model.Scene

/** Dashboard entry: enough to render a project card without loading scenes. */
data class ProjectSummary(
    val id: String,
    val name: String,
    val sceneCount: Int,
    val assetCount: Int,
    val updatedAt: Long,
    val appName: String,
    val packageId: String,
) {
    val displayName: String get() = name.ifBlank { "Untitled game" }
}

/**
 * High-level project persistence: save/load/duplicate projects and enumerate
 * what exists in storage.
 *
 * The repository is deliberately synchronous. The editor runs it on a
 * background dispatcher and keeps the UI logic in Compose, which is easier to
 * test than callback plumbing. Errors are raised as [ProjectFormatException]
 * with actionable messages that the editor shows in its console.
 */
class ProjectRepository(
    private val storage: ProjectStorage,
    private val root: String = "projects",
) {
    fun projectDir(projectId: String): String = "$root/$projectId"

    fun saveProject(project: GameProject) {
        val dir = projectDir(project.id)
        val sceneOrder = project.scenes.map { it.id }
        storage.write("$dir/project.json", ProjectFormat.encodeProject(project, sceneOrder))
        for (scene in project.scenes) {
            storage.write(ProjectFormat.scenePath(dir, scene.id), ProjectFormat.encodeScene(scene))
        }
    }

    /** Saves one scene only; used by autosave while editing. */
    fun saveScene(project: GameProject, scene: Scene) {
        val dir = projectDir(project.id)
        storage.write(ProjectFormat.scenePath(dir, scene.id), ProjectFormat.encodeScene(scene))
    }

    fun saveProjectHeader(project: GameProject) {
        val dir = projectDir(project.id)
        storage.write("$dir/project.json", ProjectFormat.encodeProject(project, project.scenes.map { it.id }))
    }

    fun loadProject(projectId: String): GameProject {
        val dir = projectDir(projectId)
        val headerText = storage.read("$dir/project.json")
            ?: throw ProjectFormatException("Project '$projectId' was not found")
        val header = ProjectFormat.decodeProjectHeader(headerText)

        // Tolerate a missing `sceneOrder` (older/hand-made files) by scanning.
        val sceneIds = if (header.sceneIds.isNotEmpty()) {
            header.sceneIds
        } else {
            storage.list("$dir/scenes").filter { it.endsWith(".json") }.map { it.removeSuffix(".json") }
        }
        val scenes = ArrayList<Scene>()
        val problems = ArrayList<String>()
        for (sceneId in sceneIds) {
            val text = storage.read(ProjectFormat.scenePath(dir, sceneId))
            if (text == null) {
                problems += "Missing scene file for '$sceneId'"
                continue
            }
            try {
                scenes += ProjectFormat.decodeScene(text)
            } catch (e: ProjectFormatException) {
                problems += "Scene '$sceneId' failed to load: ${e.message}"
            }
        }
        if (scenes.isEmpty()) {
            val detail = problems.firstOrNull() ?: "no scenes found"
            throw ProjectFormatException("Project '${header.name}' has no usable scenes ($detail)")
        }
        val start = if (scenes.any { it.id == header.startSceneId }) header.startSceneId else scenes.first().id
        return GameProject(
            id = header.id,
            name = header.name,
            build = header.build,
            scenes = scenes,
            assets = header.assets,
            startSceneId = start,
            settings = header.settings,
            createdAt = header.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
            updatedAt = header.updatedAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
        )
    }

    fun listProjects(): List<ProjectSummary> {
        val dirs = storage.list(root)
        val summaries = ArrayList<ProjectSummary>()
        for (id in dirs) {
            val text = storage.read("$root/$id/project.json") ?: continue
            try {
                val header = ProjectFormat.decodeProjectHeader(text)
                summaries += ProjectSummary(
                    id = header.id,
                    name = header.name,
                    sceneCount = header.sceneIds.size,
                    assetCount = header.assets.size,
                    updatedAt = header.updatedAt,
                    appName = header.build.appName,
                    packageId = header.build.packageId,
                )
            } catch (_: ProjectFormatException) {
                // A broken project should not hide the rest of the dashboard;
                // it is skipped here and surfaces when opened.
            }
        }
        return summaries.sortedByDescending { it.updatedAt }
    }

    fun deleteProject(projectId: String) {
        storage.delete(projectDir(projectId))
    }

    fun renameProject(projectId: String, newName: String): GameProject {
        val project = loadProject(projectId)
        val trimmed = newName.trim().ifBlank { project.name }
        val renamed = project.copy(name = trimmed, build = project.build.copy(appName = project.build.appName))
        saveProject(renamed)
        return renamed
    }

    /** Deep-copies a project under a fresh id; used by "Duplicate". */
    fun duplicateProject(projectId: String, newName: String? = null): GameProject {
        val source = loadProject(projectId)
        val copy = source.copy(
            id = Ids.project(),
            name = newName?.trim()?.ifBlank { null } ?: "${source.name} copy",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
        )
        saveProject(copy)
        copyAssetFiles(source.id, copy.id)
        return copy
    }

    /** Copies imported asset binaries to the duplicated project. */
    private fun copyAssetFiles(fromProjectId: String, toProjectId: String) {
        val fromDir = "$root/$fromProjectId/assets"
        val toDir = "$root/$toProjectId/assets"
        for (name in storage.list(fromDir)) {
            val bytes = storage.readBytes("$fromDir/$name") ?: continue
            storage.writeBytes("$toDir/$name", bytes)
        }
    }

    fun projectExists(projectId: String): Boolean =
        storage.exists("$root/$projectId/project.json")
}
