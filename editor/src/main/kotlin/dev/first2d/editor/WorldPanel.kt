package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Weight
import dev.first2d.engine.scene.CameraSettings
import dev.first2d.engine.scene.PhysicsSettings
import dev.first2d.engine.scene.World
import dev.first2d.runtime.*

/** The World sheet's pages. Each edits the same working copy, so nothing is applied until Apply. */
internal enum class WorldTab(val title: String) { LEVEL("Level"), CAMERA("Camera"), PHYSICS("Physics") }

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

/** Integer field where an empty answer restores the genre default, shown as [fallback]. */
private fun Workspace.autoIntField(ui: Ui, box: Box, title: String, value: Int?, fallback: Int, range: IntRange, set: (Int?) -> Unit) = with(ui) {
    s.rect(box, Theme.bg, 8f)
    s.rect(box, Theme.border, 8f, 1f)
    label(title, box.x + 14f, box.cy, box.w - 130f, 14f, Theme.muted)
    s.text(value?.toString() ?: "Auto · $fallback", box.right - 14f, box.cy, 15f, Theme.text, Weight.MEDIUM, Align.RIGHT)
    feedback(box)
    controls.hit(box, title) {
        studio.host.input(title, value?.toString() ?: "", numeric = true) { text ->
            val trimmed = text.trim()
            val n = trimmed.toIntOrNull()
            when {
                trimmed.isEmpty() -> set(null)
                n == null || n !in range -> studio.inform("$title must be ${range.first} to ${range.last}. Leave it empty for the default.")
                else -> set(n)
            }
        }
    }
}

private val CAMERA_PRESETS = listOf(
    CameraSettings(),
    CameraSettings(deadZoneWidth = 120, deadZoneHeight = 60, smoothing = .15f),
    CameraSettings(deadZoneWidth = 240, deadZoneHeight = 120, lookAhead = 60, smoothing = .3f),
)

/** A working copy lets authors change several fields without generating partial edits or saves. */
internal fun Workspace.worldPanel(ui: Ui) = with(ui) {
    val area = modal("World", 756f, 410f) { sheet = null }
    val model = worldDraft
    val apply = Box(area.right - 174f, area.y + 12f, 109f, 42f)
    button(apply, "Apply", "check", true, font = 15f) {
        try {
            session.configureWorld(model)
            sheet = null
        } catch (error: IllegalArgumentException) { studio.inform(error.message ?: "Invalid world.") }
    }
    // The tabs sit between the title and Apply; a narrow screen stacks them under the title instead.
    val stacked = area.w < 520f
    val tabs = if (stacked) Box(area.x + 24f, area.y + 58f, 72f, 34f)
        else Box(apply.x - WorldTab.entries.size * 76f, area.y + 14f, 72f, 38f)
    WorldTab.entries.forEachIndexed { index, value ->
        button(tabs.translate(index * 76f, 0f), value.title, primary = worldTab == value, font = 14f) { worldTab = value }
    }
    val shift = if (stacked) 44f else 0f
    val left = area.x + 24f
    val span = (area.w - 76f) / 2
    val row = ((area.h - 153f - shift) / 4f).coerceAtMost(62f)
    val right = left + span + 28f
    val field = Box(left, area.y + 106f + shift, span, row - 9f)
    val other = field.copy(x = right)
    fun heading(x: Float, title: String, key: String) {
        val start = Box(x, field.y - 37f, 21f, 28f)
        icon(key, start, Theme.accent, 18f)
        s.text(title, x + 29f, start.cy, 16f, Theme.text, Weight.MEDIUM)
    }
    fun reset(box: Box, title: String, action: () -> Unit) {
        tool(Box(box.right - 40f, box.y - 43f, 40f, 40f), "rotate-cw", title, size = 17f, onTap = action)
    }
    /** Three preset buttons across [box], in order. */
    fun presets(box: Box, titles: List<String>, pick: (Int) -> Unit) {
        val pitch = (box.w + 8f) / 3f
        titles.forEachIndexed { index, title ->
            button(box.translate(index * pitch, 0f).copy(w = pitch - 8f), title, font = 14f) { pick(index) }
        }
    }
    fun notes(box: Box, lines: List<String>) {
        s.rect(box, Theme.bg, 9f)
        val first = box.cy - (lines.size - 1) * 14f
        lines.forEachIndexed { index, line -> label(line, box.x + 14f, first + index * 28f, box.w - 28f, 14f, Theme.muted) }
    }
    when (worldTab) {
        WorldTab.LEVEL -> {
            heading(left, "Level bounds", "earth")
            heading(right, "Controller", "gauge")
            reset(other, "Reset physics") {
                val defaults = World()
                worldDraft = model.copy(speed = defaults.speed, jump = defaults.jump, gravity = defaults.gravity)
            }
            intField(this, field, "World width", model.width, 960..15360) { worldDraft = model.copy(width = it) }
            intField(this, field.translate(0f, row), "World height", model.height, 540..8640) { worldDraft = model.copy(height = it) }
            presets(field.translate(0f, 2 * row), listOf("Standard", "Wide", "Tall")) { index ->
                val sizes = listOf(960 to 540, 2880 to 540, 960 to 1620)
                worldDraft = model.copy(width = sizes[index].first, height = sizes[index].second)
            }
            button(field.translate(0f, 3 * row), if (model.follow) "Follow player" else "Fit entire level", "video", font = 15f) {
                worldDraft = model.copy(follow = !model.follow)
            }
            intField(this, other, "Move speed", model.speed, 30..1200) { worldDraft = model.copy(speed = it) }
            if (!model.topDown) {
                intField(this, other.translate(0f, row), "Jump speed", model.jump, 100..1800) { worldDraft = model.copy(jump = it) }
                intField(this, other.translate(0f, 2 * row), "Gravity", model.gravity, 100..4800) { worldDraft = model.copy(gravity = it) }
            } else {
                notes(other.translate(0f, row).copy(h = row * 2 - 9f), listOf("Move with the arrows or WASD.", "No gravity. Platforms become walls."))
            }
            val mode = other.translate(0f, 3 * row).copy(w = span / 2 - 4)
            button(mode, "Platformer", primary = !model.topDown, font = 14f) { worldDraft = model.copy(topDown = false) }
            button(mode.translate(mode.w + 8, 0f), "Top-down", primary = model.topDown, font = 14f) { worldDraft = model.copy(topDown = true) }
            label(if (model.follow) "The blue frame shows the camera at spawn. Speed is in units per second."
                else "The whole level will stay in view during play.", left, area.bottom - 22f, area.w - 48f, 14f, Theme.muted)
        }
        WorldTab.CAMERA -> {
            val camera = model.camera
            heading(left, "Tracking", "video")
            heading(right, "Feel", "gauge")
            reset(other, "Reset camera") { worldDraft = model.copy(camera = CameraSettings()) }
            intField(this, field, "Dead zone width", camera.deadZoneWidth, 0..800) { worldDraft = model.copy(camera = camera.copy(deadZoneWidth = it)) }
            intField(this, field.translate(0f, row), "Dead zone height", camera.deadZoneHeight, 0..440) { worldDraft = model.copy(camera = camera.copy(deadZoneHeight = it)) }
            intField(this, field.translate(0f, 2 * row), "Look-ahead", camera.lookAhead, 0..480) { worldDraft = model.copy(camera = camera.copy(lookAhead = it)) }
            presets(field.translate(0f, 3 * row), listOf("Locked", "Relaxed", "Cinematic")) { worldDraft = model.copy(camera = CAMERA_PRESETS[it]) }
            floatField(this, other, "Smoothing", camera.smoothing, 0f..0.95f, "0–0.95") { worldDraft = model.copy(camera = camera.copy(smoothing = it)) }
            floatField(this, other.translate(0f, row), "Zoom", camera.zoom, .5f..3f, "0.5–3") { worldDraft = model.copy(camera = camera.copy(zoom = it)) }
            notes(other.translate(0f, 2 * row).copy(h = row * 2 - 9f), listOf(
                "Smoothing 0 snaps; higher values ease.",
                "Zoom 1 shows one 960 × 540 stage.",
                "Applies while the camera follows."))
            label("The blue frame in the scene is the view where play starts.", left, area.bottom - 22f, area.w - 48f, 14f, Theme.muted)
        }
        WorldTab.PHYSICS -> {
            val physics = model.physics
            heading(left, "Light", "sparkles")
            heading(right, "Rigid bodies", "box")
            reset(other, "Reset physics") { worldDraft = model.copy(physics = PhysicsSettings()) }
            switchRow(this, field, "Shadows: walls block light", model.shadows) { worldDraft = model.copy(shadows = it) }
            notes(field.translate(0f, row).copy(h = row * 3 - 9f), listOf(
                "Soft shadows appear in scenes with",
                "lights and an ambient below 100%.",
                "Attach a Light to an object or add",
                "one in Scene lighting."))
            intField(this, other, "Gravity X", physics.gravityX, -2000..2000) { worldDraft = model.copy(physics = physics.copy(gravityX = it)) }
            autoIntField(this, other.translate(0f, row), "Gravity Y", physics.gravityY, if (model.topDown) 0 else 980, -2000..2000) {
                worldDraft = model.copy(physics = physics.copy(gravityY = it))
            }
            presets(other.translate(0f, 2 * row), listOf("Default", "Weightless", "Moon")) { index ->
                worldDraft = model.copy(physics = physics.copy(gravityY = listOf<Int?>(null, 0, 300)[index]))
            }
            label("Gravity pulls objects with a Rigid body behaviour. The Player keeps the controller gravity on the Level tab.",
                left, area.bottom - 22f, area.w - 48f, 14f, Theme.muted)
        }
    }
}
