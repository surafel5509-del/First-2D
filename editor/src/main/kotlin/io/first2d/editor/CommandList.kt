package io.first2d.editor

import io.first2d.editor.model.Dock
import io.first2d.editor.model.Tool
import io.first2d.editor.panels.openScript
import io.first2d.editor.ui.Command

/**
 * Every action the palette can run, built fresh each time it opens.
 *
 * Commands are built from the Studio's current state rather than registered at start-up, so an
 * entry that cannot apply right now is simply absent: the palette never offers "Undo" with an empty
 * history or "Stop" when nothing is playing. Each one calls the same helper its menu item or
 * shortcut calls, which is what keeps undo, validation and save-on-exit identical.
 */
internal fun Studio.commands(): List<Command> {
    val list = ArrayList<Command>()
    val playing = player != null
    val editable = !playing && !doc.editing

    fun add(title: String, group: String, icon: String, keywords: String = "", run: () -> Unit) {
        list.add(Command(title, group, icon, keywords, run))
    }

    if (!playing) {
        add("Play fullscreen", "Play", "play", "run game test f5") { attempt { play(fullscreen = true) } }
        add("Play in dock", "Play", "monitor", "run game test shift f5") { attempt { play(false) } }
    } else {
        add("Pause or resume", "Play", "pause", "freeze stop") {
            layout.paused = !layout.paused
            player?.paused = layout.paused
        }
        add("Single step", "Play", "step-forward", "frame advance tick") { player?.step() }
        add("Stop", "Play", "square", "end stop f5") { stop() }
        add("Toggle debug overlay", "Debug", "bug", "colliders fps stats") {
            if (::scenePanel.isInitialized) scenePanel.debug.showBodies = !scenePanel.debug.showBodies
        }
    }

    if (editable) {
        if (doc.canUndo) add("Undo", "Edit", "undo-2", "revert back") { doc.undo() }
        if (doc.canRedo) add("Redo", "Edit", "redo-2", "forward again") { doc.redo() }
        if (doc.canPaste) add("Paste", "Edit", "clipboard-paste", "duplicate insert") { doc.paste() }
        doc.primary?.let { e ->
            add("Rename object", "Edit", "pencil", "name title f2") { rename() }
            add("Duplicate", "Edit", "copy", "clone repeat") { doc.duplicate() }
            if (doc.selected.size > 1) {
                add("Group selection", "Edit", "group", "fold collect") { app_ask_group() }
            }
            add("Delete object", "Edit", "trash-2", "remove erase") { doc.delete() }
            add("Add particle emitter", "Scene", "sparkles", "fx effect particles") {
                doc.edit { if (e.emitter == null) e.emitter = io.first2d.engine.Emitter() }
            }
            add("Add light", "Scene", "lightbulb", "glow shadow lighting") {
                doc.edit { if (e.light == null) e.light = io.first2d.engine.Light() }
            }
            add("Add camera", "Scene", "camera", "view follow") {
                doc.edit { if (e.camera == null) e.camera = io.first2d.engine.Camera() }
            }
            add("Add rigid body", "Scene", "box", "physics collider gravity") {
                doc.edit { if (e.body == null) e.body = io.first2d.engine.RigidBody() }
            }
            if (e.script.isNotEmpty()) {
                add("Open script ${e.script}", "Scripts", "file-code", "lua code behaviour") {
                    ui.openScript(this@commands, e.script)
                }
            }
        }
        add("Save", "File", "save", "write disk ctrl s") { save(); report("Saved ${doc.project.title}") }
        add("Export archive (.f2d)", "File", "upload", "share bundle") { attempt { archive() } }
        add("Stage for CI", "File", "git-branch", "android build archive") { attempt { ciArchive() } }
        add("Project settings", "File", "settings", "title android package name") { projectMenu() }
        add("New object", "Scene", "plus", "add entity create") { createMenu() }
        add("Scenes", "Scene", "layers", "level switch") { sceneMenu() }
        for (tool in Tool.entries) {
            add("Tool: ${tool.name.lowercase()}", "Tools", "mouse-pointer-2", "select ${tool.name.lowercase()}") {
                layout.tool = tool
            }
        }
        add("Toggle grid", "View", "grid-3x3", "lines snap spacing") { layout.grid = !layout.grid }
        add("Toggle snapping", "View", "magnet", "grid align") { layout.snap = !layout.snap }
        add("Maximize canvas", "View", "maximize-2", "full panel zoom") { layout.maximize = !layout.maximize }
        add("Toggle hierarchy", "View", "panel-left", "tree objects") { layout.hierarchy = !layout.hierarchy }
        add("Toggle inspector", "View", "panel-right", "properties") { layout.inspector = !layout.inspector }
        add("Toggle bottom dock", "View", "panel-bottom", "browser console") { layout.dock = !layout.dock }
        for (dock in Dock.entries) {
            add("Dock: ${dock.name.lowercase()}", "View", "panel-bottom", "console ${dock.name.lowercase()}") {
                layout.active = dock
                layout.dock = true
            }
        }
        add("Audio mixer", "Audio", "sliders-horizontal", "volume music sfx mix") { mixer.show() }
        add("Save workspace layout", "View", "save", "panels remember") { layout.save() }
    }
    add("Exit fullscreen", "View", "minimize-2", "window dock escape") { layout.fullscreen = false }
    return list
}

/** Grouping needs a name, and every other group entry in the editor asks for one. */
private fun Studio.app_ask_group() {
    ask("Group name", "Group") { doc.group(it) }
}
