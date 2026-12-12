package com.first2d.editor.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.first2d.core.editor.SceneEdit
import com.first2d.core.model.Component
import com.first2d.core.model.GameObject
import com.first2d.core.model.animator
import com.first2d.core.model.checkpoint
import com.first2d.core.model.collider
import com.first2d.core.model.enemy
import com.first2d.core.model.hazard
import com.first2d.core.model.logic
import com.first2d.core.model.mover
import com.first2d.core.model.collectible
import com.first2d.core.model.goal
import com.first2d.core.model.platformer
import com.first2d.core.model.spriteRenderer
import com.first2d.editor.design.Collapsible
import com.first2d.editor.design.Divider
import com.first2d.editor.design.EmptyState
import com.first2d.editor.design.F2Dialog
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.HintText
import com.first2d.editor.design.Icon
import com.first2d.editor.design.IconButtonF2
import com.first2d.editor.design.IconTile
import com.first2d.editor.design.MenuRow
import com.first2d.editor.design.NumberField
import com.first2d.editor.design.MenuRow as MenuRowF2
import com.first2d.editor.design.PanelTitle
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.PropertyRow
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.SectionHeader
import com.first2d.editor.design.Space
import com.first2d.editor.design.StatusPill
import com.first2d.editor.design.SwitchF2
import com.first2d.editor.design.TextFieldF2
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState

/**
 * The object inspector.
 *
 * Mirrors the reference editor's right panel: header with object identity,
 * collapsible sections for Transform / Sprite / Collider / behaviour components,
 * and an "Add component" action. Every control writes through
 * [EditorState.updateTransform] / [SceneEdit], so the viewport and undo history
 * stay in sync on the next frame.
 *
 * When nothing is selected it shows scene-level properties (name, size, sky,
 * camera) instead of an empty panel.
 */
@Composable
fun InspectorPanel(
    state: EditorState,
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
    onDelete: () -> Unit,
) {
    val obj = state.selectedObject
    Column(modifier.background(f2d.surface)) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth().height(38.dp).background(f2d.toolbar).padding(horizontal = Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(F2Icon.Settings, size = 13.dp, tint = f2d.textSecondary)
            Spacer(Modifier.width(6.dp))
            PanelTitle("Inspector")
            Spacer(Modifier.weight(1f))
            IconButtonF2(F2Icon.Close, onClick = onClose, size = 24.dp, iconSize = 13.dp)
        }
        Divider()

        if (obj == null) {
            SceneProperties(state)
        } else {
            ObjectProperties(state, obj, onDelete)
        }
    }
}

/** Scene-level properties, shown when no object is selected. */
@Composable
private fun SceneProperties(state: EditorState) {
    val scene = state.scene ?: return
    var skyTop by remember(scene.id) { mutableStateOf(scene.skyTop) }
    var skyBottom by remember(scene.id) { mutableStateOf(scene.skyBottom) }
    Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(f2d.surfaceRaised).padding(Space.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(F2Icon.Layers, f2d.accent, size = 32.dp, iconSize = 16.dp)
                Spacer(Modifier.width(Space.sm))
                Column(Modifier.weight(1f)) {
                    Text(
                        scene.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = f2d.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("Scene", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                }
            }
        }
        Divider()
        Spacer(Modifier.height(4.dp))
        SectionTitle("Scene settings")
        PropertyRow("Width") {
            NumberField(
                value = scene.width.toFloat(),
                onValueChange = { state.edit(SceneEdit.ResizeScene(it.toInt(), scene.height), recordHistory = false) },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Text("px", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
        }
        PropertyRow("Height") {
            NumberField(
                value = scene.height.toFloat(),
                onValueChange = { state.edit(SceneEdit.ResizeScene(scene.width, it.toInt()), recordHistory = false) },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Text("px", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
        }
        Spacer(Modifier.height(Space.sm))
        Divider()
        Spacer(Modifier.height(4.dp))
        SectionTitle("Sky")
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) {
                SkySwatch("Top", skyTop, f2d) { skyTop = it; state.edit(SceneEdit.SetSky(it, skyBottom), recordHistory = false) }
            }
            Box(Modifier.weight(1f)) {
                SkySwatch("Bottom", skyBottom, f2d) { skyBottom = it; state.edit(SceneEdit.SetSky(skyTop, it), recordHistory = false) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (preset in listOf(
                Pair("#5BC0EB", "#BFE8F5"),
                Pair("#6D5BD0", "#F7C9A3"),
                Pair("#1E2B4D", "#3E5C87"),
                Pair("#0F2027", "#2C5364"),
            )) {
                Box(
                    Modifier
                        .height(26.dp)
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(Color(android.graphics.Color.parseColor(preset.first)), Color(android.graphics.Color.parseColor(preset.second))),
                            ),
                        )
                        .clickable {
                            skyTop = preset.first
                            skyBottom = preset.second
                            state.edit(SceneEdit.SetSky(preset.first, preset.second), recordHistory = false)
                        },
                )
            }
        }
        Spacer(Modifier.height(Space.sm))
        Divider()
        Spacer(Modifier.height(4.dp))
        SectionTitle("Camera")
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Follow player", style = MaterialTheme.typography.bodySmall, color = f2d.textSecondary)
                Text(
                    "Camera tracks the player during play",
                    style = MaterialTheme.typography.labelSmall,
                    color = f2d.textTertiary,
                )
            }
            SwitchF2(
                checked = scene.camera.followPlayer,
                onCheckedChange = { enabled -> state.setCameraFollow(enabled) },
            )
        }
        Spacer(Modifier.height(Space.sm))
        PropertyRow("Zoom") {
            NumberField(
                value = state.zoom * 100f,
                onValueChange = { state.zoomByPercent(it) },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Text("%", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
        }
        Spacer(Modifier.height(Space.sm))
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SecondaryButton("Fit level", { state.fitScene() }, modifier = Modifier.weight(1f), icon = F2Icon.Fit)
            SecondaryButton("Center", {
                state.setCamera(com.first2d.core.model.Vec2(scene.width / 2f, scene.height / 2f))
            }, modifier = Modifier.weight(1f), icon = F2Icon.Camera)
        }
        Spacer(Modifier.height(Space.md))
    }
}

@Composable
private fun SkySwatch(label: String, value: String, palette: com.first2d.editor.design.First2DColors, onChange: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(com.first2d.core.model.F2Color.parseOr(value, com.first2d.core.model.F2Color.editorBlue).let { Color(it.toArgbInt()) }),
            )
            Spacer(Modifier.width(5.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
        }
        Spacer(Modifier.height(2.dp))
        TextFieldF2(
            value = text,
            onValueChange = {
                text = it
                if (com.first2d.core.model.F2Color.parse(it) != null) onChange(it)
            },
            textStyle = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        modifier = Modifier.padding(horizontal = Space.md, vertical = 6.dp),
        style = MaterialTheme.typography.labelSmall,
        color = f2d.textTertiary,
        letterSpacing = 0.6.sp,
    )
}

/** Inspector body when an object is selected. */
@Composable
private fun ObjectProperties(state: EditorState, obj: GameObject, onDelete: () -> Unit) {
    var showAddComponent by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var transformExpanded by remember { mutableStateOf(true) }
    var spriteExpanded by remember { mutableStateOf(true) }
    var colliderExpanded by remember { mutableStateOf(false) }
    var behaviourExpanded by remember { mutableStateOf(true) }

    val sprite = obj.spriteRenderer()
    val collider = obj.collider()
    val controller = obj.platformer()
    val collectible = obj.collectible()
    val goal = obj.goal()
    val animatorComp = obj.animator()
    val enemyComp = obj.enemy()
    val hazardComp = obj.hazard()
    val checkpointComp = obj.checkpoint()
    val moverComp = obj.mover()
    val logicComp = obj.logic()

    Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState())) {
        // Identity header.
        Column(Modifier.fillMaxWidth().background(f2d.surfaceRaised).padding(Space.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    when {
                        controller != null -> F2Icon.Touch
                        enemyComp != null -> F2Icon.Bolt
                        hazardComp != null -> F2Icon.Warning
                        checkpointComp != null -> F2Icon.Location
                        moverComp != null -> F2Icon.Restart
                        collectible != null -> F2Icon.Star
                        goal != null -> F2Icon.Location
                        collider?.solid == true -> F2Icon.Box
                        else -> F2Icon.Sprite
                    },
                    f2d.accent,
                    size = 32.dp,
                    iconSize = 16.dp,
                )
                Spacer(Modifier.width(Space.sm))
                Column(Modifier.weight(1f)) {
                    Text(
                        obj.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = f2d.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "Layer ${obj.layer} · ${obj.components.size} component${if (obj.components.size == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = f2d.textTertiary,
                    )
                }
                IconButtonF2(F2Icon.Edit, onClick = { showRename = true }, size = 26.dp, iconSize = 14.dp)
            }
            Spacer(Modifier.height(Space.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SmallAction(F2Icon.ArrowUp, "Forward") { state.edit(SceneEdit.BringForward(obj.id)) }
                SmallAction(F2Icon.ArrowDown, "Back") { state.edit(SceneEdit.SendBackward(obj.id)) }
                SmallAction(if (obj.visible) F2Icon.Eye else F2Icon.EyeOff, if (obj.visible) "Visible" else "Hidden") {
                    state.edit(SceneEdit.SetVisible(obj.id, !obj.visible))
                }
                SmallAction(if (obj.locked) F2Icon.Lock else F2Icon.Unlock, if (obj.locked) "Locked" else "Unlocked") {
                    state.edit(SceneEdit.SetLocked(obj.id, !obj.locked))
                }
                SmallAction(F2Icon.Copy, "Copy") { state.edit(SceneEdit.DuplicateObject(obj.id)) }
                Spacer(Modifier.weight(1f))
                IconButtonF2(F2Icon.Trash, onClick = onDelete, tint = f2d.danger, size = 26.dp, iconSize = 14.dp)
            }
        }
        Divider()

        // --- Transform -----------------------------------------------------
        SectionHeader("Transform", F2Icon.Scale, transformExpanded, { transformExpanded = !transformExpanded })
        Collapsible(transformExpanded) {
            TransformEditor(state, obj)
            Divider()
        }

        // --- Sprite --------------------------------------------------------
        if (sprite != null) {
            SectionHeader("Sprite Renderer", F2Icon.Sprite, spriteExpanded, { spriteExpanded = !spriteExpanded }, accent = Color(0xFF9A8CD6))
            Collapsible(spriteExpanded) {
                SpriteEditor(state, obj, sprite)
                Divider()
            }
        }

        // --- Collider ------------------------------------------------------
        if (collider != null) {
            SectionHeader("Box Collider", F2Icon.Box, colliderExpanded, { colliderExpanded = !colliderExpanded }, accent = Color(0xFFA98263))
            Collapsible(colliderExpanded) {
                PropertyRow("Solid") {
                    Text(
                        if (collider.solid) "Blocks movement" else "Pass-through",
                        style = MaterialTheme.typography.bodySmall,
                        color = f2d.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                    SwitchF2(checked = collider.solid, onCheckedChange = { solid ->
                        state.edit(SceneEdit.AddComponent(obj.id, collider.copy(solid = solid)), recordHistory = false)
                    })
                }
                PropertyRow("Trigger") {
                    Text(
                        collider.trigger ?: "none",
                        style = MaterialTheme.typography.bodySmall,
                        color = f2d.textSecondary,
                        modifier = Modifier.weight(1f),
                    )
                }
                HintText(
                    "Triggers report overlaps without pushing the player. Used by coins and goals.",
                    modifier = Modifier.padding(horizontal = Space.md, vertical = 4.dp),
                )
                Spacer(Modifier.height(6.dp))
                Divider()
            }
        }

        // --- Animation ------------------------------------------------------
        if (animatorComp != null) {
            var animOpen by remember { mutableStateOf(true) }
            SectionHeader("Animator", F2Icon.Play, animOpen, { animOpen = !animOpen }, accent = Color(0xFF6AC7A8))
            Collapsible(animOpen) {
                PropertyRow("Frames") {
                    NumberField(
                        value = animatorComp.frameCount.toFloat(),
                        onValueChange = { v ->
                            state.edit(
                                SceneEdit.AddComponent(obj.id, animatorComp.copy(frameCount = v.toInt().coerceIn(1, 64))),
                                recordHistory = false,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("of ${animatorComp.columns * animatorComp.rows}", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                }
                PropertyRow("Sheet") {
                    NumberField(
                        value = animatorComp.columns.toFloat(),
                        onValueChange = { v ->
                            state.edit(SceneEdit.AddComponent(obj.id, animatorComp.copy(columns = v.toInt().coerceIn(1, 16))), recordHistory = false)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("×", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    Spacer(Modifier.width(4.dp))
                    NumberField(
                        value = animatorComp.rows.toFloat(),
                        onValueChange = { v ->
                            state.edit(SceneEdit.AddComponent(obj.id, animatorComp.copy(rows = v.toInt().coerceIn(1, 16))), recordHistory = false)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                PropertyRow("Speed") {
                    NumberField(
                        value = animatorComp.fps,
                        onValueChange = { v ->
                            state.edit(SceneEdit.AddComponent(obj.id, animatorComp.copy(fps = v.coerceIn(0.5f, 60f))), recordHistory = false)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("fps", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                }
                PropertyRow("Loop") {
                    SwitchF2(checked = animatorComp.loop, onCheckedChange = { on ->
                        state.edit(SceneEdit.AddComponent(obj.id, animatorComp.copy(loop = on)), recordHistory = false)
                    })
                }
                PropertyRow("Ping-pong") {
                    SwitchF2(checked = animatorComp.pingPong, onCheckedChange = { on ->
                        state.edit(SceneEdit.AddComponent(obj.id, animatorComp.copy(pingPong = on)), recordHistory = false)
                    })
                }
                HintText(
                    "Point the Sprite Renderer at a sheet image; the animator picks the cell.",
                    modifier = Modifier.padding(horizontal = Space.md, vertical = 4.dp),
                )
                Spacer(Modifier.height(6.dp))
                Divider()
            }
        }

        // --- Behaviours -----------------------------------------------------
        if (controller != null || collectible != null || goal != null || enemyComp != null ||
            hazardComp != null || checkpointComp != null || moverComp != null || logicComp != null
        ) {
            SectionHeader("Behaviour", F2Icon.Bolt, behaviourExpanded, { behaviourExpanded = !behaviourExpanded }, accent = f2d.warning)
            Collapsible(behaviourExpanded) {
                if (controller != null) {
                    PropertyRow("Move speed") {
                        NumberField(
                            value = controller.moveSpeed,
                            onValueChange = {
                                state.edit(
                                    SceneEdit.AddComponent(obj.id, controller.copy(moveSpeed = it.coerceIn(40f, 2000f))),
                                    recordHistory = false,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("px/s", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    }
                    PropertyRow("Jump power") {
                        NumberField(
                            value = controller.jumpSpeed,
                            onValueChange = {
                                state.edit(
                                    SceneEdit.AddComponent(obj.id, controller.copy(jumpSpeed = it.coerceIn(100f, 3000f))),
                                    recordHistory = false,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("px/s", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    }
                    PropertyRow("Gravity") {
                        NumberField(
                            value = controller.gravityScale,
                            onValueChange = {
                                state.edit(
                                    SceneEdit.AddComponent(obj.id, controller.copy(gravityScale = it.coerceIn(0f, 4f))),
                                    recordHistory = false,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("×", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    }
                    HintText(
                        "Touch controls appear during Play. Releasing Jump early gives a shorter hop.",
                        modifier = Modifier.padding(horizontal = Space.md, vertical = 4.dp),
                    )
                }
                if (collectible != null) {
                    PropertyRow("Points") {
                        NumberField(
                            value = collectible.points.toFloat(),
                            onValueChange = {
                                state.edit(
                                    SceneEdit.AddComponent(obj.id, collectible.copy(points = it.toInt().coerceIn(0, 999))),
                                    recordHistory = false,
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    PropertyRow("Bob") {
                        Text("Float up and down", style = MaterialTheme.typography.bodySmall, color = f2d.textSecondary, modifier = Modifier.weight(1f))
                        SwitchF2(checked = collectible.bob, onCheckedChange = { bob ->
                            state.edit(SceneEdit.AddComponent(obj.id, collectible.copy(bob = bob)), recordHistory = false)
                        })
                    }
                }
                if (goal != null) {
                    PropertyRow("Next scene") {
                        Text(
                            state.project?.sceneById(goal.nextSceneId)?.name ?: "End of game",
                            style = MaterialTheme.typography.bodySmall,
                            color = f2d.accent,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HintText(
                        "Goals can load another scene or finish the run. Pick the target in the scene list menu.",
                        modifier = Modifier.padding(horizontal = Space.md, vertical = 4.dp),
                    )
                }
                if (enemyComp != null) {
                    PropertyRow("Patrol speed") {
                        NumberField(
                            value = enemyComp.speed,
                            onValueChange = { v ->
                                state.edit(SceneEdit.AddComponent(obj.id, enemyComp.copy(speed = v.coerceIn(0f, 1200f))), recordHistory = false)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    PropertyRow("Patrol width") {
                        NumberField(
                            value = enemyComp.patrolWidth,
                            onValueChange = { v ->
                                state.edit(SceneEdit.AddComponent(obj.id, enemyComp.copy(patrolWidth = v.coerceIn(0f, 4000f))), recordHistory = false)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    PropertyRow("Flying") {
                        SwitchF2(checked = enemyComp.flying, onCheckedChange = { on ->
                            state.edit(SceneEdit.AddComponent(obj.id, enemyComp.copy(flying = on)), recordHistory = false)
                        })
                    }
                    PropertyRow("Stompable") {
                        SwitchF2(checked = enemyComp.stompable, onCheckedChange = { on ->
                            state.edit(SceneEdit.AddComponent(obj.id, enemyComp.copy(stompable = on)), recordHistory = false)
                        })
                    }
                    PropertyRow("Damage") {
                        NumberField(
                            value = enemyComp.damage.toFloat(),
                            onValueChange = { v ->
                                state.edit(SceneEdit.AddComponent(obj.id, enemyComp.copy(damage = v.toInt().coerceIn(0, 9))), recordHistory = false)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (hazardComp != null) {
                    PropertyRow("Damage") {
                        NumberField(
                            value = hazardComp.damage.toFloat(),
                            onValueChange = { v ->
                                state.edit(SceneEdit.AddComponent(obj.id, hazardComp.copy(damage = v.toInt().coerceIn(0, 9))), recordHistory = false)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HintText(
                        "Hazards cost a life and respawn the player at the last checkpoint.",
                        modifier = Modifier.padding(horizontal = Space.md, vertical = 4.dp),
                    )
                }
                if (checkpointComp != null) {
                    var label by remember(checkpointComp.label) { mutableStateOf(checkpointComp.label) }
                    PropertyRow("Label") {
                        TextFieldF2(
                            value = label,
                            onValueChange = { value ->
                                label = value
                                state.edit(
                                    SceneEdit.AddComponent(obj.id, checkpointComp.copy(label = value.ifBlank { "Checkpoint" })),
                                    recordHistory = false,
                                )
                            },
                            modifier = Modifier.weight(1f),
                            textStyle = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (moverComp != null) {
                    PropertyRow("Travel X") {
                        NumberField(
                            value = moverComp.dx,
                            onValueChange = { v -> state.edit(SceneEdit.AddComponent(obj.id, moverComp.copy(dx = v)), recordHistory = false) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    PropertyRow("Travel Y") {
                        NumberField(
                            value = moverComp.dy,
                            onValueChange = { v -> state.edit(SceneEdit.AddComponent(obj.id, moverComp.copy(dy = v)), recordHistory = false) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    PropertyRow("Duration") {
                        NumberField(
                            value = moverComp.durationSeconds,
                            onValueChange = { v ->
                                state.edit(SceneEdit.AddComponent(obj.id, moverComp.copy(durationSeconds = v.coerceIn(0.2f, 30f))), recordHistory = false)
                            },
                            decimals = 1,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("s", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    }
                    PropertyRow("Pause") {
                        NumberField(
                            value = moverComp.pauseSeconds,
                            onValueChange = { v ->
                                state.edit(SceneEdit.AddComponent(obj.id, moverComp.copy(pauseSeconds = v.coerceIn(0f, 10f))), recordHistory = false)
                            },
                            decimals = 1,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("s", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Divider()
            }
        }

        if (logicComp != null) {
            var logicOpen by remember { mutableStateOf(true) }
            SectionHeader("Visual logic", F2Icon.Node, logicOpen, { logicOpen = !logicOpen }, accent = Color(0xFF7CC6F0))
            Collapsible(logicOpen) {
                LogicEditor(state, obj)
                Divider()
            }
        }

        Spacer(Modifier.height(Space.sm))
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SecondaryButton(
                "Add component",
                { showAddComponent = true },
                modifier = Modifier.weight(1f),
                icon = F2Icon.Add,
            )
        }
        Spacer(Modifier.height(Space.md))
    }

    if (showAddComponent) {
        AddComponentDialog(state, obj, onDismiss = { showAddComponent = false })
    }
    if (showRename) {
        var name by remember(obj.id) { mutableStateOf(obj.name) }
        F2Dialog(title = "Rename object", onDismiss = { showRename = false }, icon = F2Icon.Edit) {
            TextFieldF2(value = name, onValueChange = { name = it }, label = "Object name")
            Spacer(Modifier.height(Space.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Spacer(Modifier.weight(1f))
                SecondaryButton("Cancel", { showRename = false })
                PrimaryButton("Rename", {
                    state.edit(SceneEdit.RenameObject(obj.id, name))
                    showRename = false
                }, enabled = name.isNotBlank())
            }
        }
    }
}

@Composable
private fun SmallAction(icon: F2Icon, label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(f2d.surfaceSunken)
            .border(1.dp, f2d.panelBorder, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = 11.dp, tint = f2d.textSecondary)
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = f2d.textSecondary)
    }
}

@Composable
private fun TransformEditor(state: EditorState, obj: GameObject) {
    val t = obj.transform
    // Position
    PropertyRow("Position") {
        NumberField(
            value = t.x,
            onValueChange = { x -> state.updateTransform { it.copy(x = x) } },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(4.dp))
        NumberField(
            value = t.y,
            onValueChange = { y -> state.updateTransform { it.copy(y = y) } },
            modifier = Modifier.weight(1f),
        )
    }
    // Rotation
    PropertyRow("Rotation") {
        NumberField(
            value = t.rotation,
            onValueChange = { r -> state.updateTransform { it.copy(rotation = r) } },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(4.dp))
        Text("°", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary, modifier = Modifier.width(12.dp))
    }
    // Scale
    PropertyRow("Scale") {
        NumberField(
            value = t.scaleX,
            onValueChange = { s -> state.updateTransform { it.copy(scaleX = s.coerceAtLeast(0.01f)) } },
            decimals = 2,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(4.dp))
        NumberField(
            value = t.scaleY,
            onValueChange = { s -> state.updateTransform { it.copy(scaleY = s.coerceAtLeast(0.01f)) } },
            decimals = 2,
            modifier = Modifier.weight(1f),
        )
    }
    // Size
    PropertyRow("Size") {
        NumberField(
            value = t.width,
            onValueChange = { w -> state.updateTransform { it.copy(width = w.coerceAtLeast(1f)) } },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(4.dp))
        NumberField(
            value = t.height,
            onValueChange = { h -> state.updateTransform { it.copy(height = h.coerceAtLeast(1f)) } },
            modifier = Modifier.weight(1f),
        )
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SecondaryButton("Center", {
            val scene = state.scene ?: return@SecondaryButton
            state.updateTransform { it.copy(x = scene.width / 2f, y = scene.height / 2f) }
        }, modifier = Modifier.weight(1f))
        SecondaryButton("Reset scale", {
            state.updateTransform { it.copy(scaleX = 1f, scaleY = 1f, rotation = 0f) }
        }, modifier = Modifier.weight(1f))
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun SpriteEditor(state: EditorState, obj: GameObject, sprite: Component.SpriteRenderer) {
    val assets = state.project?.assets ?: emptyList()
    var pickerOpen by remember { mutableStateOf(false) }
    val selectedAsset = assets.firstOrNull { it.id == sprite.assetId }

    PropertyRow("Sprite") {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
                .background(f2d.surfaceSunken)
                .border(1.dp, f2d.panelBorder, RoundedCornerShape(6.dp))
                .clickable { pickerOpen = true }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (selectedAsset == null) F2Icon.Box else F2Icon.Image,
                size = 12.dp,
                tint = if (selectedAsset == null) f2d.textTertiary else f2d.accent,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                selectedAsset?.name ?: "Colored rectangle",
                style = MaterialTheme.typography.bodySmall,
                color = if (selectedAsset == null) f2d.textTertiary else f2d.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(F2Icon.ChevronDown, size = 12.dp, tint = f2d.textTertiary)
        }
    }
    PropertyRow("Color") {
        var hex by remember(sprite.color) { mutableStateOf(sprite.color) }
        TextFieldF2(
            value = hex,
            onValueChange = {
                hex = it
                if (com.first2d.core.model.F2Color.parse(it) != null) {
                    state.edit(SceneEdit.AddComponent(obj.id, sprite.copy(color = it)), recordHistory = false)
                }
            },
            modifier = Modifier.weight(1f),
            prefix = null,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = com.first2d.editor.design.First2DFonts.mono),
        )
        Spacer(Modifier.width(6.dp))
        Box(
            Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(com.first2d.core.model.F2Color.parseOr(sprite.color, com.first2d.core.model.F2Color.editorOrange).let { Color(it.toArgbInt()) }),
        )
    }
    PropertyRow("Opacity") {
        NumberField(
            value = sprite.alpha * 100f,
            onValueChange = { a ->
                state.edit(
                    SceneEdit.AddComponent(obj.id, sprite.copy(alpha = (a / 100f).coerceIn(0f, 1f))),
                    recordHistory = false,
                )
            },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(4.dp))
        Text("%", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
    }
    PropertyRow("Flip") {
        com.first2d.editor.design.ToggleChip("Horizontal", sprite.flipX, {
            state.edit(SceneEdit.AddComponent(obj.id, sprite.copy(flipX = !sprite.flipX)), recordHistory = false)
        })
        Spacer(Modifier.width(6.dp))
        com.first2d.editor.design.ToggleChip("Vertical", sprite.flipY, {
            state.edit(SceneEdit.AddComponent(obj.id, sprite.copy(flipY = !sprite.flipY)), recordHistory = false)
        })
    }
    PropertyRow("Tile") {
        Text(
            "Repeat texture across the box",
            style = MaterialTheme.typography.labelSmall,
            color = f2d.textTertiary,
            modifier = Modifier.weight(1f),
        )
        SwitchF2(checked = sprite.tile, onCheckedChange = { t ->
            state.edit(SceneEdit.AddComponent(obj.id, sprite.copy(tile = t)), recordHistory = false)
        })
    }
    if (selectedAsset != null) {
        HintText(
            "Size ${selectedAsset.width}×${selectedAsset.height}px · ${if (selectedAsset.isBuiltin) "built-in" else "imported"}",
            modifier = Modifier.padding(horizontal = Space.md, vertical = 4.dp),
        )
    }
    Spacer(Modifier.height(6.dp))

    if (pickerOpen) {
        F2Dialog(title = "Choose sprite", onDismiss = { pickerOpen = false }, icon = F2Icon.Image) {
            Column(Modifier.fillMaxWidth().height(280.dp).verticalScroll(rememberScrollState())) {
                MenuRow("Colored rectangle (no texture)", F2Icon.Box, {
                    state.edit(SceneEdit.AddComponent(obj.id, sprite.copy(assetId = null)))
                    pickerOpen = false
                }, selected = sprite.assetId == null)
                for (asset in assets.filter { it.kind == com.first2d.core.model.AssetKind.IMAGE }) {
                    MenuRow(
                        asset.name,
                        if (asset.isBuiltin) F2Icon.Sparkle else F2Icon.Image,
                        {
                            state.edit(SceneEdit.AddComponent(obj.id, sprite.copy(assetId = asset.id)))
                            pickerOpen = false
                        },
                        selected = sprite.assetId == asset.id,
                        subtitle = if (asset.isBuiltin) "Built-in" else "${asset.width}×${asset.height}",
                    )
                }
            }
        }
    }
}

@Composable
private fun AddComponentDialog(state: EditorState, obj: GameObject, onDismiss: () -> Unit) {
    F2Dialog(title = "Add component", onDismiss = onDismiss, icon = F2Icon.Add) {
        val hasSprite = obj.spriteRenderer() != null
        val hasCollider = obj.collider() != null
        val hasController = obj.platformer() != null
        val hasCollectible = obj.collectible() != null
        val hasGoal = obj.goal() != null
        Column(Modifier.fillMaxWidth().height(240.dp).verticalScroll(rememberScrollState())) {
            MenuRow(
                "Sprite Renderer",
                F2Icon.Sprite,
                {
                    state.edit(SceneEdit.AddComponent(obj.id, Component.SpriteRenderer()))
                    onDismiss()
                },
                enabled = !hasSprite,
                subtitle = "Draws an image or colored box",
            )
            MenuRow(
                "Box Collider",
                F2Icon.Box,
                {
                    state.edit(SceneEdit.AddComponent(obj.id, Component.BoxCollider()))
                    onDismiss()
                },
                enabled = !hasCollider,
                subtitle = "Solid walls, floors and platforms",
            )
            MenuRow(
                "Platformer Controller",
                F2Icon.Touch,
                {
                    state.edit(SceneEdit.AddComponent(obj.id, Component.PlatformerController()))
                    onDismiss()
                },
                enabled = !hasController,
                subtitle = "Makes this object the player",
            )
            MenuRow(
                "Collectible",
                F2Icon.Star,
                {
                    state.edit(SceneEdit.AddComponent(obj.id, Component.Collectible()))
                    if (!hasCollider) {
                        state.edit(SceneEdit.AddComponent(obj.id, Component.BoxCollider(solid = false, trigger = "coin")))
                    }
                    onDismiss()
                },
                enabled = !hasCollectible,
                subtitle = "Pickup that adds score",
            )
            MenuRow(
                "Goal",
                F2Icon.Location,
                {
                    state.edit(SceneEdit.AddComponent(obj.id, Component.Goal()))
                    if (!hasCollider) {
                        state.edit(SceneEdit.AddComponent(obj.id, Component.BoxCollider(solid = false, trigger = "goal")))
                    }
                    onDismiss()
                },
                enabled = !hasGoal,
                subtitle = "Ends the level or loads the next scene",
            )
            MenuRow(
                "Animator",
                F2Icon.Play,
                {
                    state.edit(SceneEdit.AddComponent(obj.id, Component.Animator()))
                    onDismiss()
                },
                enabled = obj.animator() == null,
                subtitle = "Sprite-sheet animation",
            )
            MenuRow(
                "Enemy",
                F2Icon.Bolt,
                {
                    state.edit(SceneEdit.AddComponent(obj.id, Component.Enemy()))
                    if (obj.collider() == null) {
                        state.edit(SceneEdit.AddComponent(obj.id, Component.BoxCollider(solid = false, trigger = "enemy")))
                    }
                    onDismiss()
                },
                enabled = obj.enemy() == null,
                subtitle = "Walker or flyer that hurts on contact",
            )
            MenuRow(
                "Hazard",
                F2Icon.Warning,
                {
                    state.edit(SceneEdit.AddComponent(obj.id, Component.Hazard()))
                    if (obj.collider() == null) {
                        state.edit(SceneEdit.AddComponent(obj.id, Component.BoxCollider(solid = false, trigger = "hazard")))
                    }
                    onDismiss()
                },
                enabled = obj.hazard() == null,
                subtitle = "Spikes, lava, saws — costs a life",
            )
            MenuRow(
                "Checkpoint",
                F2Icon.Location,
                {
                    state.edit(SceneEdit.AddComponent(obj.id, Component.Checkpoint()))
                    if (obj.collider() == null) {
                        state.edit(SceneEdit.AddComponent(obj.id, Component.BoxCollider(solid = false, trigger = "checkpoint")))
                    }
                    onDismiss()
                },
                enabled = obj.checkpoint() == null,
                subtitle = "Sets where the player respawns",
            )
            MenuRow(
                "Mover",
                F2Icon.Restart,
                {
                    state.edit(SceneEdit.AddComponent(obj.id, Component.Mover()))
                    onDismiss()
                },
                enabled = obj.mover() == null,
                subtitle = "Moving platform / lift",
            )
            MenuRow(
                "Visual logic",
                F2Icon.Node,
                {
                    state.edit(SceneEdit.AddComponent(obj.id, Component.Logic(listOf(Component.LogicRule()))))
                    state.info("Add a rule: when X happens, enable/disable another object")
                    onDismiss()
                },
                enabled = obj.logic() == null,
                subtitle = "Event rules without code",
            )
        }
    }
}
