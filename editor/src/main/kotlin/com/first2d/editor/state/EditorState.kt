package com.first2d.editor.state

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.first2d.core.data.ProjectRepository
import com.first2d.core.data.ProjectSummary
import com.first2d.core.demo.DemoGames
import com.first2d.core.editor.ObjectTemplate
import com.first2d.core.editor.SceneEdit
import com.first2d.core.editor.SceneEditor
import com.first2d.core.model.AssetInfo
import com.first2d.core.model.GameObject
import com.first2d.core.model.GameProject
import com.first2d.core.model.Ids
import com.first2d.core.model.Scene
import com.first2d.core.model.Vec2
import com.first2d.core.play.PlaySession
import com.first2d.editor.design.ConsoleLevel
import com.first2d.renderer.WorldView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Single source of truth for the editor UI.
 *
 * Responsibilities:
 *  - own the loaded project, current scene, selection and camera;
 *  - apply [SceneEdit]s through the core [SceneEditor] and feed an undo/redo
 *    history;
 *  - autosave the edited scene after a short idle period (and on demand);
 *  - run Play sessions and surface their messages in the console.
 *
 * Compose observes the `mutableStateOf` properties directly, so no event bus is
 * needed. Persistence work hops to [Dispatchers.IO]; all UI-visible state is
 * mutated on the main dispatcher.
 */
/** Active pointer tool in the viewport. */
enum class Tool { Select, Multi, Pan, Add, Tile }

class EditorState(
    private val repository: ProjectRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    /** Where play-mode sound goes; the app injects a real backend, tests none. */
    private val audio: com.first2d.core.audio.AudioBackend = com.first2d.core.audio.SilentAudio,
) {
    // ------------------------------------------------------------------
    // Screen routing
    // ------------------------------------------------------------------

    enum class Screen { Welcome, Dashboard, Editor, Settings, Build }

    var screen by mutableStateOf(Screen.Welcome)
        private set

    fun go(target: Screen) {
        screen = target
    }

    // ------------------------------------------------------------------
    // Project list
    // ------------------------------------------------------------------

    val projects = mutableStateListOf<ProjectSummary>()
    var projectsLoading by mutableStateOf(false)
        private set
    var storageError by mutableStateOf<String?>(null)
        private set

    fun refreshProjects() {
        projectsLoading = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { repository.listProjects() } }
            projectsLoading = false
            result.onSuccess {
                projects.clear()
                projects.addAll(it)
                storageError = null
            }.onFailure {
                storageError = it.message ?: "Could not read project storage"
            }
        }
    }

    // ------------------------------------------------------------------
    // Open project
    // ------------------------------------------------------------------

    var project by mutableStateOf<GameProject?>(null)
        private set
    var scene by mutableStateOf<Scene?>(null)
        private set
    var selectedObjectId by mutableStateOf<String?>(null)
        private set
    var openError by mutableStateOf<String?>(null)
        private set

    /** Non-blocking status ("Saved just now"), shown in the status bar. */
    var saveStatus by mutableStateOf("Ready")
    var isDirty by mutableStateOf(false)
        private set

    private var autosaveJob: Job? = null
    private var undoStack = ArrayDeque<Scene>()
    private var redoStack = ArrayDeque<Scene>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    val selectedObject: GameObject?
        get() = selectedObjectId?.let { id -> scene?.objectById(id) }

    // ------------------------------------------------------------------
    // Viewport / tools
    // ------------------------------------------------------------------

    var tool by mutableStateOf(Tool.Select)
    var pendingTemplate by mutableStateOf(ObjectTemplate.Rectangle)
    var snapEnabled by mutableStateOf(true)
    var gridVisible by mutableStateOf(true)
    var gridSize by mutableStateOf(64)
    var showColliders by mutableStateOf(false)
    var consoleVisible by mutableStateOf(true)

    /**
     * Resolves a project-relative asset source (e.g. `assets/hero.png`) to an
     * absolute file. The app module installs this so the editor package does
     * not need to know where app-private storage lives.
     */
    var assetFileResolver: ((String) -> java.io.File?)? = null

    // ------------------------------------------------------------------
    // Camera. Held as observable Compose state (not just inside WorldView) so
    // the zoom readout, fit commands and inspector stay in sync with gestures.
    // ------------------------------------------------------------------

    var camera by mutableStateOf(Vec2(1280f, 540f))
    var zoom by mutableStateOf(0.45f)
    var viewportWidth by mutableStateOf(1920f)
    var viewportHeight by mutableStateOf(1080f)

    /** A snapshot of the camera maths for hit-testing and fit calculations. */
    fun worldView(): WorldView = WorldView(
        camera = camera,
        zoom = zoom,
        viewportWidth = viewportWidth,
        viewportHeight = viewportHeight,
    )

    fun setCamera(next: Vec2, nextZoom: Float = zoom) {
        camera = next
        zoom = nextZoom.coerceIn(0.08f, 6f)
    }

    fun panCameraBy(dxScreen: Float, dyScreen: Float) {
        camera = Vec2(camera.x - dxScreen / zoom, camera.y - dyScreen / zoom)
    }

    fun zoomByPercent(percent: Float) {
        zoom = (percent / 100f).coerceIn(0.08f, 6f)
    }

    // ------------------------------------------------------------------
    // Console
    // ------------------------------------------------------------------

    data class LogLine(val level: ConsoleLevel, val text: String, val timestamp: Long = System.currentTimeMillis())

    val console = mutableStateListOf<LogLine>()

    fun log(level: ConsoleLevel, text: String) {
        console.add(LogLine(level, text))
        if (console.size > 300) console.removeAt(0)
    }

    fun info(text: String) = log(ConsoleLevel.Info, text)
    fun success(text: String) = log(ConsoleLevel.Success, text)
    fun warn(text: String) = log(ConsoleLevel.Warning, text)
    fun error(text: String) = log(ConsoleLevel.Error, text)

    // ------------------------------------------------------------------
    // Project lifecycle
    // ------------------------------------------------------------------

    /**
     * Creates and opens a new project. [starter] decides between the built-in
     * demo level and an empty-but-playable starter scene.
     */
    fun createProject(
        name: String,
        useStarterScene: Boolean,
        packageId: String? = null,
        template: com.first2d.core.demo.GameTemplate? = null,
    ) {
        scope.launch {
            saveStatus = "Creating project…"
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val safeName = name.trim().ifBlank { "Untitled game" }
                    val base = when {
                        template != null -> com.first2d.core.demo.ProjectTemplates.create(template, safeName, packageId)
                        useStarterScene -> DemoGames.starterProject(safeName)
                        else -> {
                            val scene = DemoGames.blankScene("Scene 1")
                            GameProject(
                                id = Ids.project(),
                                name = safeName,
                                build = com.first2d.core.model.BuildSettings(
                                    packageId = packageId?.takeIf { it.isNotBlank() }
                                        ?: "com.first2d.${Ids.sanitizeFileName(safeName).lowercase().replace("_", "")}",
                                    appName = safeName,
                                ),
                                scenes = listOf(scene),
                                assets = DemoGames.builtinAssets(),
                                startSceneId = scene.id,
                            )
                        }
                    }
                    repository.saveProject(base)
                    repository.loadProject(base.id)
                }
            }
            result.onSuccess {
                projects.clear()
                projects.addAll(repository.listProjects())
                openLoadedProject(it)
                info("Created '${it.name}' with ${it.scenes.size} scene(s)")
            }.onFailure {
                openError = it.message ?: "Could not create project"
                error("Create failed: ${it.message}")
                saveStatus = "Create failed"
            }
        }
    }

    fun openProject(projectId: String) {
        scope.launch {
            saveStatus = "Opening…"
            val result = withContext(Dispatchers.IO) { runCatching { repository.loadProject(projectId) } }
            result.onSuccess {
                openLoadedProject(it)
            }.onFailure {
                openError = it.message ?: "Could not open project"
                error("Open failed: ${it.message}")
                saveStatus = "Open failed"
            }
        }
    }

    private fun openLoadedProject(loaded: GameProject) {
        project = loaded
        openError = null
        undoStack.clear()
        redoStack.clear()
        console.clear()
        val start = loaded.startScene ?: loaded.scenes.first()
        scene = start
        selectedObjectId = null
        zoom = 0.4f
        camera = Vec2(start.width / 2f, start.height / 2f)
        // Keep the real viewport size once the view reports it; the defaults are
        // only used before the first layout pass.
        if (viewportWidth <= 0f) viewportWidth = 1920f
        if (viewportHeight <= 0f) viewportHeight = 1080f
        isDirty = false
        saveStatus = "All changes saved"
        screen = Screen.Editor
        info("Opened '${loaded.name}' — ${loaded.scenes.size} scene(s), ${loaded.assets.size} asset(s)")
        refreshProjectsQuietly()
    }

    private fun refreshProjectsQuietly() {
        scope.launch {
            val list = withContext(Dispatchers.IO) { runCatching { repository.listProjects() }.getOrDefault(emptyList()) }
            projects.clear()
            projects.addAll(list)
        }
    }

    fun closeProject() {
        autosaveJob?.cancel()
        // Capture the project/scene *now*: clearing them below must not race the
        // background write.
        val proj = project
        val current = scene
        if (proj != null && current != null) {
            scope.launch { persistSnapshot(proj, current, silent = true) }
        }
        project = null
        scene = null
        selectedObjectId = null
        playSession = null
        screen = Screen.Dashboard
        refreshProjects()
    }

    // ------------------------------------------------------------------
    // Scene selection
    // ------------------------------------------------------------------

    fun selectScene(sceneId: String) {
        val proj = project ?: return
        val next = proj.sceneById(sceneId) ?: return
        stopPlay()
        scene = next
        selectedObjectId = null
        camera = Vec2(next.width / 2f, next.height / 2f)
        fitScene()
        info("Switched to scene '${next.name}'")
    }

    /** Selects an object and centres nothing (camera stays where the user put it). */
    fun select(objectId: String?) {
        selectedObjectId = objectId
        multiSelection.clear()
    }

    // ------------------------------------------------------------------
    // Multi-selection
    // ------------------------------------------------------------------

    /** Additional selected objects, excluding the primary selection. */
    val multiSelection = mutableStateListOf<String>()

    /** Every selected object id, primary first. */
    val selectionIds: List<String>
        get() = listOfNotNull(selectedObjectId) + multiSelection.filter { it != selectedObjectId }

    val selectionCount: Int get() = selectionIds.size

    /** Adds or removes [objectId] from the selection (tap with multi-select on). */
    fun toggleMultiSelect(objectId: String) {
        if (objectId == selectedObjectId) {
            selectedObjectId = multiSelection.removeLastOrNull()
            return
        }
        if (multiSelection.contains(objectId)) {
            multiSelection.remove(objectId)
        } else {
            multiSelection.add(objectId)
        }
    }

    fun selectMany(ids: List<String>) {
        selectedObjectId = ids.firstOrNull()
        multiSelection.clear()
        multiSelection.addAll(ids.drop(1))
    }

    fun clearSelection() {
        selectedObjectId = null
        multiSelection.clear()
    }

    /** All currently selected objects that still exist. */
    fun selectedObjects(): List<GameObject> {
        val current = scene ?: return emptyList()
        return selectionIds.mapNotNull { current.objectById(it) }
    }

    /** Applies a [SceneEditor] result directly, as one undo step. */
    private fun applyEditorResult(result: com.first2d.core.editor.EditResult) {
        if (!result.changed) {
            result.message?.let { info(it) }
            return
        }
        undoStack.addLast(scene ?: return)
        redoStack.clear()
        applyScene(result.scene)
        result.message?.let { info(it) }
    }

    /** Live drags of a multi-selection move every object together. */
    fun moveSelectionBy(dx: Float, dy: Float, recordHistory: Boolean = true) {
        val ids = selectionIds
        if (ids.isEmpty()) return
        if (ids.size == 1) {
            edit(SceneEdit.MoveObject(ids.first(), dx, dy), recordHistory)
        } else {
            edit(SceneEdit.MoveMany(ids, dx, dy), recordHistory)
        }
    }

    fun duplicateSelection() {
        val ids = selectionIds
        if (ids.isEmpty()) return
        val before = scene?.objects?.map { it.id }?.toSet().orEmpty()
        edit(if (ids.size == 1) SceneEdit.DuplicateObject(ids.first()) else SceneEdit.DuplicateMany(ids))
        val created = scene?.objects?.filter { it.id !in before }?.map { it.id }.orEmpty()
        selectMany(created)
    }

    fun deleteSelection() {
        val ids = selectionIds
        if (ids.isEmpty()) return
        edit(if (ids.size == 1) SceneEdit.DeleteObject(ids.first()) else SceneEdit.DeleteMany(ids))
        clearSelection()
    }

    // ------------------------------------------------------------------
    // Layout and generation tools
    // ------------------------------------------------------------------

    fun alignSelection(edge: com.first2d.core.editor.AlignEdge) {
        val ids = selectionIds
        if (ids.size < 2) {
            warn("Select two or more objects to align")
            return
        }
        val current = scene ?: return
        applyEditorResult(SceneEditor(current).align(ids, edge))
    }

    fun distributeSelection(horizontal: Boolean) {
        val ids = selectionIds
        if (ids.size < 3) {
            warn("Select three or more objects to distribute")
            return
        }
        val current = scene ?: return
        applyEditorResult(SceneEditor(current).distribute(ids, horizontal))
    }

    /** Grid generator used by the toolbox: drops a run of objects. */
    var generatorColumns by mutableStateOf(4)
    var generatorRows by mutableStateOf(1)
    var generatorSpacingX by mutableStateOf(160f)
    var generatorSpacingY by mutableStateOf(160f)

    fun generateGrid(template: com.first2d.core.editor.ObjectTemplate, origin: Vec2) {
        val current = scene ?: return
        val cursor = pendingInsertPoint
        val point = cursor ?: origin
        undoStack.addLast(current)
        redoStack.clear()
        val result = SceneEditor(current).generate(
            template = template,
            origin = point,
            columns = generatorColumns,
            rows = generatorRows,
            spacingX = generatorSpacingX,
            spacingY = generatorSpacingY,
        )
        applyScene(result.scene)
        result.message?.let { success(it) }
    }

    /** Last tap position in world space, where generated objects appear. */
    var pendingInsertPoint: Vec2? = null

    /** Scene camera authoring knobs surfaced in the inspector. */
    fun updateCamera(block: (com.first2d.core.model.SceneCamera) -> com.first2d.core.model.SceneCamera) {
        val current = scene ?: return
        val updated = block(current.camera)
        edit(SceneEdit.SetCamera(updated), recordHistory = false)
    }

    fun setSceneMusic(assetId: String?) {
        edit(SceneEdit.SetMusic(assetId))
    }

    /** Lighting preview toggle for the editor viewport. */
    var showLighting by mutableStateOf(false)

    // ------------------------------------------------------------------
    // Tile brush
    // ------------------------------------------------------------------

    /** Template stamped by the tile brush. */
    var tileTemplate by mutableStateOf(com.first2d.core.editor.ObjectTemplate.Platform)

    /** Size of one painted tile cell, in world units. */
    var tileCellSize by mutableStateOf(64f)

    /** Erase mode removes tiles instead of adding them. */
    var tileErase by mutableStateOf(false)

    // ------------------------------------------------------------------
    // Level validation
    // ------------------------------------------------------------------

    /** Most recent validation report for the open scene, shown in the toolbox. */
    var lastValidation by mutableStateOf<com.first2d.core.editor.LevelValidator.Report?>(null)

    /** Validates the open scene and logs a readable summary. */
    fun validateCurrentScene() {
        val proj = project ?: return
        val current = scene ?: return
        val report = com.first2d.core.editor.LevelValidator.validateScene(current, proj)
        lastValidation = report
        when {
            report.issues.isEmpty() -> success("Validation passed: '${current.name}' looks playable")
            report.errors.isNotEmpty() -> {
                error("Validation: ${report.errors.size} error(s)")
                report.errors.take(4).forEach { error(it.message) }
            }
            else -> {
                warn("Validation: ${report.warnings.size} warning(s)")
                report.warnings.take(4).forEach { warn(it.message) }
            }
        }
        report.issues.filter { it.severity == com.first2d.core.editor.LevelValidator.Severity.Info }
            .take(3)
            .forEach { info(it.message) }
    }

    /** Validates every scene in the project. */
    fun validateProject() {
        val proj = project ?: return
        val reports = com.first2d.core.editor.LevelValidator.validateProject(proj)
        val errors = reports.sumOf { it.errors.size }
        val warnings = reports.sumOf { it.warnings.size }
        if (errors == 0 && warnings == 0) {
            success("All ${reports.size} scene(s) passed validation")
        } else {
            warn("Project validation: $errors error(s), $warnings warning(s) across ${reports.size} scene(s)")
            reports.filter { it.issues.isNotEmpty() }.forEach { report ->
                report.issues.take(3).forEach { issue -> warn("${report.sceneName}: ${issue.message}") }
            }
        }
    }

    /** Explains the tile brush the first time it is used. */
    fun toolboxOpenHint() {
        if (tool == Tool.Tile) {
            info("Tile brush: drag on the canvas to paint ${tileTemplate.displayName.lowercase()} tiles")
        }
    }

    /** Paints (or erases) tiles over a world-space rectangle. */
    fun paintTiles(bounds: com.first2d.core.model.Rect2) {
        val current = scene ?: return
        val result = SceneEditor(current).paintGrid(
            template = tileTemplate,
            bounds = bounds,
            cellWidth = tileCellSize,
            cellHeight = tileCellSize,
            erase = tileErase,
        )
        applyEditorResult(result)
    }

    /** Centers the view on an object (used from the hierarchy long-press). */
    fun focusObject(objectId: String) {
        val obj = scene?.objectById(objectId) ?: return
        selectedObjectId = objectId
        camera = obj.transform.position
        if (zoom < 0.6f) zoom = 0.8f
    }

    // ------------------------------------------------------------------
    // Edits, undo/redo, autosave
    // ------------------------------------------------------------------

    /**
     * Applies an edit through the core editor. [recordHistory] is false while a
     * drag is in progress so a single gesture produces one undo step.
     */
    fun edit(edit: SceneEdit, recordHistory: Boolean = true) {
        val current = scene ?: return
        val editor = SceneEditor(current)
        val result = editor.apply(edit)
        if (!result.changed) {
            result.message?.let { info(it) }
            return
        }
        if (recordHistory) undoStack.addLast(current)
        redoStack.clear()
        applyScene(result.scene)
        result.message?.let { info(it) }
    }

    /** Begins a gesture: remembers the scene so the whole drag is one undo step. */
    private var gestureBase: Scene? = null

    fun beginGesture() {
        gestureBase = scene
    }

    fun gestureEdit(edit: SceneEdit) {
        val current = scene ?: return
        val result = SceneEditor(current).apply(edit)
        if (!result.changed) return
        applyScene(result.scene)
    }

    fun endGesture(changed: Boolean) {
        val base = gestureBase ?: return
        gestureBase = null
        if (changed && scene != base) {
            undoStack.addLast(base)
            redoStack.clear()
        }
    }

    private fun applyScene(next: Scene) {
        scene = next
        val proj = project ?: return
        project = proj.replaceScene(next)
        isDirty = true
        saveStatus = "Unsaved changes"
        scheduleAutosave()
    }

    fun undo() {
        val previous = undoStack.removeLastOrNull() ?: return
        val current = scene ?: return
        redoStack.addLast(current)
        applyScene(previous)
        selectedObjectId = selectedObjectId?.takeIf { previous.objectById(it) != null }
        info("Undo")
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        val current = scene ?: return
        undoStack.addLast(current)
        applyScene(next)
        selectedObjectId = selectedObjectId?.takeIf { next.objectById(it) != null }
        info("Redo")
    }

    private fun scheduleAutosave() {
        autosaveJob?.cancel()
        autosaveJob = scope.launch {
            delay(700)
            persistScene(silent = true)
        }
    }

    /** Forces a save now (e.g. on backgrounding or closing the project). */
    fun flushSave() {
        autosaveJob?.cancel()
        if (isDirty) scope.launch { persistScene(silent = true) }
    }

    /** User-initiated save from the toolbar; always reports in the console. */
    fun saveNow() {
        autosaveJob?.cancel()
        scope.launch { persistScene(silent = false) }
    }

    private suspend fun persistScene(silent: Boolean) {
        val proj = project ?: return
        val current = scene ?: return
        persistSnapshot(proj, current, silent)
    }

    /**
     * Writes one scene plus the project header for an explicit snapshot. The
     * parameters (rather than reading [project]/[scene]) mean closing a project
     * or switching quickly can never drop the final edits.
     */
    private suspend fun persistSnapshot(proj: GameProject, current: Scene, silent: Boolean) {
        saveStatus = "Saving…"
        val snapshot = proj.replaceScene(current)
        val result = withContext(Dispatchers.IO) {
            runCatching {
                repository.saveScene(snapshot, current)
                repository.saveProjectHeader(snapshot)
            }
        }
        result.onSuccess {
            // Only clear the dirty flag if the user has not typed since the save
            // started; otherwise keep the warning visible.
            if (project?.id == proj.id && scene?.id == current.id && scene == current) isDirty = false
            saveStatus = "Saved ${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())}"
            if (!silent) success("Saved '${current.name}'")
        }.onFailure {
            saveStatus = "Save failed"
            error("Save failed: ${it.message}")
        }
    }

    /** Persists the full project (build settings, scenes order). */
    fun saveProjectMeta() {
        val proj = project ?: return
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { repository.saveProject(proj) } }
            result.onSuccess {
                isDirty = false
                saveStatus = "Saved"
                success("Project settings saved")
            }.onFailure {
                error("Save failed: ${it.message}")
            }
        }
    }

    // ------------------------------------------------------------------
    // Scene list operations
    // ------------------------------------------------------------------

    fun addScene(name: String? = null) {
        val proj = project ?: return
        val index = proj.scenes.size + 1
        val base = DemoGames.blankScene(name?.trim()?.ifBlank { null } ?: "Scene $index")
        val sceneWithName = base.copy(name = uniqueSceneName(base.name, proj.scenes.map { it.name }))
        val updated = proj.withSceneAdded(sceneWithName)
        project = updated
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { repository.saveProject(updated) } }
            selectScene(sceneWithName.id)
            success("Added scene '${sceneWithName.name}'")
        }
    }

    fun renameScene(sceneId: String, newName: String) {
        val proj = project ?: return
        val target = proj.sceneById(sceneId) ?: return
        val renamed = target.copy(name = newName.trim().ifBlank { target.name })
        project = proj.replaceScene(renamed)
        if (scene?.id == sceneId) scene = renamed
        scheduleAutosave()
        saveProjectMeta()
    }

    fun duplicateScene(sceneId: String) {
        val proj = project ?: return
        val source = proj.sceneById(sceneId) ?: return
        val copy = source.copy(
            id = Ids.scene(),
            name = uniqueSceneName("${source.name} copy", proj.scenes.map { it.name }),
            objects = source.objects.map { it.copy(id = Ids.objectId()) },
        )
        val updated = proj.withSceneAdded(copy)
        project = updated
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { repository.saveProject(updated) } }
            success("Duplicated scene '${source.name}'")
        }
    }

    fun deleteScene(sceneId: String) {
        val proj = project ?: return
        if (proj.scenes.size <= 1) {
            warn("A project needs at least one scene")
            return
        }
        val target = proj.sceneById(sceneId) ?: return
        val updated = proj.withSceneRemoved(sceneId)
        project = updated
        if (scene?.id == sceneId) {
            scene = updated.sceneById(updated.startSceneId) ?: updated.scenes.first()
            selectedObjectId = null
        }
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    repository.saveProject(updated)
                    repository.saveScene(updated, updated.scenes.first())
                }
            }
            success("Deleted scene '${target.name}'")
        }
    }

    private fun uniqueSceneName(base: String, existing: List<String>): String {
        if (base !in existing) return base
        var n = 2
        while ("$base $n" in existing) n++
        return "$base $n"
    }

    // ------------------------------------------------------------------
    // Toolbar actions
    // ------------------------------------------------------------------

    fun fitScene() {
        val current = scene ?: return
        zoom = SceneEditor(current).fitZoom(viewportWidth, viewportHeight)
        camera = Vec2(current.width / 2f, current.height / 2f)
    }

    /** Zooms about the viewport centre, like the +/- buttons expect. */
    fun zoomBy(factor: Float) {
        zoom = (zoom * factor).coerceIn(0.08f, 6f)
    }

    /** Zooms about an arbitrary screen point (pinch gestures). */
    fun zoomAround(screen: Vec2, factor: Float) {
        val view = worldView()
        val before = view.screenToWorld(screen)
        zoom = (zoom * factor).coerceIn(0.08f, 6f)
        val after = view.screenToWorld(screen)
        camera = Vec2(camera.x + (before.x - after.x), camera.y + (before.y - after.y))
    }

    fun addObjectAt(template: ObjectTemplate, worldPoint: Vec2) {
        val current = scene ?: return
        val editor = SceneEditor(current).apply {
            gridSize = this@EditorState.gridSize
            snappingEnabled = this@EditorState.snapEnabled
        }
        undoStack.addLast(current)
        redoStack.clear()
        val (obj, result) = editor.addAt(template, worldPoint)
        applyScene(result.scene)
        selectedObjectId = obj.id
        result.message?.let { info(it) }
    }

    fun deleteSelected() {
        selectedObjectId?.let {
            edit(SceneEdit.DeleteObject(it))
            selectedObjectId = null
        }
    }

    fun duplicateSelected() {
        val id = selectedObjectId ?: return
        val current = scene ?: return
        edit(SceneEdit.DuplicateObject(id))
        // Select the newest object (the duplicate).
        scene?.objects?.lastOrNull()?.let { selectedObjectId = it.id }
        if (current.id != scene?.id) { /* no-op */ }
    }

    fun renameSelected(newName: String) {
        selectedObjectId?.let { edit(SceneEdit.RenameObject(it, newName)) }
    }

    fun updateTransform(block: (com.first2d.core.model.Transform2D) -> com.first2d.core.model.Transform2D) {
        val obj = selectedObject ?: return
        edit(SceneEdit.SetTransform(obj.id, block(obj.transform)))
    }

    /** Live variant used by drag gestures; pass recordHistory=false. */
    fun setTransformLive(transform: com.first2d.core.model.Transform2D) {
        val obj = selectedObject ?: return
        gestureEdit(SceneEdit.SetTransform(obj.id, transform))
    }

    // ------------------------------------------------------------------
    // Assets
    // ------------------------------------------------------------------

    fun registerImportedAsset(asset: AssetInfo) {
        val proj = project ?: return
        val updated = proj.withAsset(asset)
        project = updated
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    repository.saveProjectHeader(updated)
                    repository.saveScene(updated, scene ?: updated.scenes.first())
                }
            }
            success("Imported '${asset.name}'")
        }
    }

    fun deleteAsset(assetId: String) {
        val proj = project ?: return
        val asset = proj.assetById(assetId) ?: return
        if (asset.isBuiltin) {
            warn("Built-in assets cannot be deleted")
            return
        }
        project = proj.withAssetRemoved(assetId)
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    repository.saveProjectHeader(project!!)
                    // Remove the file too, so deleted art does not accumulate.
                    assetFileResolver?.invoke(asset.source)?.takeIf { it.isFile }?.delete()
                }
            }
            info("Removed asset '${asset.name}'")
        }
    }

    fun renameAsset(assetId: String, name: String) {
        val proj = project ?: return
        val asset = proj.assetById(assetId) ?: return
        if (asset.isBuiltin) return
        project = proj.withAsset(asset.copy(name = name.trim().ifBlank { asset.name }))
        scope.launch {
            withContext(Dispatchers.IO) { runCatching { repository.saveProjectHeader(project!!) } }
        }
    }

    // ------------------------------------------------------------------
    // Build settings
    // ------------------------------------------------------------------

    fun updateBuild(block: (com.first2d.core.model.BuildSettings) -> com.first2d.core.model.BuildSettings) {
        val proj = project ?: return
        project = proj.copy(build = block(proj.build), updatedAt = System.currentTimeMillis())
        isDirty = true
    }

    /** Project-wide gameplay settings (lives, timer, volume, sky). */
    fun updateGameSettings(block: (com.first2d.core.model.GameSettings) -> com.first2d.core.model.GameSettings) {
        val proj = project ?: return
        project = proj.copy(settings = block(proj.settings), updatedAt = System.currentTimeMillis())
        isDirty = true
        saveProjectMeta()
    }

    fun setCameraFollow(follow: Boolean) {
        val current = scene ?: return
        val editor = SceneEditor(current)
        // Camera settings are scene data; route through the scene replacement so
        // autosave and undo stay consistent with every other edit.
        undoStack.addLast(current)
        redoStack.clear()
        val updated = current.copy(camera = current.camera.copy(followPlayer = follow))
        project = project?.replaceScene(updated) ?: project
        applyScene(updated)
    }

    fun setStartScene(sceneId: String) {
        val proj = project ?: return
        if (proj.sceneById(sceneId) == null) return
        project = proj.copy(startSceneId = sceneId)
        saveProjectMeta()
    }

    fun renameProject(newName: String) {
        val proj = project ?: return
        val trimmed = newName.trim().ifBlank { proj.name }
        project = proj.copy(name = trimmed)
        saveProjectMeta()
    }

    fun duplicateProject(projectId: String) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { repository.duplicateProject(projectId) } }
            result.onSuccess { copy ->
                refreshProjects()
                success("Duplicated project as '${copy.name}'")
            }.onFailure { error("Duplicate failed: ${it.message}") }
        }
    }

    fun deleteProject(projectId: String) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { repository.deleteProject(projectId) } }
            result.onSuccess {
                refreshProjects()
                success("Project deleted")
            }.onFailure { error("Delete failed: ${it.message}") }
        }
    }

    fun renameProjectById(projectId: String, newName: String) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { repository.renameProject(projectId, newName) } }
            result.onSuccess {
                refreshProjects()
                success("Renamed project to '${it.name}'")
            }.onFailure { error("Rename failed: ${it.message}") }
        }
    }

    // ------------------------------------------------------------------
    // Play mode
    // ------------------------------------------------------------------

    var playSession by mutableStateOf<PlaySession?>(null)
        private set
    var playInput by mutableStateOf(com.first2d.core.play.PlayerInput.NONE)
    var playDebug by mutableStateOf(false)
    var playTime by mutableStateOf(0f)
        private set

    /** Starts play for the current scene, or restarts a finished run. */
    private var finishedLogged = false

    fun startPlay() {
        val proj = project ?: return
        finishedLogged = false
        val current = scene ?: return
        playSession = PlaySession(
            project = proj,
            startScene = current,
            // Simulate at the project's design resolution; the viewport scales to
            // fit, which keeps camera clamping valid on every screen size.
            viewportWidth = proj.settings.designWidth.toFloat(),
            viewportHeight = proj.settings.designHeight.toFloat(),
            audio = audio,
        ).also { it.startAudio() }
        playInput = com.first2d.core.play.PlayerInput.NONE
        playTime = 0f
        info("Play started — '${current.name}'")
    }

    private var hudAccumulator = 0f

    fun tickPlay(deltaSeconds: Float) {
        val session = playSession ?: return
        val prevWorld = session.world
        val transitioned = session.update(deltaSeconds, playInput)
        playInput = playInput.copy(jumpPressed = false)
        if (transitioned && session.world !== prevWorld) {
            info("Scene transition → '${session.world.initialScene.name}'")
        }
        // Drain messages
        while (session.messages.isNotEmpty()) {
            val msg = session.messages.removeAt(0)
            when {
                msg.contains("missing", true) -> warn(msg)
                else -> info(msg)
            }
        }
        hudAccumulator += deltaSeconds
        if (hudAccumulator >= 0.1f) {
            hudAccumulator = 0f
            playTime = session.elapsedSeconds
        }
        if (session.isFinished && !finishedLogged) {
            finishedLogged = true
            success("Level complete! Score ${session.world.score}")
        }
    }

    /** Stops music when the app goes to the background. */
    fun stopAudio() {
        playSession?.stopAudio()
    }

    fun stopPlay() {
        if (playSession != null) {
            playSession?.stopAudio()
            playSession = null
            playInput = com.first2d.core.play.PlayerInput.NONE
            info("Play stopped")
        }
    }

    fun pausePlay() {
        playSession?.pause()
        info("Paused")
    }

    fun resumePlay() {
        playSession?.resume()
        info("Resumed")
    }

    fun restartPlay() {
        playSession?.restart()
        playTime = 0f
        finishedLogged = false
        info("Restarted")
    }
}
