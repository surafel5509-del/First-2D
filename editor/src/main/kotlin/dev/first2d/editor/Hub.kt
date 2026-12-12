package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.projects.Project
import dev.first2d.projects.Template
import dev.first2d.projects.Starfall
import dev.first2d.runtime.*
import java.text.DateFormat
import java.util.Date
import kotlin.math.min

internal fun Studio.hub(ui: Ui) = with(ui) {
    if (page == Page.NEW) {
        newProject(this)
        return@with
    }
    s.rect(Box(0f, 0f, w, bar), 0xff15161a.toInt())
    s.line(0f, bar, w, bar, 0xff2a2b31.toInt())
    val logo = Box(margin - 3f, bar / 2f - 21f, 42f, 42f)
    s.image("logo.png", logo)
    s.text("First2D", logo.right + 8f, logo.cy, 26f, Theme.text, Weight.BOLD)
    controls.hit(Box(margin, 0f, 155f, bar), "First2D home") { go(Page.HOME) }

    val tight = w < 955f
    val spacing = if (tight) 21f else 29f
    var start = if (tight) logo.right + 126f else logo.right + 158f
    fun tab(title: String, icon: String, destination: Page) {
        val selected = page == destination
        val color = if (selected) Theme.accent else Theme.muted
        val offset = if (tight) 0f else 28f
        val font = if (tight) 15f else 16f
        val area = Box(start, 0f, s.textWidth(title, font, Weight.MEDIUM) + offset, bar)
        if (!tight) icon(icon, area.copy(w = 21f), color, 20f)
        s.text(title, start + offset, area.cy, font, color, Weight.MEDIUM)
        if (selected) s.rect(Box(start - 3f, bar - 3f, area.w + 6f, 3f), Theme.accent, 1.5f)
        val target = area.inset(-8f, 4f)
        feedback(target)
        controls.hit(target, title) { go(destination) }
        start = area.right + spacing
    }
    tab("Home", "house", Page.HOME)
    tab("Projects", "folder-closed", Page.PROJECTS)
    tab("Templates", "layout-template", Page.TEMPLATES)
    val settings = Box(w - margin - 34f, bar / 2f - 22f, 44f, 44f)
    tool(settings.translate(-54f, 0f), "circle-help", "Help", size = 23f) { helpScroll.reset(); dialog = Dialog.Help }
    tool(settings, "settings", "Settings", size = 23f) { dialog = Dialog.Settings }
    if (page == Page.HOME) {
        val width = if (tight) 139f else 158f
        val height = if (compact) 40f else 44f
        val plus = Box(settings.x - 78f - width, settings.cy - height / 2, width, height)
        button(plus, "New project", "plus", true, font = if (tight) 14f else 15.5f) { start() }
        val open = plus.translate(-174f, 0f).copy(w = 162f)
        if (open.x > start - 8) button(open, "Open project", "folder-open", font = 15f) { go(Page.PROJECTS) }
        else tool(plus.translate(-54f, 0f).copy(w = 44f), "folder-open", "Open project", color = Theme.text) { go(Page.PROJECTS) }
        s.line(plus.right + 15f, plus.y + 6f, plus.right + 15f, plus.bottom - 6f, Theme.border)
    }
    when (page) {
        Page.HOME -> home(ui)
        Page.PROJECTS -> library(ui)
        Page.TEMPLATES -> templates(ui)
        else -> Unit
    }
}

private fun Studio.home(ui: Ui) = with(ui) {
    val total = content.inset(0f, if (compact) 0f else 5f)
    val section = if (compact) 52f else 74f
    val heroHeight = min((total.h - section) * .55f, total.w * .355f)
    val hero = total.copy(h = heroHeight)
    val pad = if (compact) 26f else 38f
    val left = hero.x + pad
    val short = hero.h < 192f
    val title = min(if (short) 35f else 46f, hero.w * .052f)
    val row = if (short) 41f else 46f
    val base = 0xff111524.toInt()
    val imageWidth = (hero.h * 3.58f).coerceIn(hero.w * .685f, hero.w * .95f)
    val image = hero.copy(x = hero.right - imageWidth, w = imageWidth)
    s.clipped(hero, 16f) {
        s.rect(hero, base)
        s.image("art/ridge-cover.jpg", image, Fit.COVER)
        s.fade(image.copy(x = image.x - 1f, w = image.w * .44f), base, 0x00111524)
    }
    s.rect(hero.inset(.5f), 0x28ffffff, 16f, 1f)
    val badgeY = hero.cy - if (short) 51f else 77f
    val badge = Box(left, badgeY - 11f, 20f, 22f)
    icon("sparkles", badge, Theme.accent, 18f)
    s.text("ENGINE SHOWCASE", left + 27f, badgeY, if (short) 12f else 13f, Theme.accent, Weight.BOLD)
    val titleY = hero.cy - if (short) 18f else 30f
    s.text(Starfall.TITLE, left - 1f, titleY, title, Theme.text, Weight.BOLD)
    if (!short) {
        val line = badge.copy(y = titleY + 30f)
        icon("layers", line, 0xffd1d6e4.toInt(), 17f)
        s.text("2 scenes", left + 27f, line.cy, 15f, 0xffd1d6e4.toInt())
        icon("gamepad-2", line.translate(118f, 0f), 0xffd1d6e4.toInt(), 19f)
        s.text("Platformer & top-down", left + 145f, line.cy, 15f, 0xffd1d6e4.toInt())
    }
    val action = Box(left, hero.cy + (if (short) 14f else 44f), if (short) 143f else 153f, row)
    button(action, "Play demo", "play", primary = true, font = if (short) 15f else 16f) { playDemo() }
    button(action.translate(action.w + 12f, 0f).copy(w = action.w + 5f), "Edit a copy", "pencil",
        font = if (short) 15f else 16f) { editShowcase() }

    val heading = hero.bottom + section * .55f
    s.text("Recent projects", total.x, heading, if (compact) 21f else 24f, Theme.text, Weight.BOLD)
    val all = Box(total.right - 94f, heading - 21f, 104f, 42f)
    s.text("View all", all.x + 9f, heading, 15.5f, Theme.accent, Weight.MEDIUM)
    icon("arrow-right", all.copy(x = total.right - 22f, w = 22f), Theme.accent, 19f)
    feedback(all)
    controls.hit(all, "View all") { go(Page.PROJECTS) }
    val y = hero.bottom + section
    val width = (total.w - 2 * gap) / 3
    val height = min(total.bottom - y, width * .85f)
    projects.take(3).forEachIndexed { index, project ->
        card(ui, project, Box(total.x + (width + gap) * index, y, width, height))
    }
    if (projects.isEmpty()) empty(ui, total.copy(y = y, h = height))
}

private fun Studio.library(ui: Ui) = with(ui) {
    val area = content
    val plus = Box(area.right - 167f, area.y, 167f, 46f)
    s.text("Projects", area.x, plus.cy, 28f, Theme.text, Weight.BOLD)
    button(plus, "New project", "plus", true) { start() }
    val restoreWidth = if (w < 940f) 46f else 134f
    val restore = plus.translate(-restoreWidth - 12f, 0f).copy(w = restoreWidth)
    if (restoreWidth > 100) button(restore, "Restore", "archive-restore") { importBackup() }
    else tool(restore, "archive-restore", "Restore", color = Theme.text) { importBackup() }
    val sort = restore.translate(-60f, 0f).copy(w = 46f)
    tool(sort, if (byName) "arrow-down-a-z" else "clock-3", if (byName) "Sort by date" else "Sort by name", true) {
        byName = !byName; listScroll.reset()
    }
    val field = Box(sort.x - 254f, sort.y, 244f, sort.h)
    panel(field, 9f)
    icon("search", field.copy(w = 46f), Theme.muted, 20f)
    label(search.ifEmpty { "Search projects" }, field.x + 44f, field.cy, field.w - 91f, 15f,
        if (search.isEmpty()) Theme.muted else Theme.text)
    controls.hit(field, "Search projects") {
        host.input("Search projects", search) { search = it.trim(); listScroll.reset(); host.redraw() }
    }
    if (search.isNotEmpty()) tool(field.copy(x = field.right - 44f, w = 44f), "x", "Clear search") {
        search = ""; listScroll.reset()
    }
    val list = projects.filter { it.name.contains(search, ignoreCase = true) }.let {
        if (byName) it.sortedBy { p -> p.name.lowercase() } else it
    }
    val top = plus.bottom + gap
    val region = Box(area.x, top, area.w, area.bottom - top)
    if (list.isEmpty()) empty(ui, region)
    else {
        val width = (area.w - gap * 2 - 10f) / 3
        val height = (width * .65f).coerceIn(176f, 270f)
        val rows = (list.size + 2) / 3
        scrollable(region, listScroll, rows * (height + gap) - gap) { y ->
            list.forEachIndexed { i, value ->
                val box = Box(area.x + i % 3 * (width + gap), y + i / 3 * (height + gap), width, height)
                if (box.bottom > region.y && box.y < region.bottom) card(ui, value, box)
            }
        }
    }
}

private fun Studio.empty(ui: Ui, area: Box) = with(ui) {
    panel(area)
    val filtering = search.isNotEmpty() && page == Page.PROJECTS
    s.text(if (filtering) "No matching projects" else "No projects yet", area.cx, area.cy - 25f,
        19f, Theme.text, Weight.MEDIUM, Align.CENTER)
    button(area.centered(182f, 42f).translate(0f, 18f), if (filtering) "Clear filter" else "Use a template") {
        if (filtering) search = "" else go(Page.TEMPLATES)
    }
}

internal fun Ui.art(image: String?, area: Box) {
    if (image != null) s.image(image, area, Fit.COVER)
    else {
        s.rect(area, 0xff22262c.toInt())
        var x = area.x
        while (x <= area.right) { s.line(x, area.y, x, area.bottom, 0x16ffffff); x += 20f }
        var y = area.y
        while (y <= area.bottom) { s.line(area.x, y, area.right, y, 0x16ffffff); y += 20f }
        icon("square-dashed", area, Theme.muted, min(46f, area.h * .58f))
    }
}

private fun Studio.card(ui: Ui, value: Project, area: Box) = with(ui) {
    val small = area.h < 170f || area.w < 275f
    val footer = if (small) 61f else 77f
    val pad = if (small) 14f else 18f
    val picture = area.copy(h = area.h - footer)
    s.rect(area, Theme.panel, 13f)
    s.clipped(area, 13f) { art(value.scene.backdrop.image, picture) }
    s.rect(area.inset(.5f), 0x1cffffff, 13f, 1f)
    val left = area.x + pad
    val cy = picture.bottom + footer / 2
    label(value.name, left, cy - 11f, area.w - pad - 54f, if (small) 16f else 18.5f, weight = Weight.MEDIUM)
    val time = cy + if (small) 11f else 14f
    icon("clock-3", Box(left, time - 8f, 15f, 16f), Theme.muted, 14f)
    val count = if (value.scenes.size > 1) "   ·   ${value.scenes.size} scenes" else ""
    label(relativeTime(value.modified) + count, left + 22f, time, area.w - pad - 74f, if (small) 13f else 14f, Theme.muted)
    feedback(area, 13f)
    controls.hit(area, "Open ${value.name}") { open(value) }
    tool(Box(area.right - 55f, cy - 23f, 46f, 46f), "ellipsis", "Options for ${value.name}", size = 23f) {
        dialog = Dialog.Options(value)
    }
}

private fun relativeTime(timestamp: Long): String {
    val minutes = (System.currentTimeMillis() - timestamp) / 60_000L
    return when {
        minutes <= 0 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 1440 -> "${minutes / 60} hr ago"
        minutes < 2880 -> "Yesterday"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timestamp))
    }
}
