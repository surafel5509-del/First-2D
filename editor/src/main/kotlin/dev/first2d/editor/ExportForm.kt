package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.export.BuildStep
import dev.first2d.export.validateGame
import dev.first2d.projects.*
import dev.first2d.runtime.*

internal class ExportForm {
    lateinit var config: GameConfig
    var progress: BuildStep? = null
    var error: String? = null
    var saved: String? = null
    val running get() = progress != null
    fun change(next: GameConfig) {
        config = next
        saved = null
        error = null
    }
}

internal fun Orientation.title() = name.lowercase().replaceFirstChar { it.uppercase() }

internal fun Workspace.export() {
    val project = session.project
    build.change(project.config ?: GameConfig(project.name, "games.first2d.p${project.id.take(8)}"))
    sheet = Sheet.EXPORT
}

private fun Workspace.submit() {
    if (build.running) return
    build.change(build.config)
    val project = session.project.copy(config = build.config)
    try { validateGame(project) } catch (bad: IllegalArgumentException) {
        build.error = bad.message
        return
    }
    session.configure(build.config)
    build.progress = BuildStep.PREPARING
    studio.host.buildApk(project, progress = { build.progress = it; studio.host.redraw() }) { result ->
        build.progress = null
        if (result == null) build.error = "Save canceled. No APK exported."
        else result.fold({ build.saved = it }, { build.error = it.message ?: "The build failed. No APK exported." })
        studio.host.redraw()
    }
}

internal fun Workspace.exportSheet(ui: Ui) = with(ui) {
    val area = modal("Build & export APK", 712f, 388f) { sheet = null }
    val config = build.config
    val width = (area.w - 76f) * .56f
    val first = Box(area.x + 24f, area.y + 104f, width, 50f)
    val second = Box(first.right + 28f, first.y, area.right - first.right - 52f, 50f)
    fun field(rect: Box, title: String, text: String, button: String, thumbnail: String? = null, tap: () -> Unit) {
        s.text(title, rect.x, rect.y - 20f, 15f, Theme.muted, Weight.MEDIUM)
        s.rect(rect, Theme.bg, 8f); s.rect(rect, Theme.border, 8f, 1f)
        val pad = if (thumbnail == null) 14f else 56f
        if (thumbnail != null) s.image(thumbnail, rect.copy(w = 54f).centered(34f), Fit.CONTAIN)
        label(text, rect.x + pad, rect.cy, rect.w - 48f - pad)
        icon(button, rect.copy(x = rect.right - 42f, w = 42f), Theme.muted, 17f)
        feedback(rect)
        controls.hit(rect, title) { tap() }
    }
    field(first, "App name", config.title, "pencil") {
        studio.host.input("App name", config.title) { build.change(config.copy(title = it.trim())) }
    }
    field(first.translate(0f, 96f), "Package ID", config.packageId, "pencil") {
        studio.host.input("Package ID", config.packageId) { build.change(config.copy(packageId = it.trim())) }
    }
    val iconName = when (config.icon) {
        null -> "First2D"
        "pilot" -> "Player"
        else -> session.project.images.firstOrNull { it.id == config.icon }?.name ?: "Missing"
    }
    field(second, "App icon", iconName, "chevron-down", config.icon?.let(session.project::spritePath) ?: "logo.png") {
        sheet = Sheet.ICON
    }
    field(second.translate(0f, 96f), "Orientation", config.orientation.title(), "chevron-down") { sheet = Sheet.ORIENTATION }
    s.line(first.x, area.y + 270f, area.right - 24f, area.y + 270f, Theme.border)
    val bottom = Box(area.right - 193f, (area.y + 270f + area.bottom) / 2 - 25f, 169f, 50f)
    val status = build.progress?.title ?: build.error ?: build.saved?.let { "APK saved: $it" } ?: "Local test build  ·  Android 8+"
    val color = when { build.error != null -> Theme.danger; build.saved != null -> Theme.accent; else -> Theme.text }
    label(status, first.x, bottom.cy - 13f, bottom.x - first.x - 16f, 15f, color, Weight.MEDIUM)
    label("Updates require this installation’s signing key.", first.x, bottom.cy + 14f,
        bottom.x - first.x - 16f, 14f, Theme.muted)
    if (build.running) {
        s.rect(bottom, Theme.elevated, 9f)
        s.text("Building…", bottom.cx, bottom.cy, 16f, Theme.muted, Weight.MEDIUM, Align.CENTER)
    } else button(bottom, "Build APK", "package", primary = true) { submit() }
}

internal fun Workspace.iconSheet(ui: Ui) = with(ui) {
    val area = modal("App icon", 388f, 366f) { sheet = Sheet.EXPORT }
    val list = Box(area.x + 18f, area.y + 64f, area.w - 36f, area.h - 84f)
    val options = listOf(null to "First2D", "pilot" to "Player") + session.project.images.map { it.id to it.name }
    scrollable(list, sheetScroll, 58f * options.size) { top ->
        options.forEachIndexed { i, (key, name) ->
            val row = Box(list.x, top + i * 58, list.w - 6f, 54f)
            if (row.bottom > list.y && row.y < list.bottom) {
                if (key == build.config.icon) s.rect(row, Theme.active, 10f)
                s.image(key?.let(session.project::spritePath) ?: "logo.png", row.copy(w = 60f).centered(40f), Fit.CONTAIN)
                label(name, row.x + 70f, row.cy, row.w - 84f)
                feedback(row)
                controls.hit(row, "Use $name icon") { build.change(build.config.copy(icon = key)); sheet = Sheet.EXPORT }
            }
        }
    }
}
