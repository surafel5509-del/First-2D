package dev.first2d.editor

import dev.first2d.editor.scene.AnimationDraft
import dev.first2d.editor.scene.EditSession
import dev.first2d.editor.scene.Viewport
import dev.first2d.editor.scene.TileBrush
import dev.first2d.engine.audio.AudioVoice
import dev.first2d.engine.behaviour.Behaviour
import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.engine.scene.Layer
import dev.first2d.projects.Project
import dev.first2d.projects.spritePath
import dev.first2d.runtime.*

internal enum class Sheet {
    PREFAB, PREFABS, COMPONENTS, WORLD, SCENES, BACKDROP, DELETE_SCENE, ADD, ROLE, LAYER, SAVE_FAILURE, ASSETS, DELETE_IMAGE,
    EXPORT, ICON, ORIENTATION, ANIMATION, AUDIO, CUE, SOUNDS, LOGIC, CONNECT, SIGNALS, SIGNAL_LINK, SIGNAL_PICK, LIGHTING,
    PARENT, BEHAVIOUR, BEHAVIOUR_EDIT
}

internal class Workspace(val studio: Studio, initial: Project) {
    val session = EditSession(initial, ::save)
    var worldDraft = initial.scene.world
    var worldTab = WorldTab.LEVEL
    /** Working copy shown in the behaviour editor; it becomes an edit only on Apply. */
    var behaviourDraft: Behaviour? = null
    /** Where Back goes from the behaviour editor: the chooser when one was opened, otherwise out of the sheet. */
    var behaviourReturn: Sheet? = null
    val build = ExportForm()
    val wiring = Wiring()
    var signal = SignalDraft()
    val viewport = Viewport(session, studio.prefs)
    val brush = TileBrush(session, viewport, studio::inform)
    val paletteScroll = Scroll()
    var painting = false
        set(value) { brush.cancel(); field = value; paletteScroll.reset() }
    val renderer = SceneRenderer { session.project.spritePath(it) }
    var animation: AnimationDraft? = null
    var componentDraft: ComponentDraft? = null
    var pendingRemoval: dev.first2d.projects.ImageAsset? = null
    var audition: String? = null
    var pausedAudio = false
    var soundId: String? = null
    var importing = false
    val folders = mutableSetOf<Layer>()
    val hierarchyScroll = Scroll()
    var hierarchyFilter = ""
    val inspectorScroll = Scroll()
    val sheetScroll = Scroll()
    var sheet: Sheet? = null
        set(value) {
            if (field == Sheet.AUDIO && value != Sheet.AUDIO) stopSound()
            field = value
            sheetScroll.reset()
        }
    /** The mixer voice sounding in the audio sheet; it rides the interface bus, like every editor sound. */
    var auditionVoice: AudioVoice? = null
    fun stopSound() { audition = null; pausedAudio = false; auditionVoice?.let(studio.host.audio::stop); auditionVoice = null }

    /** The audition finished on its own: drop its highlight and leave the rest of the editor's sound alone. */
    fun auditionEnded(id: String) {
        if (audition != id) return
        audition = null; pausedAudio = false; auditionVoice = null
        studio.host.redraw()
    }
    var preview: Player? = null
    var hierarchy = true
    var inspector = true
    private var initialized = false
    private var saveNumber = 0
    private var saving = false
    var saveError: String? = null
        private set

    private fun save(project: Project) {
        val revision = ++saveNumber
        saving = true
        saveError = null
        studio.host.disk({ studio.store.save(project) }) { result ->
            // Remember every successful write, even if a later queued change ends up failing.
            result.onSuccess { studio.remember(project) }
            if (revision != saveNumber) return@disk
            saving = false
            result.onFailure {
                saveError = it.message ?: "Check available space on your device."
                studio.inform("Autosave failed. Tap Save failed to retry.")
            }
            studio.host.redraw()
        }
    }

    /** Where Play keeps this project's save. It belongs to the game, not the project: backups and exports never carry it. */
    private val saveKey get() = "save.${session.project.id}"
    private fun stopGame() { preview?.flushSave(); preview = null; studio.host.audio.stop() }
    fun retry() { sheet = null; save(session.project) }
    fun consumeBack(): Boolean = when {
        preview != null -> { stopGame(); true }
        build.running -> true
        importing -> { studio.inform("Importing asset…"); true }
        sheet != null -> {
            sheet = when (sheet) {
                Sheet.CONNECT, Sheet.SIGNALS -> Sheet.LOGIC
                Sheet.SIGNAL_LINK -> Sheet.SIGNALS
                Sheet.SIGNAL_PICK -> Sheet.SIGNAL_LINK
                Sheet.ICON, Sheet.ORIENTATION -> Sheet.EXPORT
                Sheet.SOUNDS, Sheet.CUE -> Sheet.AUDIO
                Sheet.DELETE_IMAGE -> Sheet.ASSETS
                Sheet.DELETE_SCENE -> Sheet.SCENES
                Sheet.BEHAVIOUR_EDIT -> behaviourReturn
                else -> null
            }
            true
        }
        painting -> { painting = false; true }
        saving -> { studio.inform("Finishing autosave…"); true }
        saveError != null -> { sheet = Sheet.SAVE_FAILURE; true }
        else -> false
    }

    fun draw(ui: Ui) = with(ui) {
        preview?.let { it.draw(ui); return@with }
        if (!initialized) { inspector = w >= 920f; initialized = true }
        val small = w < 920f
        if (small && hierarchy && inspector) hierarchy = false
        val top = if (compact) 55f else 63f
        val left = if (!hierarchy || painting) 0f else if (compact) 188f else 207f
        val right = if (!inspector && !painting) 0f else if (compact) 226f else 252f
        header(ui, top)
        if (hierarchy && !painting) hierarchyPanel(ui, Box(0f, top, left, h - top))
        val stage = Box(left, top, w - left - right, h - top)
        canvasPanel(ui, stage)
        if (painting) tilePanel(ui, Box(w - right, top, right, h - top))
        else if (inspector) inspectorPanel(ui, Box(w - right, top, right, h - top))
        sheet?.let { showSheet(ui, it) }
        if (importing || build.running) controls.clear()
    }

    private fun header(ui: Ui, height: Float) = with(ui) {
        val cy = height / 2f
        s.rect(Box(0f, 0f, w, height), Theme.panel)
        s.line(0f, height, w, height, Theme.border)
        tool(Box(7f, cy - 22f, 44f, 44f), "arrow-left", "Back", color = Theme.text, size = 23f) { studio.back() }
        val mid = w / 2f
        label(session.project.name, 58f, cy - 9f, mid - 218f, 17f, weight = Weight.MEDIUM)
        val status = when { saving -> "Saving…"; saveError != null -> "Save failed"; else -> "Saved" }
        val color = if (saveError == null) Theme.muted else Theme.danger
        val info = Box(58f, cy + 2f, 14f, 20f)
        icon(if (saveError == null) "save" else "circle-alert", info, color, 13f)
        s.text(status, info.right + 5f, info.cy, 13f, color)
        if (saveError != null) controls.hit(Box(54f, 0f, 150f, height), "Save failed") { sheet = Sheet.SAVE_FAILURE }
        val undo = Box(mid - 152f, cy - 21f, 42f, 42f)
        fun history(area: Box, icon: String, label: String, enabled: Boolean, action: () -> Unit) {
            if (enabled) tool(area, icon, label, color = Theme.text, onTap = action)
            else icon(icon, area, 0xff5e616d.toInt())
        }
        history(undo, "undo-2", "Undo", session.canUndo) { session.undo() }
        history(undo.translate(44f, 0f), "redo-2", "Redo", session.canRedo) { session.redo() }
        button(Box(mid - 50f, cy - 20f, 100f, 40f), "Play", "play", primary = true, font = 15f) {
            preview = Player(session.project, studio.host.audio, editor = true,
                saved = studio.host.text(saveKey), persist = { studio.host.setText(saveKey, it) }) { stopGame() }
        }
        val settings = Box(w - 54f, cy - 22f, 44f, 44f)
        tool(settings, "settings", "Settings") { studio.dialog = Dialog.Settings }
        if (w < 860f) tool(settings.translate(-202f, 0f), "images", "Assets") { sheet = Sheet.ASSETS }
        else button(Box(settings.x - 268f, cy - 20f, 106f, 40f), "Assets", "images", font = 15f) { sheet = Sheet.ASSETS }
        val exportX = if (w < 860f) settings.x - 254f else settings.x - 322f
        if (w < 1000f) tool(Box(exportX, cy - 22f, 44f, 44f), "package", "Export") { export() }
        else button(Box(settings.x - 383f, cy - 20f, 106f, 40f), "Export", "package", font = 15f) { export() }
        button(Box(settings.x - 153f, cy - 20f, 144f, 40f), "Add object", "plus", font = 15f) {
            sheet = Sheet.ADD
        }
    }
}
