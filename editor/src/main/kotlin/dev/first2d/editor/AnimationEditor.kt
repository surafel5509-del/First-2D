package dev.first2d.editor

import dev.first2d.editor.scene.AnimationDraft
import dev.first2d.engine.animation.*
import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.projects.spritePath
import dev.first2d.runtime.*
import kotlin.math.min

internal fun Workspace.animationEditor(ui: Ui) = with(ui) {
    val draft = animation ?: return@with
    val obj = session.selected ?: return@with
    val image = session.project.spritePath(obj.sprite.key)
    val bounds = image?.let(s::imageBounds)
    if (image == null || bounds == null) {
        sheet = null; studio.inform("Sprite image not found."); return@with
    }
    val area = modal("Animation", 886f, 498f) { sheet = null }
    val left = area.x + 22f
    val right = area.right - 22f
    val apply = Box(area.right - 174f, area.y + 13f, 106f, 40f)
    button(apply, "Apply", "check", true, font = 15f) {
        val animation = draft.animation()
        if (animation == null) studio.inform("Select at least one frame.")
        else { session.update(obj.copy(sprite = obj.sprite.copy(animation = animation))); sheet = null }
    }
    fun count(box: Box, title: String, value: Int, maximum: Int, change: (Int) -> Unit) {
        s.rect(box, Theme.bg, 8f)
        s.text(title, box.x + 12f, box.cy, 14f, Theme.muted)
        s.text("$value", box.right - 12f, box.cy, 15f, Theme.text, Weight.MEDIUM, Align.RIGHT)
        feedback(box)
        controls.hit(box, title) {
            studio.host.input(title, "$value", numeric = true) {
                val next = it.toIntOrNull()
                if (next == null || next !in 1..maximum) studio.inform("Enter a number from 1 to $maximum.")
                else change(next)
            }
        }
    }
    count(apply.translate(-240f, 0f).copy(w = 126f), "Columns", draft.columns, min(16, bounds.w.toInt())) {
        draft.resize(it, draft.rows)
    }
    count(apply.translate(-104f, 0f).copy(w = 92f), "Rows", draft.rows, min(16, bounds.h.toInt())) {
        draft.resize(draft.columns, it)
    }
    val index = draft.index(System.nanoTime())
    val frame = draft.frames.getOrNull(index)
    val panel = Box(left, area.y + 76f, (area.w - 62f) * .445f, area.h - 198f)
    s.rect(panel, Theme.bg, 9f)
    val source = panel.inset(10f).fit(bounds.w / bounds.h)
    s.image(image, source, smooth = false)
    repeat(draft.columns * draft.rows) { n ->
        val cell = source.cell(draft.columns, draft.rows, n)
        val selected = n == frame
        s.rect(cell, if (selected) Theme.accent else 0x55ffffff, stroke = if (selected) 2f else 1f)
        controls.hit(cell, "Append frame ${n + 1}") {
            if (draft.frames.size < MAX_FRAMES) draft.setFrames(draft.frames + n)
            else studio.inform("Up to $MAX_FRAMES frames per clip.")
        }
    }
    val start = panel.right + 18f
    val tabs = Box(start, panel.y, right - start, 39f)
    Motion.entries.forEachIndexed { i, motion ->
        val width = (tabs.w + 4f) / 4f
        val tab = Box(start + i * width, tabs.y, width - 4, tabs.h)
        if (draft.motion == motion) s.rect(tab, Theme.active, 8f)
        s.text(motion.title, tab.cx, tab.cy, 14f, if (motion == draft.motion) Theme.accent else Theme.muted,
            Weight.MEDIUM, Align.CENTER)
        feedback(tab)
        controls.hit(tab, motion.title) { draft.select(motion) }
    }
    val preview = Box(start, tabs.bottom + 8f, tabs.w - 135f, panel.h - 47f)
    s.rect(preview, Theme.bg, 10f)
    if (frame != null) {
        s.image(image, preview.inset(8f), Fit.CONTAIN, smooth = false, source = bounds.cell(draft.columns, draft.rows, frame))
        val play = Box(preview.x + 6f, preview.bottom - 47f, 42f, 42f)
        s.rect(play, 0xcf20232a.toInt(), 9f)
        tool(play, if (draft.playing) "pause" else "play", if (draft.playing) "Pause animation" else "Preview animation",
            color = Theme.text, size = 19f) { draft.toggle() }
    } else icon("film", preview, Theme.subtle, 34f)
    val field = Box(right - 124f, preview.y, 124f, min(43f, (preview.h - 12f) / 3))
    val step = field.h + 6f
    button(field.translate(0f, step), "Fill grid", "layout-grid", font = 14f) {
        draft.setFrames((0 until min(MAX_FRAMES, draft.columns * draft.rows)).toList())
    }
    draft.clip?.let { clip ->
        count(field, "FPS", clip.fps, 60, draft::fps)
        val active = draft.default == draft.motion
        button(field.translate(0f, step * 2), if (active) "Default" else "Set default", if (active) "check" else null,
            primary = active, font = 14f) { draft.default = draft.motion }
    }
    label("Tap cells to add frames", left, panel.bottom + 22f, panel.w, 14f, Theme.muted)
    val name = draft.clip?.name ?: draft.motion.title
    val custom = draft.motion == Motion.CUSTOM && draft.clip != null
    label(name, start + if (custom) 34f else 0f, panel.bottom + 22f, tabs.w - 164f, 15f, weight = Weight.MEDIUM)
    if (custom) tool(Box(start, panel.bottom + 4f, 32f, 36f), "pencil", "Rename clip", size = 16f) {
        studio.host.input("Clip name", name) { if (it.isNotBlank()) draft.rename(it.trim()) }
    }
    s.text("${draft.frames.size} frames", right, panel.bottom + 22f, 14f, Theme.muted, align = Align.RIGHT)
    timeline(ui, draft, image, bounds, Box(left, area.bottom - 79f, right - left, 57f), index)
}

private fun timeline(ui: Ui, draft: AnimationDraft, key: String, source: Box, area: Box, current: Int) = with(ui) {
    val max = ((area.w - 160f) / 64).toInt()
    val from = (current - max / 2).coerceIn(0, (draft.frames.size - max).coerceAtLeast(0))
    val start = area.copy(w = 44f)
    if (draft.frames.isNotEmpty()) {
        tool(start, "chevron-left", "Previous frame") {
            draft.seek((current - 1 + draft.frames.size) % draft.frames.size)
        }
        tool(start.copy(x = area.right - 96f), "chevron-right", "Next frame") { draft.seek((current + 1) % draft.frames.size) }
        tool(start.copy(x = area.right - 44f), "delete", "Remove frame", color = Theme.danger) {
            draft.setFrames(draft.frames.toMutableList().apply { removeAt(current) })
        }
    }
    repeat(max) { i ->
        val cell = Box(area.x + 52f + i * 64f, area.y, 57f, area.h)
        s.rect(cell, Theme.bg, 7f)
        val n = i + from
        draft.frames.getOrNull(n)?.let { frame ->
            s.image(key, cell.inset(6f), Fit.CONTAIN, smooth = false, source = source.cell(draft.columns, draft.rows, frame))
            if (n == current) s.rect(cell, Theme.accent, 7f, 2f)
            controls.hit(cell, "Timeline ${n + 1}") { draft.seek(n) }
        }
    }
}
