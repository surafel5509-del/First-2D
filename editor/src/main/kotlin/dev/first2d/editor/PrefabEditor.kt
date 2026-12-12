package dev.first2d.editor

import dev.first2d.editor.scene.Tool
import dev.first2d.engine.core.*
import dev.first2d.engine.render.*
import dev.first2d.projects.*
import dev.first2d.runtime.*

private fun Workspace.saveRecipe() {
    val selected = session.selected ?: return studio.inform("Select an object first.")
    studio.host.input("Prefab name", selected.name.take(NAME_LIMIT)) { name ->
        editRecipe { session.makePrefab(name.trim()); sheet = Sheet.PREFABS }
    }
}

private fun Workspace.editRecipe(edit: () -> Unit) {
    try { edit() } catch (error: IllegalArgumentException) { studio.inform(error.message ?: "Cannot apply this prefab.") }
}

internal fun Workspace.prefabInstance(ui: Ui) = with(ui) {
    val instance = session.selected ?: return@with
    val recipe = session.project.prefabs.find { it.id == instance.prefabId }
    val area = modal(recipe?.name ?: "Create a prefab", 581f, 296f) { sheet = null }
    val x = area.x + 24f
    val span = area.w - 48f
    val buttons = Box(x, area.bottom - 73f, span, 48f)
    if (recipe == null) {
        icon("boxes", Box(x, area.y + 83f, 75f, 84f), Theme.accent, 54f)
        label(instance.name, x + 94f, area.y + 91f, span - 96f, 18f, weight = Weight.MEDIUM)
        label("Place linked copies across levels and update their", x + 94f, area.y + 126f, span - 96f, 15f, Theme.muted)
        label("sprite, size, role and components together.", x + 94f, area.y + 152f, span - 96f, 15f, Theme.muted)
        button(buttons.copy(w = 173f), "View library", "boxes") { sheet = Sheet.PREFABS }
        button(buttons.copy(x = buttons.right - 181f, w = 181f), "Save prefab", "box", true) { saveRecipe() }
    } else {
        val count = session.project.scenes.sumOf { s -> s.objects.count { it.prefabId == recipe.id } }
        val override = instance != recipe.synchronize(instance)
        s.text("$count linked   ·   ${if (override) "Local changes" else "In sync"}", x, area.y + 86f, 16f, Theme.accent, Weight.MEDIUM)
        s.text("Apply to all replaces size, rotation, role, sprite and components.", x, area.y + 119f, 15f, Theme.muted)
        s.text("Position, name, visibility and layer stay local.", x, area.y + 145f, 15f, Theme.muted)
        val link = Box(x, area.y + 165f, 170f, 42f)
        button(link, "View library", "boxes", font = 14f) { sheet = Sheet.PREFABS }
        button(buttons.copy(w = 132f), "Unlink") { session.detach(); sheet = null }
        button(buttons.copy(x = buttons.right - 365f, w = 159f), "Revert", "rotate-cw") {
            editRecipe { session.revert(recipe); sheet = null }
        }
        button(buttons.copy(x = buttons.right - 196f, w = 196f), "Apply to all", "check", true) {
            editRecipe { session.publish(recipe); sheet = null; studio.inform("Updated $count linked objects.") }
        }
    }
}

internal fun Workspace.prefabs(ui: Ui) = with(ui) {
    val area = modal("Assets", 664f, 434f) { sheet = null }
    val header = Box(area.x + 22f, area.y + 60f, area.w - 44f, 50f)
    assetTabs(this, header)
    if (session.selected != null) button(header.copy(x = header.right - 172f, w = 172f), "Save selected", "plus", true, font = 15f) {
        saveRecipe()
    }
    val recipes = session.project.prefabs
    val list = Box(header.x, header.bottom + 12f, header.w, area.bottom - header.bottom - 34f)
    if (recipes.isEmpty()) {
        s.rect(list, Theme.bg, 12f)
        icon("boxes", list.translate(0f, -39f), Theme.muted, 40f)
        s.text("Reuse objects across scenes", list.cx, list.cy + 9f, 18f, Theme.text, Weight.MEDIUM, Align.CENTER)
        s.text("Select an object and tap Prefab in the Inspector.", list.cx, list.cy + 39f, 15f, Theme.muted, align = Align.CENTER)
    } else scrollable(list, sheetScroll, recipes.size * 76f) { y ->
        recipes.asReversed().forEachIndexed { index, recipe ->
            val row = Box(list.x, y + index * 76f, list.w - 7f, 70f)
            if (row.y > list.bottom || row.bottom < list.y) return@forEachIndexed
            val obj = recipe.prototype
            val thumb = row.copy(w = 62f).centered(56f)
            s.rect(thumb, Theme.bg, 7f)
            session.project.spritePath(obj.sprite.key)?.let { key ->
                val bounds = s.imageBounds(key)
                if (bounds != null) s.image(key, thumb.inset(6f), Fit.CONTAIN, smooth = false,
                    source = obj.sprite.animation?.frame(bounds, 0.0) ?: bounds)
            }
            val count = session.project.scenes.sumOf { scene -> scene.objects.count { it.prefabId == recipe.id } }
            label(recipe.name, thumb.right + 16f, row.cy - 11f, row.w - 312f, 16f, weight = Weight.MEDIUM)
            label("${obj.role.title}   ·   $count linked", thumb.right + 16f, row.cy + 13f, row.w - 312f, 14f, Theme.muted)
            button(Box(row.right - 206f, row.cy - 22f, 145f, 44f), "Place", "plus", font = 15f) {
                editRecipe {
                    val at = viewport.camera.focus
                    session.placePrefab(recipe, Point(viewport.snap(at.x).coerceIn(0f, session.scene.world.bounds.w),
                        viewport.snap(at.y).coerceIn(0f, session.scene.world.bounds.h)))
                    viewport.tool = Tool.MOVE; painting = false; sheet = null; inspectorScroll.reset()
                }
            }
            tool(Box(row.right - 48f, row.cy - 23f, 46f, 46f), "trash-2", "Delete ${recipe.name} prefab", size = 18f) {
                session.removePrefab(recipe); studio.inform("Prefab removed. Its objects are still in the scenes. Undo to restore.")
            }
        }
    }
}
