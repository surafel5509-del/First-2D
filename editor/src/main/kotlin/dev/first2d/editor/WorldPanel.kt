package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Weight
import dev.first2d.engine.scene.World
import dev.first2d.runtime.*

internal fun Workspace.intField(ui: Ui, box: Box, title: String, value: Int, range: IntRange, set: (Int) -> Unit) = with(ui) {
    s.rect(box, Theme.bg, 8f)
    s.rect(box, Theme.border, 8f, 1f)
    label(title, box.x + 14f, box.cy, box.w - 90f, 14f, Theme.muted)
    s.text("$value", box.right - 14f, box.cy, 15f, Theme.text, Weight.MEDIUM, Align.RIGHT)
    feedback(box)
    controls.hit(box, title) {
        studio.host.input(title, "$value", numeric = true) { text ->
            val n = text.trim().toIntOrNull()
            if (n == null || n !in range) studio.inform("Enter a number from ${range.first} to ${range.last}.")
            else set(n)
        }
    }
}

/** A working copy lets authors change several fields without generating partial edits or saves. */
internal fun Workspace.worldPanel(ui: Ui) = with(ui) {
    val area = modal("World & camera", 756f, 410f) { sheet = null }
    val model = worldDraft
    val apply = Box(area.right - 174f, area.y + 12f, 109f, 42f)
    button(apply, "Apply", "check", true, font = 15f) {
        try {
            session.configureWorld(model)
            sheet = null
        } catch (error: IllegalArgumentException) { studio.inform(error.message ?: "Invalid world.") }
    }
    val left = area.x + 24f
    val span = (area.w - 76f) / 2
    val row = ((area.h - 153f) / 4f).coerceAtMost(62f)
    val right = left + span + 28f
    val field = Box(left, area.y + 106f, span, row - 9f)
    val other = field.copy(x = right)
    fun heading(x: Float, title: String, key: String) {
        val start = Box(x, field.y - 37f, 21f, 28f)
        icon(key, start, Theme.accent, 18f)
        s.text(title, x + 29f, start.cy, 16f, Theme.text, Weight.MEDIUM)
    }
    heading(left, "Level bounds", "earth")
    heading(right, "Controller", "gauge")
    tool(Box(other.right - 40f, other.y - 43f, 40f, 40f), "rotate-cw", "Reset physics", size = 17f) {
        val defaults = World()
        worldDraft = model.copy(speed = defaults.speed, jump = defaults.jump, gravity = defaults.gravity)
    }
    intField(this, field, "World width", model.width, 960..15360) { worldDraft = model.copy(width = it) }
    intField(this, field.translate(0f, row), "World height", model.height, 540..8640) { worldDraft = model.copy(height = it) }
    fun sizeButton(i: Int, text: String, width: Int, height: Int) {
        val pitch = (field.w + 8) / 3
        val box = field.translate(i * pitch, 2 * row).copy(w = pitch - 8f)
        button(box, text, font = 14f) { worldDraft = model.copy(width = width, height = height) }
    }
    sizeButton(0, "Standard", 960, 540); sizeButton(1, "Wide", 2880, 540); sizeButton(2, "Tall", 960, 1620)
    val cam = field.translate(0f, 3 * row)
    button(cam, if (model.follow) "Follow player" else "Fit entire level", "video", font = 15f) {
        worldDraft = model.copy(follow = !model.follow)
    }
    intField(this, other, "Move speed", model.speed, 30..1200) { worldDraft = model.copy(speed = it) }
    if (!model.topDown) {
        intField(this, other.translate(0f, row), "Jump speed", model.jump, 100..1800) { worldDraft = model.copy(jump = it) }
        intField(this, other.translate(0f, 2 * row), "Gravity", model.gravity, 100..4800) { worldDraft = model.copy(gravity = it) }
    } else {
        val info = other.translate(0f, row).copy(h = row * 2 - 9f)
        s.rect(info, Theme.bg, 9f)
        label("Move with the arrows or WASD.", info.x + 14f, info.cy - 15f, info.w - 28f, 15f, Theme.text)
        label("No gravity. Platforms become walls.", info.x + 14f, info.cy + 15f, info.w - 28f, 14f, Theme.muted)
    }
    val mode = other.translate(0f, 3 * row).copy(w = span / 2 - 4)
    button(mode, "Platformer", primary = !model.topDown, font = 14f) { worldDraft = model.copy(topDown = false) }
    button(mode.translate(mode.w + 8, 0f), "Top-down", primary = model.topDown, font = 14f) { worldDraft = model.copy(topDown = true) }
    label(if (model.follow) "The blue frame shows the camera at spawn. Speed is in units per second."
        else "The whole level will stay in view during play.", left, area.bottom - 22f, area.w - 48f, 14f, Theme.muted)
}
