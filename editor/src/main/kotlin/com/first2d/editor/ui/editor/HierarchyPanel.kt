package com.first2d.editor.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import com.first2d.core.model.GameObject
import com.first2d.core.model.Scene
import com.first2d.core.model.collider
import com.first2d.core.model.collectible
import com.first2d.core.model.goal
import com.first2d.core.model.platformer
import com.first2d.core.model.spriteRenderer
import com.first2d.editor.design.Divider
import com.first2d.editor.design.F2Dialog
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.Icon
import com.first2d.editor.design.IconButtonF2
import com.first2d.editor.design.MenuRow
import com.first2d.editor.design.PanelTitle
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.Space
import com.first2d.editor.design.TextFieldF2
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState
import androidx.compose.material3.MaterialTheme

/**
 * Scene hierarchy and scene list.
 *
 * Two stacked sections, Unity-style: the scene tabs (which scene is open) and
 * the object tree of the current scene. Rows show the object's identity (icon
 * derived from its first meaningful component), visibility and lock state, and
 * selecting a row selects the object in the viewport. The eye/lock icons are
 * live controls, not decoration.
 */
@Composable
fun HierarchyPanel(state: EditorState, modifier: Modifier = Modifier) {
    val project = state.project ?: return
    val scene = state.scene ?: return
    var search by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<GameObject?>(null) }
    var addSceneDialog by remember { mutableStateOf(false) }

    Column(modifier.background(f2d.surface)) {
        // ---------------------------------------------------------------
        // Scenes
        // ---------------------------------------------------------------
        Row(
            modifier = Modifier.fillMaxWidth().height(34.dp).background(f2d.toolbar).padding(horizontal = Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PanelTitle("Scenes")
            Spacer(Modifier.weight(1f))
            IconButtonF2(F2Icon.Add, onClick = { addSceneDialog = true }, size = 24.dp, iconSize = 13.dp)
        }
        Column(Modifier.fillMaxWidth().height(112.dp)) {
            LazyColumn(Modifier.fillMaxWidth()) {
                items(project.scenes, key = { it.id }) { s ->
                    SceneRow(
                        state = state,
                        scene = s,
                        active = s.id == scene.id,
                        start = s.id == project.startSceneId,
                    )
                }
            }
        }
        Divider()
        // ---------------------------------------------------------------
        // Objects
        // ---------------------------------------------------------------
        Row(
            modifier = Modifier.fillMaxWidth().height(34.dp).background(f2d.toolbar).padding(horizontal = Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PanelTitle("Hierarchy")
            Spacer(Modifier.weight(1f))
            IconButtonF2(
                F2Icon.Search, onClick = { state.tool = com.first2d.editor.state.Tool.Select },
                size = 24.dp, iconSize = 13.dp,
            )
            IconButtonF2(F2Icon.Save, onClick = { state.saveNow() }, size = 24.dp, iconSize = 13.dp)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                TextFieldF2(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = "Find object…",
                    textStyle = MaterialTheme.typography.bodySmall,
                )
            }
        }
        val visibleObjects = scene.objects
            .filter { search.isBlank() || it.name.contains(search, ignoreCase = true) }
            .sortedWith(compareByDescending<GameObject> { it.layer }.thenBy { it.name })
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (visibleObjects.isEmpty()) {
                item {
                    Row(Modifier.padding(Space.md), verticalAlignment = Alignment.CenterVertically) {
                        Icon(F2Icon.Search, size = 12.dp, tint = f2d.textTertiary)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (search.isBlank()) "No objects yet — use + in the toolbar" else "No matches",
                            style = MaterialTheme.typography.labelSmall,
                            color = f2d.textTertiary,
                        )
                    }
                }
            }
            items(visibleObjects, key = { it.id }) { obj ->
                ObjectRow(
                    stateRef = state,
                    obj = obj,
                    selected = obj.id == state.selectedObjectId,
                    onClick = { state.select(obj.id) },
                    onFocus = { state.focusObject(obj.id) },
                    onToggleVisible = {
                        state.edit(com.first2d.core.editor.SceneEdit.SetVisible(obj.id, !obj.visible), recordHistory = false)
                    },
                    onToggleLock = {
                        state.edit(com.first2d.core.editor.SceneEdit.SetLocked(obj.id, !obj.locked), recordHistory = false)
                    },
                    onRename = { renaming = obj },
                )
            }
        }
        Divider()
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(F2Icon.Box, size = 11.dp, tint = f2d.textTertiary)
            Spacer(Modifier.width(4.dp))
            Text(
                "${scene.objects.size} objects",
                style = MaterialTheme.typography.labelSmall,
                color = f2d.textTertiary,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Start: ${project.sceneById(project.startSceneId)?.name ?: "—"}",
                style = MaterialTheme.typography.labelSmall,
                color = f2d.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    if (addSceneDialog) {
        var name by remember { mutableStateOf("Scene ${project.scenes.size + 1}") }
        F2Dialog(title = "New scene", onDismiss = { addSceneDialog = false }, icon = F2Icon.Layers) {
            TextFieldF2(value = name, onValueChange = { name = it }, label = "Scene name")
            Spacer(Modifier.height(Space.md))
            Text(
                "A new scene starts with a ground, a player, three coins and a goal — ready to Play.",
                style = MaterialTheme.typography.bodySmall,
                color = f2d.textSecondary,
            )
            Spacer(Modifier.height(Space.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Spacer(Modifier.weight(1f))
                SecondaryButton("Cancel", { addSceneDialog = false })
                PrimaryButton("Create", {
                    state.addScene(name)
                    addSceneDialog = false
                }, enabled = name.isNotBlank())
            }
        }
    }

    renaming?.let { obj ->
        var name by remember(obj.id) { mutableStateOf(obj.name) }
        F2Dialog(title = "Rename object", onDismiss = { renaming = null }, icon = F2Icon.Edit) {
            TextFieldF2(value = name, onValueChange = { name = it }, label = "Object name")
            Spacer(Modifier.height(Space.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Spacer(Modifier.weight(1f))
                SecondaryButton("Cancel", { renaming = null })
                PrimaryButton("Rename", {
                    state.edit(com.first2d.core.editor.SceneEdit.RenameObject(obj.id, name))
                    renaming = null
                }, enabled = name.isNotBlank())
            }
        }
    }
}

/** A scene entry with long-press actions (rename/duplicate/delete/start). */
@Composable
private fun SceneRow(state: EditorState, scene: Scene, active: Boolean, start: Boolean) {
    var menu by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var deleteDialog by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (active) f2d.accentSoft else Color.Transparent)
            .clickable { state.selectScene(scene.id) }
            .pointerInput(scene.id) {
                detectTapGestures(onLongPress = { menu = true })
            }
            .padding(horizontal = Space.sm, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(16.dp)
                .clip(CircleShape)
                .background(if (active) f2d.accent else if (start) f2d.success else Color.Transparent),
        )
        Spacer(Modifier.width(8.dp))
        Icon(
            F2Icon.Layers,
            size = 13.dp,
            tint = if (active) f2d.accent else f2d.textTertiary,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            scene.name,
            style = MaterialTheme.typography.bodySmall,
            color = if (active) f2d.textPrimary else f2d.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (start) {
            Text(
                "START",
                style = MaterialTheme.typography.labelSmall,
                color = f2d.success,
                fontSize = 8.sp,
            )
            Spacer(Modifier.width(4.dp))
        }
        IconButtonF2(F2Icon.More, onClick = { menu = true }, size = 22.dp, iconSize = 12.dp)
    }

    if (menu) {
        F2Dialog(title = scene.name, onDismiss = { menu = false }, icon = F2Icon.Layers) {
            MenuRow("Open scene", F2Icon.Folder, { menu = false; state.selectScene(scene.id) })
            MenuRow("Set as start scene", F2Icon.Play, {
                menu = false
                state.setStartScene(scene.id)
                state.success("'${scene.name}' is now the start scene")
            })
            MenuRow("Rename", F2Icon.Edit, { menu = false; renameDialog = true })
            MenuRow("Duplicate", F2Icon.Copy, { menu = false; state.duplicateScene(scene.id) })
            MenuRow("Delete", F2Icon.Trash, { menu = false; deleteDialog = true }, iconTint = f2d.danger)
        }
    }
    if (renameDialog) {
        var name by remember(scene.id) { mutableStateOf(scene.name) }
        F2Dialog(title = "Rename scene", onDismiss = { renameDialog = false }, icon = F2Icon.Edit) {
            TextFieldF2(value = name, onValueChange = { name = it }, label = "Scene name")
            Spacer(Modifier.height(Space.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Spacer(Modifier.weight(1f))
                SecondaryButton("Cancel", { renameDialog = false })
                PrimaryButton("Rename", {
                    state.renameScene(scene.id, name)
                    renameDialog = false
                }, enabled = name.isNotBlank())
            }
        }
    }
    if (deleteDialog) {
        F2Dialog(title = "Delete scene?", onDismiss = { deleteDialog = false }, icon = F2Icon.Warning) {
            Text(
                "'${scene.name}' and its ${scene.objects.size} objects will be deleted.",
                style = MaterialTheme.typography.bodyMedium,
                color = f2d.textSecondary,
            )
            Spacer(Modifier.height(Space.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Spacer(Modifier.weight(1f))
                SecondaryButton("Keep", { deleteDialog = false })
                SecondaryButton("Delete", { state.deleteScene(scene.id); deleteDialog = false }, danger = true)
            }
        }
    }
}

/** One hierarchy row. */
@Composable
private fun ObjectRow(
    stateRef: EditorState,
    obj: GameObject,
    selected: Boolean,
    onClick: () -> Unit,
    onFocus: () -> Unit,
    onToggleVisible: () -> Unit,
    onToggleLock: () -> Unit,
    onRename: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) f2d.accentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .pointerInput(obj.id) {
                detectTapGestures(
                    onLongPress = { menu = true },
                    onDoubleTap = { onFocus() },
                )
            }
            .padding(start = Space.sm, end = 2.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Layer index + colour bar.
        Box(
            Modifier
                .width(2.dp)
                .height(18.dp)
                .clip(CircleShape)
                .background(objectAccent(obj).copy(alpha = if (obj.visible) 0.9f else 0.3f)),
        )
        Spacer(Modifier.width(6.dp))
        ObjectTypeIcon(obj)
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(
                obj.name,
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    !obj.visible -> f2d.textTertiary
                    selected -> f2d.textPrimary
                    else -> f2d.textSecondary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                objectSubtitle(obj),
                style = MaterialTheme.typography.labelSmall,
                color = f2d.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButtonF2(
            if (obj.visible) F2Icon.Eye else F2Icon.EyeOff,
            onClick = onToggleVisible,
            size = 24.dp,
            iconSize = 13.dp,
            tint = if (obj.visible) f2d.textTertiary else f2d.warning,
        )
        IconButtonF2(
            if (obj.locked) F2Icon.Lock else F2Icon.Unlock,
            onClick = onToggleLock,
            size = 22.dp,
            iconSize = 12.dp,
            tint = if (obj.locked) f2d.warning else f2d.textTertiary,
        )
        IconButtonF2(F2Icon.More, onClick = { menu = true }, size = 22.dp, iconSize = 12.dp)
    }

    if (menu) {
        F2Dialog(title = obj.name, onDismiss = { menu = false }, icon = F2Icon.Box) {
            MenuRow("Focus in viewport", F2Icon.Camera, { menu = false; onFocus() })
            MenuRow("Rename", F2Icon.Edit, { menu = false; onRename() })
            MenuRow("Duplicate", F2Icon.Copy, {
                menu = false
                stateRef.edit(com.first2d.core.editor.SceneEdit.DuplicateObject(obj.id))
            })
            MenuRow("Bring forward", F2Icon.ArrowUp, {
                menu = false
                stateRef.edit(com.first2d.core.editor.SceneEdit.BringForward(obj.id))
            })
            MenuRow("Send backward", F2Icon.ArrowDown, {
                menu = false
                stateRef.edit(com.first2d.core.editor.SceneEdit.SendBackward(obj.id))
            })
            MenuRow(
                if (obj.locked) "Unlock" else "Lock",
                if (obj.locked) F2Icon.Unlock else F2Icon.Lock,
                { menu = false; onToggleLock() },
            )
            MenuRow("Delete", F2Icon.Trash, {
                menu = false
                stateRef.edit(com.first2d.core.editor.SceneEdit.DeleteObject(obj.id))
                stateRef.select(null)
            }, iconTint = f2d.danger)
        }
    }
}

/** Icon that communicates the object's role at a glance. */
@Composable
private fun ObjectTypeIcon(obj: GameObject) {
    val (icon, color) = when {
        obj.platformer() != null -> F2Icon.Touch to f2d.accent
        obj.collectible() != null -> F2Icon.Star to Color(0xFFF2B33D)
        obj.goal() != null -> F2Icon.Location to f2d.success
        obj.collider()?.solid == true -> F2Icon.Box to Color(0xFFA98263)
        obj.collider() != null -> F2Icon.Puzzle to Color(0xFF63B3F7)
        obj.spriteRenderer() != null -> F2Icon.Sprite to Color(0xFF9A8CD6)
        else -> F2Icon.Box to f2d.textTertiary
    }
    Box(
        Modifier
            .height(20.dp)
            .width(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, size = 13.dp, tint = color)
    }
}

private fun objectSubtitle(obj: GameObject): String {
    val parts = mutableListOf<String>()
    if (obj.platformer() != null) parts += "Player"
    if (obj.collectible() != null) parts += "Collectible"
    if (obj.goal() != null) parts += "Goal"
    if (obj.collider()?.solid == true) parts += "Solid"
    if (obj.collider()?.trigger != null) parts += "Trigger"
    if (parts.isEmpty()) parts += "Layer ${obj.layer}"
    return parts.joinToString(" · ")
}

private fun objectAccent(obj: GameObject): Color = when {
    obj.platformer() != null -> Color(0xFF4C8DF6)
    obj.collectible() != null -> Color(0xFFF2B33D)
    obj.goal() != null -> Color(0xFF3FD68A)
    obj.collider() != null -> Color(0xFF8B9AB3)
    else -> Color(0xFF7C6BB0)
}
