package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.runtime.*

internal fun Studio.drawDialog(ui: Ui, state: Dialog) = with(ui) {
    fun close() { dialog = null }
    when (state) {
        is Dialog.Options -> {
            val value = state.project
            val area = modal(value.name, 386f, 327f, ::close)
            fun item(index: Int, key: String, title: String, action: () -> Unit) {
                val row = Box(area.x + 12f, area.y + 64f + 49f * index, area.w - 24f, 49f)
                val color = if (key == "trash-2") Theme.danger else Theme.text
                icon(key, row.copy(w = 46f), color, 20f)
                s.text(title, row.x + 50f, row.cy, 16f, color)
                feedback(row)
                controls.hit(row, title) { action() }
            }
            item(0, "folder-open", "Open") { open(value) }
            item(1, "pencil", "Rename") { rename(value) }
            item(2, "copy", "Duplicate") { duplicate(value) }
            item(3, "archive", "Back up project") { backup(value) }
            item(4, "trash-2", "Delete") { dialog = Dialog.Remove(value) }
        }
        is Dialog.Remove -> {
            val area = modal("Delete project?", 414f, 220f, ::close)
            label(state.project.name, area.x + 24f, area.y + 83f, area.w - 48f, weight = Weight.MEDIUM)
            s.text("All scenes and assets will be lost.", area.x + 24f, area.y + 113f, 16f, Theme.muted)
            val action = Box(area.right - 160f, area.bottom - 70f, 136f, 46f)
            button(action.translate(-148f, 0f), "Cancel", onTap = ::close)
            button(action, "Delete", "trash-2", danger = true) { delete(state.project) }
        }
        Dialog.Settings -> {
            val area = modal("Settings", 440f, 328f, ::close).inset(24f)
            fun toggle(y: Float, text: String, value: Boolean, change: (Boolean) -> Unit) {
                val row = Box(area.x, y, area.w, 52f)
                s.text(text, row.x, row.cy, 16f, Theme.text)
                s.rect(Box(row.right - 46f, row.cy - 13f, 46f, 26f), if (value) Theme.accent else Theme.border, 14f)
                s.rect(Box(row.right - if (value) 23f else 43f, row.cy - 10f, 20f, 20f),
                    if (value) Theme.dark else Theme.text, 12f)
                controls.hit(row, "$text: ${if (value) "on" else "off"}") { change(!value) }
            }
            toggle(area.y + 44f, "Show scene grid", prefs.grid) { prefs.grid = it }
            toggle(area.y + 96f, "Snap objects to grid", prefs.snap) { prefs.snap = it }
            s.text("Grid spacing", area.x, area.y + 179f, 16f, Theme.text)
            listOf(8, 16, 32, 64).forEachIndexed { index, size ->
                val choice = Box(area.right - 218f + index * 56, area.y + 158f, 50f, 42f)
                button(choice, "$size", primary = prefs.spacing == size) { prefs.spacing = size }
            }
            s.line(area.x, area.bottom - 50f, area.right, area.bottom - 50f, Theme.border)
            s.text("First2D   ·   1.0.0", area.x, area.bottom - 12f, 15f, Theme.muted)
        }
        Dialog.Help -> {
            val area = modal("Getting started", 604f, 435f, ::close)
            val rows = listOf(
                "folder-open" to ("Start a game" to "Tap New project or edit one of the examples."),
                "move" to ("Edit a scene" to "Drag objects. Pinch to zoom. Drag empty space to pan."),
                "layers" to ("Find your way" to "Tap the scene name under Hierarchy to manage levels."),
                "film" to ("Animate a sprite" to "Select an object and tap the film icon in Inspector."),
                "music" to ("Give it sound" to "In Assets → Audio, assign each track to a cue."),
                "workflow" to ("Connect your logic" to "Use Logic to link an event, condition and action."),
                "component" to ("Add behaviours" to "In Inspector, tap + under Behaviours: text, light, physics."),
                "link-2" to ("Build a hierarchy" to "Set an object's Parent in Inspector. Children follow it."),
                "earth" to ("Direct the camera" to "World → Camera sets a dead zone, look-ahead, smoothing."),
                "play" to ("Play" to "Move and jump. Collect both gems and reach the flag."),
                "package" to ("Export a game" to "Each scene needs a Player. The first scene plays first."),
                "save" to ("Keep your work safe" to "Projects autosave locally. Uninstalling deletes them."),
            )
            val list = area.copy(y = area.y + 62f, h = area.h - 80f).inset(12f, 0f)
            scrollable(list, helpScroll, rows.size * 77f) { top ->
                rows.forEachIndexed { index, (key, copy) ->
                    val y = top + 37f + index * 77f
                    val box = Box(area.x + 24f, y - 22f, 44f, 44f)
                    s.rect(box, Theme.active, 12f)
                    icon(key, box, Theme.accent)
                    s.text(copy.first, box.right + 16f, y - 12f, 17f, Theme.text, Weight.MEDIUM)
                    s.text(copy.second, box.right + 16f, y + 14f, 15f, Theme.muted)
                }
            }
        }
    }
}
