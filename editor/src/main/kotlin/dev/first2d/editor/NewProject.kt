package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.projects.*
import dev.first2d.runtime.*
import kotlin.math.min

internal fun Studio.templates(ui: Ui) = with(ui) {
    s.text("Templates", content.x, content.y + 24f, 28f, Theme.text, Weight.BOLD)
    s.text("Start with an editable example.", content.x, content.y + 59f, 17f, Theme.muted)
    val entries = Template.entries.drop(1)
    val columns = if (content.w >= 900f) 4 else 2
    val rows = (entries.size + columns - 1) / columns
    val width = (content.w - (columns - 1) * gap) / columns
    val height = min(width * .91f, (content.h - 90f - (rows - 1) * gap) / rows)
    entries.forEachIndexed { index, value ->
        val area = Box(content.x + index % columns * (width + gap), content.y + 90f + index / columns * (height + gap), width, height)
        panel(area)
        val picture = area.copy(h = area.h - 112f)
        s.clipped(area, 14f) { art(value.backdrop.image, picture) }
        s.text(value.title, area.x + 18f, picture.bottom + 27f, 19f, Theme.text, Weight.MEDIUM)
        button(Box(area.x + 16f, area.bottom - 59f, width - 32f, 42f), "Use template", "plus") { start(value) }
        controls.hit(area, "Use ${value.title}") { start(value) }
        feedback(area)
    }
}

internal fun Studio.newProject(ui: Ui) = with(ui) {
    val back = Box(margin - 10f, bar / 2 - 23f, 46f, 46f)
    tool(back, "arrow-left", "Back", color = Theme.text, size = 24f) { back() }
    s.text("New project", back.right + 10f, back.cy, 23f, Theme.text, Weight.BOLD)
    s.line(0f, bar, w, bar, Theme.border)
    val region = content.centered(min(content.w, 1080f), min(content.h, 530f))
    val right = region.copy(x = region.x + region.w * .61f, w = region.w * .39f)
    val grid = region.copy(w = right.x - region.x - gap * 1.5f)
    s.text("Choose a starter", grid.x, grid.y + 16f, 19f, Theme.text, Weight.MEDIUM)
    val top = grid.y + 46f
    val width = (grid.w - gap) / 2
    val rows = (Template.entries.size + 1) / 2
    val height = (grid.bottom - top - (rows - 1) * gap) / rows
    Template.entries.forEachIndexed { i, option ->
        val cell = Box(grid.x + i % 2 * (width + gap), top + i / 2 * (height + gap), width, height)
        val selected = option == template
        s.rect(cell, if (selected) Theme.active else Theme.panel, 12f)
        val picture = cell.copy(h = cell.h - if (compact) 42f else 54f)
        s.clipped(cell, 12f) { art(option.backdrop.image, picture) }
        val cy = (picture.bottom + cell.bottom) / 2f
        label(option.title, cell.x + 14f, cy, width - 52f, 16f, if (selected) Theme.accent else Theme.text, Weight.MEDIUM)
        if (selected) icon("circle-check", Box(cell.right - 40f, cy - 16f, 32f, 32f), Theme.accent, 20f)
        s.rect(cell.inset(1f), if (selected) Theme.accent else Theme.border, 12f, if (selected) 2f else 1f)
        feedback(cell)
        controls.hit(cell, "Choose ${option.title}") { template = option }
    }
    panel(right)
    val fields = right.inset(if (compact) 20f else 26f)
    s.text("Project name", fields.x, fields.y + 13f, 17f, Theme.text, Weight.MEDIUM)
    val edit = fields.copy(y = fields.y + 40f, h = 50f)
    s.rect(edit, Theme.bg, 8f)
    s.rect(edit, Theme.border, 8f, 1f)
    label(draft.ifBlank { "Enter a name" }, edit.x + 15f, edit.cy, edit.w - 60f, 16f,
        if (draft.isBlank()) Theme.muted else Theme.text)
    icon("pencil", edit.copy(x = edit.right - 44f, w = 44f), Theme.muted, 17f)
    feedback(edit)
    controls.hit(edit, "Project name") {
        host.input("Project name", draft) { draft = it.trim(); host.redraw() }
    }
    fun info(key: String, title: String, y: Float) {
        icon(key, Box(fields.x, y - 12f, 20f, 24f), Theme.muted, 18f)
        s.text(title, fields.x + 30f, y, 14f, Theme.muted)
    }
    info("layers", "960 × 540  ·  Landscape", edit.bottom + 34f)
    info("hard-drive", "Autosaves on this device", edit.bottom + 68f)
    button(fields.copy(y = fields.bottom - 50f, h = 50f), "Create project", "plus", true) { create() }
}
