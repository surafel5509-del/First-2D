package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.node.SceneTree
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Weight
import dev.first2d.engine.scene.Role
import dev.first2d.engine.script.LuaScriptRuntime
import dev.first2d.engine.script.signalError
import dev.first2d.projects.spritePath
import dev.first2d.runtime.*

/**
 * Live Engine Console, SceneTree Diagnostics, Lua Script Template Loader,
 * and Parent-Child Node Reparenting sheet (with strict cycle prevention).
 */
internal fun Workspace.consoleSheet(ui: Ui) = with(ui) {
    val area = modal("Engine Console & Diagnostics", 640f, 446f) { sheet = null }
    val scene = session.scene
    val parentMap = scene.objects.mapNotNull { o -> o.parentId?.let { o.id to it } }.toMap()
    val zMap = scene.objects.associate { it.id to it.zIndex }
    val tree = SceneTree.fromScene(scene, parentMap, zMap)

    val diagnostics = buildList {
        val players = scene.objects.count { it.visible && it.role == Role.PLAYER }
        when (players) {
            0 -> add(Theme.danger to "ERROR: No visible Player object in '${scene.name}'.")
            1 -> add(Theme.accent to "OK: Active Player object configured.")
            else -> add(Theme.danger to "ERROR: $players visible Player objects found (expected 1).")
        }
        val missingSprites = scene.objects.count { session.project.spritePath(it.sprite.key) == null }
        if (missingSprites > 0) add(Theme.danger to "ERROR: $missingSprites object(s) reference missing sprites.")
        else add(Theme.accent to "OK: All ${scene.objects.size} sprite references resolved.")

        val missingTiles = scene.tiles.keys.count { session.project.spritePath(it) == null }
        if (missingTiles > 0) add(Theme.danger to "ERROR: $missingTiles tile(s) missing textures.")

        scene.signalError(session.project.scenes)?.let { add(Theme.danger to "SIGNAL: $it") }

        if (scene.luaScript.isNotBlank()) {
            try {
                LuaScriptRuntime.validate(scene.luaScript)
                add(Theme.accent to "LUA OK: Script validated (${scene.luaScript.length} chars).")
            } catch (err: Throwable) {
                add(Theme.danger to "LUA ERROR: ${err.message?.lineSequence()?.firstOrNull() ?: "syntax error"}")
            }
        } else {
            add(Theme.muted to "LUA: No script attached to this scene.")
        }
    }

    val stats = Box(area.x + 20f, area.y + 62f, area.w - 40f, 40f)
    s.rect(stats, Theme.bg, 8f)
    s.text(
        "Nodes ${tree.nodeCount() - 1}   ·   Scenes ${session.project.scenes.size}   ·   Tiles ${scene.tiles.count}   ·   Lights ${scene.lights.size}   ·   Sounds ${session.project.sounds.size}",
        stats.cx, stats.cy, 12.5f, Theme.text, Weight.MEDIUM, Align.CENTER,
    )

    val listBox = Box(area.x + 20f, stats.bottom + 12f, area.w - 40f, 178f)
    s.rect(listBox, 0xff101216.toInt(), 8f)
    s.rect(listBox, Theme.border, 8f, 1f)
    var y = listBox.y + 18f
    for ((col, msg) in diagnostics) {
        if (y > listBox.bottom - 12f) break
        label(msg, listBox.x + 12f, y, listBox.w - 24f, 12.5f, col, Weight.MEDIUM)
        y += 23f
    }

    s.text("Load Lua Script Template (replaces current scene script):", area.x + 20f, listBox.bottom + 24f, 13f, Theme.muted, Weight.MEDIUM)
    val templates = listOf(
        "Patrol + Log" to """-- Smooth patrol + console logging
local t = 0
function on_start()
    game.log("Patrol started at time " .. game.time())
    game.set_var("ready", "true")
end
function on_update(dt)
    t = t + dt
    if game.input("fire") then
        game.log("Fire held! Score=" .. game.score())
    end
end""",
        "Particles FX" to """-- Trigger fire & sparks bursts on a timer
function burst()
    game.emit("FIRE", 480, 300, 14)
    game.emit("SPARKS", 480, 300, 10)
    game.after(1.5, "burst")
end
function on_start()
    game.after(0.5, "burst")
    game.log("Particle timer armed.")
end""",
        "HUD + Raycast" to """-- Log forward line-of-sight rays and player score
function on_start()
    game.log("Raycast probe active")
end
function on_update(dt)
    local p = game.find("PLAYER")
    if p then
        local pos = game.position(p)
        if pos then
            local hit = game.raycast(pos.x, pos.y, pos.x + 180, pos.y)
            if hit and math.floor(game.time() * 4) % 4 == 0 then
                game.log("Ray hit dist=" .. math.floor(hit.dist))
            end
        end
    end
end""",
    )
    val btnW = (area.w - 56f) / 3f
    templates.forEachIndexed { i, (title, code) ->
        val box = Box(area.x + 20f + i * (btnW + 8f), listBox.bottom + 42f, btnW, 42f)
        button(box, title, font = 13f) {
            try {
                LuaScriptRuntime.validate(code)
                session.luaScript(code)
                studio.inform("Loaded '$title' Lua template.")
            } catch (e: Throwable) {
                studio.inform("Template failed validation: ${e.message}")
            }
        }
    }

    val openScript = Box(area.x + 20f, area.bottom - 56f, 180f, 38f)
    button(openScript, "Edit Lua Script", "workflow", primary = true, font = 13.5f) {
        val current = scene.luaScript
        sheet = null
        studio.host.editCode("Scene Lua script", current) { source ->
            try {
                LuaScriptRuntime.validate(source)
                session.luaScript(source.trim())
            } catch (failure: Throwable) {
                studio.inform("Lua script not saved: ${failure.message ?: "syntax or size error"}")
            }
        }
    }
    button(Box(area.right - 130f, area.bottom - 56f, 110f, 38f), "Close", font = 13.5f) { sheet = null }
}

internal fun Workspace.parentSheet(ui: Ui) = with(ui) {
    val obj = session.selected ?: run { sheet = null; return@with }
    val area = modal("Parent Node for ${obj.name}", 440f, 380f) { sheet = null }
    val scene = session.scene
    // Exclude self and any descendant to guarantee acyclic hierarchy
    fun isDescendantOfSelected(candidateId: String): Boolean {
        var cur: String? = candidateId
        val visited = mutableSetOf<String>()
        while (cur != null && visited.add(cur)) {
            if (cur == obj.id) return true
            cur = scene.objects.find { it.id == cur }?.parentId
        }
        return false
    }
    val candidates = listOf<Pair<String?, String>>(null to "None (Scene Root)") +
        scene.objects.filter { it.id != obj.id && !isDescendantOfSelected(it.id) }.map { it.id to "${it.name} (${it.layer.title})" }

    val list = Box(area.x + 16f, area.y + 62f, area.w - 32f, area.h - 80f)
    scrollable(list, sheetScroll, candidates.size * 44f + 8f) { origin ->
        var y = origin
        for ((pid, labelText) in candidates) {
            val row = Box(list.x + 4f, y, list.w - 8f, 40f)
            val active = obj.parentId == pid
            if (active) s.rect(row, Theme.active, 7f)
            label(labelText, row.x + 14f, row.cy, row.w - 28f, 14f, if (active) Theme.accent else Theme.text, Weight.MEDIUM)
            feedback(row)
            controls.hit(row, labelText) {
                session.update(obj.copy(parentId = pid))
                sheet = null
            }
            y += 44f
        }
    }
}
