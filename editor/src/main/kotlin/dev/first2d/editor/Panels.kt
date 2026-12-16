package dev.first2d.editor

import dev.first2d.editor.scene.AnimationDraft
import dev.first2d.editor.scene.normalize
import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.LuaScriptRuntime
import dev.first2d.projects.spritePath
import dev.first2d.runtime.*
import kotlin.math.roundToInt

internal fun Workspace.hierarchyPanel(ui: Ui, area: Box) = with(ui) {
    s.rect(area, 0xff181a1f.toInt())
    s.line(area.right - 1, area.y, area.right - 1, area.bottom, Theme.border)
    val heading = area.y + 24f
    s.text("Hierarchy", area.x + 16f, heading, 17f, Theme.text, Weight.MEDIUM)
    val scriptTool = Box(area.right - 86f, area.y + 4f, 38f, 38f)
    val lightTool = Box(area.right - 128f, area.y + 4f, 38f, 38f)
    val searchTool = Box(area.right - 44f, area.y + 4f, 38f, 38f)
    tool(scriptTool, "workflow", "Lua script", selected = session.scene.luaScript.isNotEmpty(),
        color = if (session.scene.luaScript.isEmpty()) Theme.muted else Theme.accent, size = 18f) {
        val starter = """-- Runs when this scene starts, then once per fixed simulation step.
            |function on_start()
            |    game.log("Scene ready")
            |end
            |
            |function on_update(dt)
            |    -- Use game.position(id), game.move(id, dx, dy),
            |    -- game.set_position(id, x, y), game.set_visible(id, bool),
            |    -- game.message(text), and game.log(text).
            |end""".trimMargin()
        studio.host.editCode("Scene Lua script", session.scene.luaScript.ifEmpty { starter }) { source ->
            try {
                LuaScriptRuntime.validate(source)
                session.luaScript(source.trim())
            } catch (failure: Throwable) {
                studio.inform("Lua script not saved: ${failure.message ?: "syntax or size error"}")
            }
        }
    }
    tool(lightTool, "sparkles", "Scene lighting", selected = session.scene.lights.isNotEmpty(),
        color = if (session.scene.lights.isEmpty()) Theme.muted else Theme.accent, size = 17f) { sheet = Sheet.LIGHTING }
    tool(searchTool, "search", "Filter hierarchy", selected = hierarchyFilter.isNotEmpty(), size = 17f) {
        studio.host.input("Filter objects", hierarchyFilter) { hierarchyFilter = it.trim() }
    }
    val scene = session.scene
    val picker = Box(area.x + 9f, area.y + 48f, area.w - 18f, 42f)
    s.rect(picker, Theme.elevated, 8f)
    icon("layers", picker.copy(w = 40f), Theme.muted, 19f)
    label(scene.name, picker.x + 39f, picker.cy, picker.w - 72f, 15f, weight = Weight.MEDIUM)
    icon("chevron-down", picker.copy(x = picker.right - 36f, w = 36f), Theme.muted, 17f)
    feedback(picker)
    controls.hit(picker, "Manage scenes") { sheet = Sheet.SCENES }

    val footer = Box(area.x, area.bottom - 52f, area.w, 52f)
    s.line(area.x, footer.y, area.right, footer.y, Theme.border)
    val thumbnail = Box(area.x + 14f, footer.cy - 12f, 36f, 24f)
    s.clipped(thumbnail, 4f) { art(scene.backdrop.image, thumbnail) }
    s.text("Backdrop", thumbnail.right + 10f, footer.cy, 14f, Theme.text, Weight.MEDIUM)
    icon("chevron-right", footer.copy(x = footer.right - 40f, w = 40f), Theme.muted, 17f)
    controls.hit(footer, "Backdrop") { sheet = Sheet.BACKDROP }
    feedback(footer)
    val consoleRow = Box(area.x, footer.y - 40f, area.w, 40f)
    s.line(area.x, consoleRow.y, area.right, consoleRow.y, Theme.border)
    icon("activity", consoleRow.copy(x = area.x + 10f, w = 28f), Theme.muted, 16f)
    s.text("Console & Node Info", consoleRow.x + 42f, consoleRow.cy, 13.5f, Theme.text, Weight.MEDIUM)
    icon("chevron-right", consoleRow.copy(x = consoleRow.right - 36f, w = 36f), Theme.muted, 16f)
    controls.hit(consoleRow, "Open console") { sheet = Sheet.CONSOLE }
    feedback(consoleRow)
    val top = picker.bottom + 6f
    val list = Box(area.x, top, area.w, consoleRow.y - top)
    val row = if (compact) 38f else 42f
    val filtered = scene.drawOrder().asReversed().filter { obj ->
        hierarchyFilter.isBlank() || obj.name.contains(hierarchyFilter, true) ||
            obj.layer.title.contains(hierarchyFilter, true) || obj.role.name.contains(hierarchyFilter, true) ||
            obj.tags.any { it.contains(hierarchyFilter, true) }
    }
    val layers = filtered.groupBy { it.layer }
    val rows = layers.filterKeys { it !in folders }.values.sumOf { it.size }
    if (layers.isEmpty()) s.text("No objects", list.cx, list.y + 32f, 15f, Theme.muted, align = Align.CENTER)
    scrollable(list, hierarchyScroll, layers.size * 36f + rows * row + 6f) { origin ->
        var y = origin
        for ((layer, objects) in layers) {
            val title = Box(area.x + 7f, y, area.w - 14f, 36f)
            icon(if (layer in folders) "chevron-right" else "chevron-down", title.copy(w = 26f), Theme.muted, 16f)
            s.text(layer.title, title.x + 28f, title.cy, 13f, Theme.muted, Weight.MEDIUM)
            controls.hit(title, "Toggle ${layer.title}") { if (!folders.add(layer)) folders.remove(layer) }
            y += title.h
            if (layer in folders) continue
            for (obj in objects) {
                val item = Box(area.x + 6f, y, area.w - 14f, row)
                y += row
                if (item.bottom <= list.y || item.y >= list.bottom) continue
                val active = obj.id == session.selected?.id
                if (active) s.rect(item, Theme.active, 7f)
                session.project.spritePath(obj.sprite.key)?.let {
                    thumbnail(s, it, obj, item.copy(x = item.x + 12f, w = 26f).centered(25f))
                }
                val prefix = if (obj.parentId != null) "└ " else ""
                val suffix = if (obj.zIndex != 0) " [z${obj.zIndex}]" else ""
                label("$prefix${obj.name}$suffix", item.x + 47f, item.cy, item.w - 84f, 14.5f,
                    when { active -> Theme.accent; obj.visible -> Theme.text; else -> Theme.subtle })
                feedback(item)
                controls.hit(item, "Select ${obj.name}") {
                    session.select(obj.id); inspectorScroll.reset()
                    if (obj.transform.bounds.center !in viewport.camera.visible) viewport.camera.centerOn(obj.transform.bounds.center)
                    if (w < 920f) { hierarchy = false; inspector = true }
                }
                tool(item.copy(x = item.right - 36f, w = 36f), if (obj.visible) "eye" else "eye-off",
                    "Visibility of ${obj.name}", color = if (active) Theme.accent else Theme.subtle, size = 17f) {
                    session.update(obj.copy(visible = !obj.visible))
                }
            }
        }
    }
}

internal fun Workspace.inspectorPanel(ui: Ui, area: Box) = with(ui) {
    s.rect(area, 0xff181a1f.toInt())
    s.line(area.x, area.y, area.x, area.bottom, Theme.border)
    val heading = area.y + 24f
    s.text("Inspector", area.x + 16f, heading, 17f, Theme.text, Weight.MEDIUM)
    val obj = viewport.preview ?: session.selected
    if (obj == null) {
        icon("mouse-pointer-click", area.centered(42f).translate(0f, -30f), Theme.subtle, 38f)
        s.text("Select an object", area.cx, area.cy + 17f, 16f, Theme.text, Weight.MEDIUM, Align.CENTER)
        s.text("to edit its properties", area.cx, area.cy + 42f, 14f, Theme.muted, align = Align.CENTER)
        return@with
    }
    val trash = Box(area.right - 46f, heading - 20f, 40f, 40f)
    tool(trash.translate(-80f, 0f), "film", "Animation", size = 18f) {
        animation = AnimationDraft(obj.sprite.animation)
        sheet = Sheet.ANIMATION
    }
    tool(trash.translate(-40f, 0f), "copy", "Duplicate object", size = 18f) { session.duplicate() }
    tool(trash, "trash-2", "Delete object", size = 18f) { session.remove() }
    val list = Box(area.x, area.y + 49f, area.w, area.h - 49f)
    s.line(area.x, list.y, area.right, list.y, Theme.border)
    scrollable(list, inspectorScroll, 590f) { top ->
        val left = area.x + 14f
        val span = area.w - 28f
        val name = Box(left, top + 7f, span, 48f)
        val thumb = name.copy(w = 40f).centered(38f)
        s.rect(thumb, Theme.elevated, 7f)
        session.project.spritePath(obj.sprite.key)?.let { thumbnail(s, it, obj, thumb.inset(3f)) }
        label(obj.name, left + 50f, name.cy, span - 80f, 16f, weight = Weight.MEDIUM)
        icon("pencil", name.copy(x = name.right - 28f, w = 28f), Theme.muted, 16f)
        feedback(name)
        controls.hit(name, "Rename object") {
            studio.host.input("Object name", obj.name) {
                if (it.isBlank()) studio.inform("Enter an object name.") else session.update(obj.copy(name = it.trim()))
            }
        }
        val t = obj.transform
        val modules = Box(left, top + 57f, span - 85f, 36f)
        button(modules, "Components", if (span > 210f) "sliders-horizontal" else null, font = 13f) {
            componentDraft = ComponentDraft(obj); sheet = Sheet.COMPONENTS
        }
        button(modules.copy(x = modules.right + 6f, w = 79f), "Prefab", if (obj.prefabId == null) null else "box",
            primary = obj.prefabId != null, font = 13f) { sheet = Sheet.PREFAB }
        val col = (span - 8f) / 2f
        fun field(i: Int, symbol: String, title: String, value: Float, unit: String = "", apply: (Float) -> GameObject) {
            val box = Box(left + i % 2 * (col + 8f), top + 101f + i / 2 * 48f, col, 40f)
            s.rect(box, Theme.bg, 7f)
            s.rect(box.inset(.5f), Theme.border, 7f, 1f)
            if (symbol == "°") icon("rotate-cw", box.copy(w = 34f), Theme.muted, 15f)
            else s.text(symbol, box.x + 12f, box.cy, 14f, Theme.muted, Weight.MEDIUM)
            val shown = (value * 10).roundToInt().let { if (it % 10 == 0) (it / 10).toString() else (it / 10f).toString() }
            s.text("$shown$unit", box.right - 10f, box.cy, 14f, Theme.text, align = Align.RIGHT)
            feedback(box)
            controls.hit(box, title) {
                studio.host.input(title, shown, numeric = true) { input ->
                    val number = input.trim().toFloatOrNull()
                    if (number == null || !number.isFinite()) studio.inform("Enter a number.")
                    else session.update(apply(number))
                }
            }
        }
        field(0, "X", "Position X", t.x) { obj.copy(transform = t.copy(x = it.coerceIn(0f, session.scene.world.bounds.w))) }
        field(1, "Y", "Position Y", t.y) { obj.copy(transform = t.copy(y = it.coerceIn(0f, session.scene.world.bounds.h))) }
        field(2, "W", "Width", t.width) { obj.copy(transform = t.copy(width = it.coerceIn(1f, 4096f))) }
        field(3, "H", "Height", t.height) { obj.copy(transform = t.copy(height = it.coerceIn(1f, 4096f))) }
        field(4, "°", "Rotation", t.rotation, "°") { obj.copy(transform = t.copy(rotation = normalize(it))) }
        field(5, "α", "Opacity", obj.sprite.opacity * 100, "%") { obj.copy(sprite = obj.sprite.copy(opacity = (it / 100).coerceIn(0f, 1f))) }
        fun option(y: Float, title: String, value: String, which: Sheet) {
            val row = Box(left, y, span, 48f)
            s.text(title, row.x, row.cy, 14f, Theme.muted)
            s.text(value, row.right - 23f, row.cy, 14f, Theme.text, Weight.MEDIUM, Align.RIGHT)
            icon("chevron-down", row.copy(x = row.right - 19f, w = 19f), Theme.muted, 15f)
            feedback(row)
            controls.hit(row, title) { sheet = which }
        }
        option(top + 253f, "Layer", obj.layer.title, Sheet.LAYER)
        option(top + 301f, "Role", obj.role.title, Sheet.ROLE)
        val parentLabel = obj.parentId?.let { pid -> session.scene.objects.find { it.id == pid }?.name } ?: "None"
        option(top + 349f, "Parent", parentLabel, Sheet.PARENT)
        val zRow = Box(left, top + 399f, span, 40f)
        s.rect(zRow, Theme.bg, 7f)
        s.rect(zRow.inset(.5f), Theme.border, 7f, 1f)
        s.text("Z-Index", zRow.x + 12f, zRow.cy, 13f, Theme.muted, Weight.MEDIUM)
        s.text("${obj.zIndex}", zRow.right - 12f, zRow.cy, 14f, Theme.text, align = Align.RIGHT)
        feedback(zRow)
        controls.hit(zRow, "Z-Index") {
            studio.host.input("Z-Index (-999 to 999)", obj.zIndex.toString(), numeric = true) { input ->
                val z = input.trim().toIntOrNull()
                if (z == null) studio.inform("Enter an integer.")
                else session.update(obj.copy(zIndex = z.coerceIn(-999, 999)))
            }
        }
        val tagRow = Box(left, top + 448f, span, 40f)
        s.rect(tagRow, Theme.bg, 7f)
        s.rect(tagRow.inset(.5f), Theme.border, 7f, 1f)
        s.text("Tags", tagRow.x + 12f, tagRow.cy, 13f, Theme.muted, Weight.MEDIUM)
        label(if (obj.tags.isEmpty()) "Add tags…" else obj.tags.joinToString(", "),
            tagRow.x + 54f, tagRow.cy, tagRow.w - 64f, 13f,
            if (obj.tags.isEmpty()) Theme.subtle else Theme.text)
        feedback(tagRow)
        controls.hit(tagRow, "Edit tags") {
            studio.host.input("Object tags (comma-separated)", obj.tags.joinToString(", ")) { input ->
                val cleaned = input.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(8)
                session.update(obj.copy(tags = cleaned))
            }
        }
        val button = Box(left, top + 506f, col, 43f)
        button(button, "Front", "arrow-up", font = 14f) { session.reorder(true) }
        button(button.translate(col + 8f, 0f), "Back", "arrow-down", font = 14f) { session.reorder(false) }
    }
}

internal fun thumbnail(s: Surface, image: String, obj: GameObject, dest: Box) {
    val bounds = s.imageBounds(image) ?: return
    s.image(image, dest, Fit.CONTAIN, smooth = false, source = obj.sprite.animation?.frame(bounds, 0.0) ?: bounds)
}
