package io.first2d.editor.model

import java.io.File
import java.util.Properties
import io.first2d.project.atomicWrite

enum class Tool { PAN, SELECT, MOVE, ROTATE, SCALE }
enum class Dock { PROJECT, CONSOLE, ANIMATION, EFFECTS, PROFILER }

/** Per-device preferences, never copied into a game archive. */
class Workspace(private val file: File) {
    private val prefs = Properties().apply {
        if (file.isFile) file.inputStream().use { load(it) }
    }
    var left = prefs.getProperty("left")?.toIntOrNull()?.coerceIn(186, 440) ?: 230
    var right = prefs.getProperty("right")?.toIntOrNull()?.coerceIn(264, 520) ?: 304
    var bottom = prefs.getProperty("bottom")?.toIntOrNull()?.coerceIn(150, 600) ?: 225
    var hierarchy = prefs.getProperty("hierarchy", "true").toBoolean()
    var inspector = prefs.getProperty("inspector", "true").toBoolean()
    var dock = prefs.getProperty("dock", "true").toBoolean()
    var grid = prefs.getProperty("grid", "true").toBoolean()
    var snap = prefs.getProperty("snap", "false").toBoolean()
    var spacing = prefs.getProperty("spacing")?.toIntOrNull()?.coerceIn(1, 1024) ?: 32
    var project = prefs.getProperty("project", "")
    var active = Dock.PROJECT
    var tool = Tool.MOVE
    var zoom = 1f
    var x = 0f
    var y = 0f
    var game = false
    /** Game-wide pause, owned by the studio so the fullscreen view and the dock agree. */
    var paused = false
    /** Play the game over the whole window instead of inside the scene dock. */
    var fullscreen = false
    var maximize = false
    var multiple = false
    var debug = false
    fun home() { x = 0f; y = 0f; zoom = 1f }
    fun save() {
        val out = java.io.ByteArrayOutputStream()
        val data = Properties()
        for ((k, v) in mapOf("left" to left, "right" to right, "bottom" to bottom, "grid" to grid,
            "snap" to snap, "spacing" to spacing, "project" to project, "hierarchy" to hierarchy,
            "inspector" to inspector, "dock" to dock)) data[k] = v.toString()
        data.store(out, null)
        atomicWrite(file, out.toByteArray())
    }
}
