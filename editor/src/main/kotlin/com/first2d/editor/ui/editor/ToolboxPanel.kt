package com.first2d.editor.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.first2d.core.editor.AlignEdge
import com.first2d.core.editor.ObjectTemplate
import com.first2d.editor.design.ConsoleLevel
import com.first2d.editor.design.Divider
import com.first2d.editor.design.F2Dialog
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.HintText
import com.first2d.editor.design.Icon
import com.first2d.editor.design.IconTile
import com.first2d.editor.design.MenuRow
import com.first2d.editor.design.NumberField
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.PropertyRow
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.Space
import com.first2d.editor.design.TextFieldF2
import com.first2d.editor.design.ToggleChip
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState
import com.first2d.editor.state.Tool
import com.first2d.core.model.Vec2

/**
 * The toolbox: everything that acts on *several* objects at once.
 *
 * Kept separate from the inspector on purpose. The inspector edits the single
 * selected object; the toolbox edits the selection as a group (align,
 * distribute, duplicate, delete) and generates runs of objects (tile rows,
 * enemy lines, staircase builders). It is also where viewport-wide helpers
 * (multi-select, lighting preview, fit) live.
 */
@Composable
fun ToolboxPanel(
    state: EditorState,
    modifier: Modifier = Modifier,
    onClose: () -> Unit,
    viewportView: SceneViewportView? = null,
) {
    var showGenerator by remember { mutableStateOf(false) }
    var generatorTemplate by remember { mutableStateOf(ObjectTemplate.Coin) }
    val count = state.selectionCount

    Column(modifier.background(f2d.surface)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(38.dp).background(f2d.toolbar).padding(horizontal = Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(F2Icon.Bolt, size = 13.dp, tint = f2d.accent)
            Spacer(Modifier.width(6.dp))
            com.first2d.editor.design.PanelTitle("Toolbox")
            Spacer(Modifier.weight(1f))
            com.first2d.editor.design.IconButtonF2(F2Icon.Close, onClick = onClose, size = 24.dp, iconSize = 13.dp)
        }
        Divider()

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // ---- Selection state --------------------------------------------
            Column(Modifier.fillMaxWidth().padding(Space.md)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        if (count > 1) F2Icon.Layers else F2Icon.Cursor,
                        if (count > 1) f2d.accent else f2d.textSecondary,
                        size = 30.dp,
                        iconSize = 15.dp,
                    )
                    Spacer(Modifier.width(Space.sm))
                    Column(Modifier.weight(1f)) {
                        Text(
                            when {
                                count == 0 -> "Nothing selected"
                                count == 1 -> "1 object selected"
                                else -> "$count objects selected"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = f2d.textPrimary,
                        )
                        Text(
                            if (count > 1) "Tools below act on the whole selection" else "Multi-select lets you grab several at once",
                            style = MaterialTheme.typography.labelSmall,
                            color = f2d.textTertiary,
                        )
                    }
                }
                Spacer(Modifier.height(Space.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleChip("Multi-select", state.tool == Tool.Multi, icon = F2Icon.Cursor, onClick = {
                        state.tool = if (state.tool == Tool.Multi) Tool.Select else Tool.Multi
                        if (state.tool == Tool.Multi) state.info("Tap objects to add or remove them from the selection")
                    })
                    ToggleChip("Lighting", state.showLighting, icon = F2Icon.Sparkle, onClick = {
                        state.showLighting = !state.showLighting
                    })
                }
            }
            Divider()

            // ---- Align ------------------------------------------------------
            ToolSection("Align") {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    AlignButton("Left", F2Icon.ArrowLeft, count) { state.alignSelection(AlignEdge.Left) }
                    AlignButton("Center", F2Icon.Layers, count) { state.alignSelection(AlignEdge.CenterX) }
                    AlignButton("Right", F2Icon.ArrowRight, count) { state.alignSelection(AlignEdge.Right) }
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    AlignButton("Top", F2Icon.ArrowUp, count) { state.alignSelection(AlignEdge.Top) }
                    AlignButton("Middle", F2Icon.Layers, count) { state.alignSelection(AlignEdge.CenterY) }
                    AlignButton("Bottom", F2Icon.ArrowDown, count) { state.alignSelection(AlignEdge.Bottom) }
                }
            }

            // ---- Distribute / group ops -------------------------------------
            ToolSection("Arrange") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    SecondaryButton(
                        "Spread X",
                        { state.distributeSelection(horizontal = true) },
                        modifier = Modifier.weight(1f),
                        enabled = count >= 3,
                        icon = F2Icon.ArrowRight,
                    )
                    SecondaryButton(
                        "Spread Y",
                        { state.distributeSelection(horizontal = false) },
                        modifier = Modifier.weight(1f),
                        enabled = count >= 3,
                        icon = F2Icon.ArrowDown,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    SecondaryButton(
                        "Duplicate",
                        { state.duplicateSelection() },
                        modifier = Modifier.weight(1f),
                        enabled = count > 0,
                        icon = F2Icon.Copy,
                    )
                    SecondaryButton(
                        "Delete",
                        { state.deleteSelection() },
                        modifier = Modifier.weight(1f),
                        enabled = count > 0,
                        icon = F2Icon.Trash,
                    )
                }
            }

            // ---- Generators ---------------------------------------------------
            ToolSection("Generators") {
                HintText("Drop a grid of objects in one click — coin runs, enemy lines, block walls.")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Columns", style = MaterialTheme.typography.labelSmall, color = f2d.textSecondary)
                    NumberField(
                        value = state.generatorColumns.toFloat(),
                        onValueChange = { state.generatorColumns = it.toInt().coerceIn(1, 32) },
                        modifier = Modifier.width(64.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Rows", style = MaterialTheme.typography.labelSmall, color = f2d.textSecondary)
                    NumberField(
                        value = state.generatorRows.toFloat(),
                        onValueChange = { state.generatorRows = it.toInt().coerceIn(1, 32) },
                        modifier = Modifier.width(64.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Gap X", style = MaterialTheme.typography.labelSmall, color = f2d.textSecondary)
                    NumberField(
                        value = state.generatorSpacingX,
                        onValueChange = { state.generatorSpacingX = it.coerceIn(16f, 2048f) },
                        modifier = Modifier.width(64.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Gap Y", style = MaterialTheme.typography.labelSmall, color = f2d.textSecondary)
                    NumberField(
                        value = state.generatorSpacingY,
                        onValueChange = { state.generatorSpacingY = it.coerceIn(16f, 2048f) },
                        modifier = Modifier.width(64.dp),
                    )
                }
                Spacer(Modifier.height(8.dp))
                PrimaryButton(
                    "Generate grid",
                    { showGenerator = true },
                    modifier = Modifier.fillMaxWidth(),
                    icon = F2Icon.Add,
                )
            }

            // ---- Validation ---------------------------------------------------
            ToolSection("Validate") {
                HintText("Check the open scene for missing players, buried goals, unreachable coins and broken logic.")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    PrimaryButton(
                        "Check scene",
                        { state.validateCurrentScene() },
                        modifier = Modifier.weight(1f),
                        icon = F2Icon.Check,
                    )
                    SecondaryButton(
                        "Whole project",
                        { state.validateProject() },
                        modifier = Modifier.weight(1f),
                        icon = F2Icon.Layers,
                    )
                }
                state.lastValidation?.let { report ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${report.sceneName}: ${report.summary}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (report.passed) f2d.success else f2d.danger,
                    )
                    for (issue in report.issues.take(4)) {
                        Text(
                            "• ${issue.message}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (issue.severity == com.first2d.core.editor.LevelValidator.Severity.Error) f2d.danger else f2d.textTertiary,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }

            // ---- Tile brush ---------------------------------------------------
            ToolSection("Tile brush") {
                HintText("Pick a brush, then drag on the canvas to paint a block of tiles — floors, walls, platforms.")
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    TileBrushChip(state, ObjectTemplate.Platform, "Grass")
                    TileBrushChip(state, ObjectTemplate.Crate, "Blocks")
                    TileBrushChip(state, ObjectTemplate.Spike, "Spikes")
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    TileBrushChip(state, ObjectTemplate.Enemy, "Walkers")
                    TileBrushChip(state, ObjectTemplate.Coin, "Coins")
                    TileBrushChip(state, ObjectTemplate.Trigger, "Zones")
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Cell", style = MaterialTheme.typography.labelSmall, color = f2d.textSecondary)
                    NumberField(
                        value = state.tileCellSize,
                        onValueChange = { state.tileCellSize = it.coerceIn(16f, 512f) },
                        modifier = Modifier.width(64.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    ToggleChip("Erase", state.tileErase, icon = F2Icon.Trash, onClick = {
                        state.tileErase = !state.tileErase
                    })
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    if (state.tool == Tool.Tile) "Tile brush is active" else "Activate tile brush",
                    {
                        state.tool = if (state.tool == Tool.Tile) Tool.Select else Tool.Tile
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = F2Icon.Grid,
                )
            }

            // ---- Camera -------------------------------------------------------
            ToolSection("Camera") {
                val camera = state.scene?.camera
                if (camera != null) {
                    PropertyRow("Follow player") {
                        com.first2d.editor.design.SwitchF2(
                            checked = camera.followPlayer,
                            onCheckedChange = { follow -> state.updateCamera { it.copy(followPlayer = follow) } },
                        )
                    }
                    PropertyRow("Look ahead") {
                        NumberField(
                            value = camera.lookAheadX,
                            onValueChange = { v -> state.updateCamera { it.copy(lookAheadX = v.coerceIn(-800f, 800f)) } },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("px", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    }
                    PropertyRow("Deadzone") {
                        NumberField(
                            value = camera.deadzoneX,
                            onValueChange = { v -> state.updateCamera { it.copy(deadzoneX = v.coerceIn(0f, 900f)) } },
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("px", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    }
                    PropertyRow("Smoothing") {
                        NumberField(
                            value = camera.smoothTime,
                            onValueChange = { v -> state.updateCamera { it.copy(smoothTime = v.coerceIn(0f, 1.5f)) } },
                            decimals = 2,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("s", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    }
                    PropertyRow("Zoom") {
                        NumberField(
                            value = camera.zoom,
                            onValueChange = { v -> state.updateCamera { it.copy(zoom = v.coerceIn(0.2f, 4f)) } },
                            decimals = 2,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    HintText("Open a scene to edit its camera.")
                }
            }

            // ---- Scene-wide ---------------------------------------------------
            ToolSection("Scene") {
                val scene0 = state.scene
                val camera = scene0?.camera
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    SecondaryButton(
                        "Fit level",
                        { state.fitScene() },
                        modifier = Modifier.weight(1f),
                        icon = F2Icon.Fit,
                    )
                    SecondaryButton(
                        "Center view",
                        {
                            if (scene0 != null) {
                                viewportView?.focusOn(
                                    com.first2d.core.model.Vec2(scene0.width / 2f, scene0.height / 2f),
                                )
                            }
                            state.fitScene()
                        },
                        modifier = Modifier.weight(1f),
                        icon = F2Icon.Camera,
                    )
                }
                if (scene0 == null) {
                    // nothing to fit
                } else if (camera != null && camera.deadzoneX > 0f) {
                    Spacer(Modifier.height(4.dp))
                    HintText("Deadzone ${camera.deadzoneX.toInt()} px keeps the camera still during small steps.")
                }
            }
            Spacer(Modifier.height(Space.md))
        }
    }

    if (showGenerator) {
        GeneratorDialog(
            state = state,
            template = generatorTemplate,
            onTemplate = { generatorTemplate = it },
            onDismiss = { showGenerator = false },
            onGenerate = { point ->
                state.generateGrid(generatorTemplate, point)
                showGenerator = false
            },
        )
    }
}

@Composable
private fun ToolSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = 8.dp)) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = f2d.textTertiary,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        content()
    }
    Divider()
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.AlignButton(
    label: String,
    icon: F2Icon,
    count: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(6.dp))
            .background(if (count >= 2) f2d.surfaceSunken else f2d.surfaceSunken.copy(alpha = 0.4f))
            .border(1.dp, f2d.panelBorder, RoundedCornerShape(6.dp))
            .clickable(enabled = count >= 2, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(icon, size = 11.dp, tint = if (count >= 2) f2d.textSecondary else f2d.textTertiary)
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (count >= 2) f2d.textSecondary else f2d.textTertiary)
    }
}

/**
 * Generator configuration: choose what to stamp, where, and how many. The
 * origin is the last tapped world point so the grid lands where the designer
 * was looking instead of at a fixed corner.
 */
@Composable
private fun GeneratorDialog(
    state: EditorState,
    template: ObjectTemplate,
    onTemplate: (ObjectTemplate) -> Unit,
    onDismiss: () -> Unit,
    onGenerate: (Vec2) -> Unit,
) {
    val scene = state.scene
    var originX by remember { mutableStateOf(state.pendingInsertPoint?.x ?: (scene?.width ?: 1920).toFloat() / 2f) }
    var originY by remember { mutableStateOf(state.pendingInsertPoint?.y ?: 360f) }
    var templateMenu by remember { mutableStateOf(false) }

    F2Dialog(title = "Generate grid", onDismiss = onDismiss, icon = F2Icon.Add) {
        Column(Modifier.width(400.dp).heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
            MenuRow(
                template.displayName,
                F2Icon.Box,
                { templateMenu = true },
                subtitle = template.hint,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Origin X", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    NumberField(value = originX, onValueChange = { originX = it }, modifier = Modifier.fillMaxWidth())
                }
                Column(Modifier.weight(1f)) {
                    Text("Origin Y", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    NumberField(value = originY, onValueChange = { originY = it }, modifier = Modifier.fillMaxWidth())
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Columns", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    NumberField(
                        value = state.generatorColumns.toFloat(),
                        onValueChange = { state.generatorColumns = it.toInt().coerceIn(1, 32) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("Rows", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    NumberField(
                        value = state.generatorRows.toFloat(),
                        onValueChange = { state.generatorRows = it.toInt().coerceIn(1, 32) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("Gap X", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    NumberField(
                        value = state.generatorSpacingX,
                        onValueChange = { state.generatorSpacingX = it.coerceIn(16f, 2048f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("Gap Y", style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
                    NumberField(
                        value = state.generatorSpacingY,
                        onValueChange = { state.generatorSpacingY = it.coerceIn(16f, 2048f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(Space.md))
            Text(
                "${state.generatorColumns * state.generatorRows} objects will be created",
                style = MaterialTheme.typography.labelSmall,
                color = f2d.accent,
            )
        }
        Spacer(Modifier.height(Space.lg))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            Spacer(Modifier.weight(1f))
            SecondaryButton("Cancel", onDismiss)
            PrimaryButton("Generate", { onGenerate(Vec2(originX, originY)) }, icon = F2Icon.Check)
        }
    }

    if (templateMenu) {
        F2Dialog(title = "Object type", onDismiss = { templateMenu = false }, icon = F2Icon.Box) {
            Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                for (option in ObjectTemplate.entries) {
                    MenuRow(
                        option.displayName,
                        F2Icon.Box,
                        {
                            onTemplate(option)
                            templateMenu = false
                        },
                        subtitle = option.hint,
                        selected = option == template,
                    )
                }
            }
        }
    }
}

/** One selectable tile brush preset. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.TileBrushChip(
    state: EditorState,
    template: ObjectTemplate,
    label: String,
) {
    ToggleChip(
        label,
        state.tileTemplate == template,
        icon = F2Icon.Box,
        onClick = {
            state.tileTemplate = template
            state.tool = Tool.Tile
        },
    )
}
