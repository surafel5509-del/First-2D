package dev.first2d.editor

import dev.first2d.editor.scene.Tool
import dev.first2d.engine.audio.Cue
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.render.*
import dev.first2d.engine.scene.Backdrop
import dev.first2d.engine.scene.Layer
import dev.first2d.engine.scene.Role
import dev.first2d.projects.*
import dev.first2d.runtime.*

internal fun Workspace.showSheet(ui: Ui, state: Sheet) = with(ui) {
    fun close() { sheet = null }
    when (state) {
        Sheet.SAVE_FAILURE -> {
            val area = modal("Changes not saved", 486f, 208f, ::close)
            label(saveError.orEmpty(), area.x + 24f, area.y + 84f, area.w - 48f, color = Theme.muted)
            val retry = Box(area.right - 162f, area.bottom - 72f, 138f, 48f)
            button(retry.translate(-228f, 0f).copy(w = 216f), "Discard and leave", danger = true) {
                close(); studio.go(Page.PROJECTS)
            }
            button(retry, "Retry", "refresh-cw", true) { retry() }
        }
        Sheet.PREFAB -> prefabInstance(ui)
        Sheet.PREFABS -> prefabs(ui)
        Sheet.COMPONENTS -> componentEditor(ui)
        Sheet.WORLD -> worldPanel(ui)
        Sheet.LIGHTING -> lightingPanel(ui)
        Sheet.SCENES -> scenes(ui)
        Sheet.ASSETS -> assets(ui)
        Sheet.AUDIO -> sounds(ui)
        Sheet.SOUNDS -> soundLibrary(ui)
        Sheet.CUE -> choose(ui, "Play on", Cue.entries, session.project.sounds.find { it.id == soundId }?.cue, { it.title }) { cue ->
            session.project.sounds.find { it.id == soundId }?.let { session.updateSound(it.copy(cue = cue)) }
        }
        Sheet.ANIMATION -> animationEditor(ui)
        Sheet.LOGIC -> scriptEditor(ui)
        Sheet.CONNECT -> nodes(ui)
        Sheet.SIGNALS -> scriptEditor(ui, signals = true)
        Sheet.SIGNAL_LINK -> signalNodes(ui)
        Sheet.SIGNAL_PICK -> signalPicker(ui)
        Sheet.EXPORT -> exportSheet(ui)
        Sheet.ICON -> iconSheet(ui)
        Sheet.ORIENTATION -> choose(ui, "Screen orientation", Orientation.entries, build.config.orientation, { it.title() }) {
            build.change(build.config.copy(orientation = it))
        }
        Sheet.DELETE_IMAGE -> deleteImage(ui)
        Sheet.DELETE_SCENE -> {
            val area = modal("Delete scene?", 415f, 194f, ::close)
            label(session.scene.name, area.x + 24f, area.y + 84f, area.w - 48f, color = Theme.muted)
            val remove = Box(area.right - 154f, area.bottom - 68f, 130f, 44f)
            button(remove.translate(-144f, 0f), "Cancel", onTap = ::close)
            button(remove, "Delete", danger = true) { session.removeScene(); resetScene() }
        }
        Sheet.BACKDROP -> {
            val area = modal("Scene backdrop", 620f, 356f, ::close)
            val width = (area.w - 76f) / 3
            Backdrop.entries.forEachIndexed { i, value ->
                val cell = Box(area.x + 24f + i % 3 * (width + 14f), area.y + 66f + i / 3 * 140f, width, 128f)
                s.rect(cell, Theme.elevated, 10f)
                s.clipped(cell, 10f) { art(value.image, cell.copy(h = 90f)) }
                s.text(value.title, cell.x + 14f, cell.bottom - 20f, 15f, Theme.text, Weight.MEDIUM)
                if (value == session.scene.backdrop) s.rect(cell.inset(1f), Theme.accent, 10f, 2f)
                feedback(cell)
                controls.hit(cell, value.title) { session.backdrop(value); close() }
            }
        }
        Sheet.ADD -> {
            val area = modal("Add object", 670f, 460f, ::close)
            val pitch = (area.h - 76f) / 3
            button(Box(area.right - 188f, area.y + 12f, 124f, 40f), "Prefabs", "boxes", font = 14f) { sheet = Sheet.PREFABS }
            val width = (area.w - 84f) / 4
            val library = Box(area.right - width - 24f, area.y + 66f + 2 * pitch, width, pitch - 10f)
            s.rect(library, Theme.active, 10f)
            icon("images", library.translate(0f, -16f), Theme.accent, 34f)
            s.text("My images", library.cx, library.bottom - 19f, 15f, Theme.accent, Weight.MEDIUM, Align.CENTER)
            feedback(library)
            controls.hit(library, "My images") { sheet = Sheet.ASSETS }
            includedSprites.forEachIndexed { i, item ->
                val cell = Box(area.x + 24f + (i % 4) * (width + 12f), area.y + 66f + (i / 4) * pitch, width, pitch - 10f)
                s.rect(cell, Theme.elevated, 10f)
                s.image(session.project.spritePath(item.key)!!, cell.inset(10f).copy(h = cell.h - 47f), Fit.CONTAIN, smooth = false)
                s.text(item.title, cell.cx, cell.bottom - 19f, 15f, Theme.text, Weight.MEDIUM, Align.CENTER)
                feedback(cell)
                controls.hit(cell, "Add ${item.title}") { insert(item) }
            }
        }
        Sheet.ROLE -> {
            val area = modal("Object role", 577f, 296f, ::close)
            val width = (area.w - 36f) / 3
            Role.entries.forEachIndexed { i, role ->
                val box = Box(area.x + 22f + (i % 3) * width, area.y + 70f + (i / 3) * 68f, width - 9f, 58f)
                button(box, role.title, primary = session.selected?.role == role, font = 15f) {
                    try { session.role(role); close() }
                    catch (error: IllegalArgumentException) { studio.inform(error.message ?: "Cannot use that role here.") }
                }
            }
        }
        Sheet.LAYER -> choose(ui, "Layer", Layer.entries, session.selected?.layer, { it.title }) { layer ->
            session.selected?.let { session.update(it.copy(layer = layer)) }
        }
        Sheet.PARENT -> parentPicker(ui)
        Sheet.BEHAVIOUR -> addBehaviour(ui)
        Sheet.BEHAVIOUR_EDIT -> behaviourEditor(ui)
    }
}

internal fun Workspace.insert(item: SpriteItem) {
    painting = false
    val point = viewport.camera.focus
    session.add(item, Point(viewport.snap(point.x).coerceIn(0f, session.scene.world.bounds.w),
        viewport.snap(point.y).coerceIn(0f, session.scene.world.bounds.h)))
    viewport.tool = Tool.MOVE
    inspectorScroll.reset()
    sheet = null
}

private fun Workspace.resetScene() {
    viewport.camera.reset(); hierarchyScroll.reset(); inspectorScroll.reset(); sheet = null
}

private fun Workspace.scenes(ui: Ui) = with(ui) {
    val area = modal("Scenes", 550f, 386f) { sheet = null }
    val toolbar = Box(area.x + 20f, area.y + 65f, area.w - 40f, 44f)
    fun prompt(title: String, suggestion: String, action: (String) -> Unit) {
        studio.host.input(title, suggestion) { value ->
            val name = value.trim()
            if (name.isBlank()) studio.inform("Enter a scene name.")
            else { action(name); resetScene() }
        }
    }
    button(toolbar.copy(w = 156f), "New scene", "plus", true) {
        prompt("Scene name", "Scene ${session.project.scenes.size + 1}") { session.addScene(it, false) }
    }
    val remove = toolbar.copy(x = toolbar.right - 44f, w = 44f)
    if (session.project.scenes.size > 1) tool(remove, "trash-2", "Delete scene") { sheet = Sheet.DELETE_SCENE }
    tool(remove.translate(-52f, 0f), "copy", "Duplicate scene") {
        prompt("Duplicate scene", (session.scene.name + " copy").take(NAME_LIMIT)) { session.addScene(it, true) }
    }
    tool(remove.translate(-104f, 0f), "pencil", "Rename scene") {
        prompt("Rename scene", session.scene.name, session::renameScene)
    }
    val list = toolbar.copy(y = toolbar.bottom + 14f, h = area.bottom - toolbar.bottom - 30f)
    scrollable(list, sheetScroll, 62f * session.project.scenes.size) { start ->
        session.project.scenes.forEachIndexed { i, scene ->
            val row = Box(list.x, start + i * 62f, list.w - 6f, 56f)
            if (row.bottom > list.y && row.y < list.bottom) {
                val active = session.scene.id == scene.id
                if (active) s.rect(row, Theme.active, 8f)
                val image = Box(row.x + 10f, row.cy - 19f, 68f, 38f)
                s.clipped(image, 4f) { art(scene.backdrop.image, image) }
                label(scene.name, image.right + 14f, row.cy, row.w - 140f, color = if (active) Theme.accent else Theme.text)
                if (active) icon("check", row.copy(x = row.right - 44f, w = 44f), Theme.accent)
                feedback(row)
                controls.hit(row, "Scene ${scene.name}") { session.switch(scene.id); resetScene() }
            }
        }
    }
}

private fun <T> Workspace.choose(ui: Ui, title: String, values: List<T>, selected: T?, text: (T) -> String,
                                 select: (T) -> Unit) = with(ui) {
    fun done() { sheet = when (sheet) { Sheet.ORIENTATION -> Sheet.EXPORT; Sheet.CUE -> Sheet.AUDIO; else -> null } }
    val area = modal(title, 355f, values.size * 48f + 88f, ::done)
    values.forEachIndexed { index, value ->
        val row = Box(area.x + 16f, area.y + 66f + 48f * index, area.w - 32f, 46f)
        if (value == selected) {
            s.rect(row, Theme.active, 8f)
            icon("check", row.copy(x = row.right - 46f, w = 46f), Theme.accent)
        }
        s.text(text(value), row.x + 12f, row.cy, 16f, if (value == selected) Theme.accent else Theme.text)
        feedback(row)
        controls.hit(row, text(value)) { select(value); done() }
    }
}
