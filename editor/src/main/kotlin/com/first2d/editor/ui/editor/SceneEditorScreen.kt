package com.first2d.editor.ui.editor

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.first2d.core.editor.ObjectTemplate
import com.first2d.core.editor.SceneEdit
import com.first2d.core.model.Vec2
import com.first2d.core.play.PlaySession
import com.first2d.core.play.PlayerInput
import com.first2d.editor.design.ConsoleLine
import com.first2d.editor.design.ConsoleLevel
import com.first2d.editor.design.color
import com.first2d.editor.design.Divider
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.Icon
import com.first2d.editor.design.IconButtonF2
import com.first2d.editor.design.PanelTitle
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.Space
import com.first2d.editor.design.StatusPill
import com.first2d.editor.design.TextFieldF2
import com.first2d.editor.design.ToggleChip
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState
import com.first2d.editor.state.Tool
import com.first2d.editor.ui.screens.BrandMark
import java.io.File

/**
 * The scene editor: a desktop-engine layout adapted to a phone in landscape.
 *
 * ```
 *  ┌──────────────────── toolbar (file / undo / tools / play) ───────────────┐
 *  │ hierarchy   │            viewport               │      inspector       │
 *  │  + scenes   │  (custom AndroidView renderer)    │  transform/components│
 *  ├─────────────┴───────────────────────────────────┴──────────────────────┤
 *  │ assets strip                                │ console                  │
 *  └─────────────────────────────────────────────────────────────────────────┘
 * ```
 *
 * On narrow screens the side panels collapse to icons and slide over the
 * viewport, so the same layout works on a 5" phone and a tablet.
 */
@Composable
fun SceneEditorScreen(
    state: EditorState,
    onBack: () -> Unit,
    onOpenBuild: () -> Unit,
    onOpenAssets: () -> Unit,
    onImportAsset: () -> Unit,
) {
    val project = state.project
    val scene = state.scene
    if (project == null || scene == null) {
        Column(Modifier.fillMaxSize().padding(Space.xl)) {
            Text("No project open", style = androidx.compose.material3.MaterialTheme.typography.headlineMedium, color = f2d.textPrimary)
            state.openError?.let { Text(it, color = f2d.danger) }
            Spacer(Modifier.height(Space.md))
            PrimaryButton("Open dashboard", onBack, icon = F2Icon.Folder)
        }
        return
    }

    var leftOpen by remember { mutableStateOf(true) }
    var rightOpen by remember { mutableStateOf(true) }
    var showTemplates by remember { mutableStateOf(false) }
    var toolboxOpen by remember { mutableStateOf(false) }
    var sizePx by remember { mutableStateOf(IntSize.Zero) }
    var viewportRef by remember { mutableStateOf<SceneViewportView?>(null) }
    // Panels dock side-by-side on tablets and float over the viewport on
    // phones, measured in dp so density does not change the breakpoint.
    val density = androidx.compose.ui.platform.LocalDensity.current
    val widthDp = with(density) { sizePx.width.toDp() }
    val wideLayout = widthDp > 820.dp

    // Play state is derived from the session so the HUD can react.
    val session = state.playSession

    val callbacks = remember(state) {
        object : ViewportCallbacks {
            override fun onSelect(objectId: String?) = state.select(objectId)

            override fun onToggleSelect(objectId: String) = state.toggleMultiSelect(objectId)

            override fun onMoveSelection(dxWorld: Float, dyWorld: Float, start: Boolean, end: Boolean) {
                if (start) state.beginGesture()
                if (dxWorld != 0f || dyWorld != 0f) {
                    val current = state.scene ?: return
                    state.gestureEdit(SceneEdit.MoveMany(state.selectionIds, dxWorld, dyWorld))
                    if (current.id == state.scene?.id) Unit
                }
                if (end) state.endGesture(changed = true)
            }
            override fun onMoveObject(objectId: String, dxWorld: Float, dyWorld: Float, start: Boolean, end: Boolean) {
                if (start) state.beginGesture()
                if (dxWorld != 0f || dyWorld != 0f) {
                    state.gestureEdit(SceneEdit.MoveObject(objectId, dxWorld, dyWorld))
                }
                if (end) state.endGesture(changed = true)
            }

            override fun onPaintTiles(
                bounds: com.first2d.core.model.Rect2,
                cellSize: Float,
                erase: Boolean,
            ) = state.paintTiles(bounds)

            override fun onCameraChanged(camera: Vec2, zoom: Float) = state.setCamera(camera, zoom)

            override fun onTapEmpty(world: Vec2) {
                if (state.tool == Tool.Add) {
                    state.addObjectAt(state.pendingTemplate, world)
                } else {
                    state.select(null)
                }
            }

            override fun onViewportResized(width: Float, height: Float) {
                state.viewportWidth = width
                state.viewportHeight = height
            }

            override fun onPlayFrame(deltaSeconds: Float, input: PlayerInput) {
                state.playInput = input
                state.tickPlay(deltaSeconds)
            }

            override fun onPlayFinished() { /* session already logged completion */ }
            override fun onZoomChanged(zoom: Float) { state.zoom = zoom.coerceIn(0.08f, 6f) }
        }
    }

    Column(Modifier.fillMaxSize().background(f2d.canvas)) {
        // ----------------------------------------------------------------
        // Top toolbar
        // ----------------------------------------------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(f2d.toolbar)
                .padding(horizontal = Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButtonF2(F2Icon.Back, onClick = onBack, contentDescription = "Projects")
            Spacer(Modifier.width(2.dp))
            BrandMark(26.dp)
            Spacer(Modifier.width(Space.sm))
            Column(Modifier.width(170.dp)) {
                Text(
                    project.name,
                    style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                    color = f2d.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    saveLabel(state),
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = if (state.isDirty) f2d.warning else f2d.textTertiary,
                    maxLines = 1,
                )
            }
            ToolbarDivider()
            IconButtonF2(F2Icon.Folder, onClick = onBack, contentDescription = "Projects")
            IconButtonF2(F2Icon.Save, onClick = { state.saveNow() }, contentDescription = "Save")
            ToolbarDivider()
            IconButtonF2(F2Icon.Undo, onClick = { state.undo() }, contentDescription = "Undo", enabled = state.canUndo)
            IconButtonF2(F2Icon.Redo, onClick = { state.redo() }, contentDescription = "Redo", enabled = state.canRedo)
            ToolbarDivider()
            IconButtonF2(
                F2Icon.Cursor, onClick = { state.tool = Tool.Select },
                contentDescription = "Select tool", active = state.tool == Tool.Select,
            )
            IconButtonF2(
                F2Icon.Hand, onClick = { state.tool = Tool.Pan },
                contentDescription = "Pan tool", active = state.tool == Tool.Pan,
            )
            IconButtonF2(
                F2Icon.Cursor, onClick = { state.tool = Tool.Multi },
                contentDescription = "Multi-select", active = state.tool == Tool.Multi,
            )
            IconButtonF2(
                F2Icon.Add, onClick = {
                    showTemplates = !showTemplates
                    state.tool = Tool.Add
                },
                contentDescription = "Add object", active = state.tool == Tool.Add,
            )
            IconButtonF2(
                F2Icon.Grid, onClick = {
                    state.tool = if (state.tool == Tool.Tile) Tool.Select else Tool.Tile
                    state.toolboxOpenHint()
                },
                contentDescription = "Tile brush", active = state.tool == Tool.Tile,
            )
            IconButtonF2(
                F2Icon.Bolt, onClick = {
                    toolboxOpen = !toolboxOpen
                    if (toolboxOpen) rightOpen = false
                },
                contentDescription = "Toolbox", active = toolboxOpen,
            )
            ToolbarDivider()
            IconButtonF2(F2Icon.Grid, onClick = { state.gridVisible = !state.gridVisible }, active = state.gridVisible, contentDescription = "Grid")
            IconButtonF2(F2Icon.Snap, onClick = { state.snapEnabled = !state.snapEnabled }, active = state.snapEnabled, contentDescription = "Snap")
            IconButtonF2(F2Icon.Layers, onClick = { state.showColliders = !state.showColliders }, active = state.showColliders, contentDescription = "Colliders")
            IconButtonF2(
                F2Icon.Layers, onClick = { leftOpen = !leftOpen }, contentDescription = "Hierarchy",
                active = leftOpen,
            )
            IconButtonF2(
                F2Icon.Settings, onClick = { rightOpen = !rightOpen }, contentDescription = "Inspector",
                active = rightOpen,
            )
            IconButtonF2(
                F2Icon.Code, onClick = { state.consoleVisible = !state.consoleVisible }, contentDescription = "Console",
                active = state.consoleVisible,
            )
            Spacer(Modifier.weight(1f))

            // Play controls
            if (session == null) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(f2d.success.copy(alpha = 0.14f))
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButtonF2(
                        F2Icon.Play, onClick = { state.startPlay() }, size = 34.dp, iconSize = 18.dp,
                        contentDescription = "Play", tint = f2d.success,
                    )
                    Text(
                        "Play",
                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                        color = f2d.success,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(f2d.accent.copy(alpha = 0.14f))
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButtonF2(
                        if (session.state == PlaySession.State.PAUSED) F2Icon.Play else F2Icon.Pause,
                        onClick = {
                            if (session.state == PlaySession.State.PAUSED) state.resumePlay() else state.pausePlay()
                        },
                        contentDescription = "Pause", active = true, size = 32.dp,
                    )
                    IconButtonF2(F2Icon.Restart, onClick = { state.restartPlay() }, contentDescription = "Restart", size = 32.dp)
                    IconButtonF2(F2Icon.Stop, onClick = { state.stopPlay() }, contentDescription = "Stop", size = 32.dp, danger = true)
                    Text(
                        String.format("%.1fs", state.playTime),
                        style = androidx.compose.material3.MaterialTheme.typography.labelMedium.copy(fontFamily = com.first2d.editor.design.First2DFonts.mono),
                        color = f2d.textSecondary,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
            ToolbarDivider()
            IconButtonF2(F2Icon.Image, onClick = onOpenAssets, contentDescription = "Assets")
            IconButtonF2(F2Icon.Export, onClick = onOpenBuild, contentDescription = "Build")
            IconButtonF2(F2Icon.Settings, onClick = { state.go(EditorState.Screen.Settings) }, contentDescription = "Settings")
        }
        Divider()

        // ----------------------------------------------------------------
        // Main working area
        // ----------------------------------------------------------------
        Row(Modifier.weight(1f).fillMaxWidth()) {
            AnimatedVisibility(visible = leftOpen && wideLayout) {
                HierarchyPanel(
                    state = state,
                    modifier = Modifier.width(216.dp).fillMaxHeight(),
                )
            }
            Box(Modifier.weight(1f).fillMaxHeight().clipToBounds()) {
                // Viewport + bottom dock.
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        AndroidView(
                            factory = { context ->
                                SceneViewportView(context, callbacks) { asset ->
                                    locateFile(state, asset)
                                }.also { v ->
                                    viewportRef = v
                                    v.syncCamera(state.camera, state.zoom)
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .onSizeChanged { sizePx = it },
                            update = { v ->
                                v.snapshot = ViewportSnapshot(
                                    scene = state.scene,
                                    assets = project.assets,
                                    selectionId = state.selectedObjectId,
                                    showGrid = state.gridVisible,
                                    gridSize = state.gridSize,
                                    showColliders = state.showColliders,
                                    tool = state.tool,
                                    playing = state.playSession != null,
                                    extraSelectionIds = state.multiSelection.toList(),
                                    showLighting = state.showLighting,
                                    tileCellSize = state.tileCellSize,
                                    tileErase = state.tileErase,
                                )
                                v.syncCamera(state.camera, state.zoom)
                                if (v.playSession !== state.playSession) {
                                    v.playSession = state.playSession
                                }
                                v.playDebug = state.playDebug
                                v.inputProvider = { state.playInput }
                            },
                        )

                        // Floating viewport chrome (backdrop of the canvas).
                        ViewportOverlay(
                            state = state,
                            templateMenuVisible = showTemplates,
                            onTemplateSelected = { template ->
                                state.pendingTemplate = template
                                state.tool = Tool.Add
                                showTemplates = false
                                state.info("Tap the scene to place a ${template.displayName}")
                            },
                            onCamera = { camera, zoom ->
                                viewportRef?.focusOn(camera, zoom)
                                state.setCamera(camera, zoom)
                            },
                            onFit = {
                                state.fitScene()
                                viewportRef?.focusOn(state.camera, state.zoom)
                            },
                        )

                        // Play HUD
                        state.playSession?.let { s ->
                            PlayHud(
                                state = state,
                                session = s,
                                onPauseToggle = {
                                    if (s.state == PlaySession.State.PAUSED) state.resumePlay() else state.pausePlay()
                                },
                                onRestart = { state.restartPlay() },
                                onStop = { state.stopPlay() },
                            )
                        }

                        if (!wideLayout && toolboxOpen) {
                            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight()) {
                                ToolboxPanel(
                                    state = state,
                                    modifier = Modifier
                                        .width(248.dp)
                                        .fillMaxHeight()
                                        .background(f2d.surface)
                                        .border(1.dp, f2d.panelBorder),
                                    onClose = { toolboxOpen = false },
                                    viewportView = viewportRef,
                                )
                            }
                        }
                        // Inspector overlay on narrow screens.
                        if (!wideLayout && rightOpen && !toolboxOpen) {
                            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight()) {
                                InspectorPanel(
                                    state = state,
                                    modifier = Modifier
                                        .width(232.dp)
                                        .fillMaxHeight()
                                        .background(f2d.surface)
                                        .border(1.dp, f2d.panelBorder),
                                    onClose = { rightOpen = false },
                                    onDelete = { state.deleteSelected() },
                                )
                            }
                        }
                    }

                    if (wideLayout && session == null) {
                        AssetStrip(
                            state = state,
                            onOpenAssets = onOpenAssets,
                            onImport = onImportAsset,
                            modifier = Modifier.height(72.dp),
                        )
                        Divider()
                    }
                    if (state.consoleVisible) {
                        ConsoleDock(state, Modifier.height(112.dp).fillMaxWidth())
                    }
                }
            }

            if (wideLayout && toolboxOpen) {
                ToolboxPanel(
                    state = state,
                    modifier = Modifier.width(272.dp).fillMaxHeight(),
                    onClose = { toolboxOpen = false },
                    viewportView = viewportRef,
                )
            } else if (wideLayout && rightOpen) {
                InspectorPanel(
                    state = state,
                    modifier = Modifier.width(262.dp).fillMaxHeight(),
                    onClose = { rightOpen = false },
                    onDelete = { state.deleteSelected() },
                )
            }
        }
    }
}

private fun saveLabel(state: EditorState): String =
    "${if (state.isDirty) "● " else ""}${state.saveStatus}"

private fun locateFile(state: EditorState, asset: com.first2d.core.model.AssetInfo): File? {
    if (asset.isBuiltin) return null
    // Sources are stored project-relative ("assets/hero.png"); the app wiring
    // supplies an absolute resolver through the project storage.
    return state.assetFileResolver?.invoke(asset.source)
}

/** Small divider used between toolbar groups. */
@Composable
private fun ToolbarDivider() {
    Box(
        Modifier
            .padding(horizontal = 4.dp)
            .width(1.dp)
            .height(22.dp)
            .background(f2d.divider),
    )
}

/** Overlay controls that float above the rendered viewport. */
@Composable
private fun ViewportOverlay(
    state: EditorState,
    templateMenuVisible: Boolean,
    onTemplateSelected: (ObjectTemplate) -> Unit,
    onCamera: (Vec2, Float) -> Unit,
    onFit: () -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        // Top-left: scene tab + name.
        Row(
            modifier = Modifier
                .padding(Space.sm)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xCC12151C))
                .border(1.dp, f2d.panelBorder, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(F2Icon.Box, size = 13.dp, tint = f2d.accent)
            Spacer(Modifier.width(6.dp))
            Text(
                state.scene?.name ?: "",
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                color = f2d.textPrimary,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "${state.scene?.width}×${state.scene?.height}",
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = f2d.textTertiary,
            )
        }

        // Top-right: zoom controls.
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(Space.sm)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xCC12151C))
                .border(1.dp, f2d.panelBorder, RoundedCornerShape(8.dp)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButtonF2(F2Icon.ZoomOut, onClick = { state.zoomBy(0.8f) }, size = 30.dp, iconSize = 15.dp)
            Text(
                "${(state.zoom * 100).toInt()}%",
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(fontFamily = com.first2d.editor.design.First2DFonts.mono),
                color = f2d.textSecondary,
                modifier = Modifier.width(42.dp),
            )
            IconButtonF2(F2Icon.ZoomIn, onClick = { state.zoomBy(1.25f) }, size = 30.dp, iconSize = 15.dp)
            IconButtonF2(F2Icon.Fit, onClick = onFit, size = 30.dp, iconSize = 15.dp)
        }

        // Bottom-left: template palette.
        if (templateMenuVisible) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(Space.sm)
                    .width(230.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xF012151C))
                    .border(1.dp, f2d.panelBorder, RoundedCornerShape(12.dp))
                    .padding(8.dp),
            ) {
                Text(
                    "ADD TO SCENE",
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = f2d.textTertiary,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
                for (template in ObjectTemplate.entries) {
                    TemplateRow(template, selected = state.pendingTemplate == template) {
                        onTemplateSelected(template)
                    }
                }
            }
        }

        // Bottom-right: hint
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(Space.sm)
                .clip(RoundedCornerShape(6.dp))
                .background(Color(0x9912151C))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(F2Icon.Touch, size = 11.dp, tint = f2d.textTertiary)
            Spacer(Modifier.width(5.dp))
            Text(
                "Drag objects · 2 fingers to zoom",
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = f2d.textTertiary,
            )
        }
    }
}

@Composable
private fun TemplateRow(template: ObjectTemplate, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) f2d.accentSoft else Color.Transparent)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .pointerInput(template) { detectTapGestures { onClick() } },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(template.icon, color = if (selected) f2d.accent else f2d.textSecondary, fontSize = 14.sp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                template.displayName,
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = f2d.textPrimary,
            )
            Text(
                template.hint,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = f2d.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * In-editor play bar. Lives over the viewport so play stays full-bleed, and
 * shows score, coins, objective and the pause/resume/restart/stop controls.
 */
@Composable
private fun PlayHud(state: EditorState, session: PlaySession, onPauseToggle: () -> Unit, onRestart: () -> Unit, onStop: () -> Unit) {
    val world = session.world
    Box(Modifier.fillMaxSize()) {
        // Top banner
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = Space.sm)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xE6101319))
                .border(1.dp, f2d.panelBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            StatusPill("PLAYING", f2d.success, icon = F2Icon.Play)
            HudStat(F2Icon.Star, "Score", world.score.toString())
            HudStat(F2Icon.Sprite, "Coins", "${world.coinsCollected}/${world.totalCoins}")
            if (state.project!!.settings.lives > 0) {
                HudStat(F2Icon.Touch, "Lives", world.lives.toString())
            }
            if (state.project!!.settings.levelTimeLimit > 0f) {
                HudStat(F2Icon.Clock, "Left", String.format("%.0fs", world.timeRemaining))
            } else {
                HudStat(F2Icon.Clock, "Time", String.format("%.1fs", world.elapsedSeconds))
            }
            Spacer(Modifier.width(4.dp))
            IconButtonF2(F2Icon.Pause, onClick = onPauseToggle, size = 28.dp, iconSize = 15.dp)
            IconButtonF2(F2Icon.Restart, onClick = onRestart, size = 28.dp, iconSize = 15.dp)
            IconButtonF2(F2Icon.Stop, onClick = onStop, size = 28.dp, iconSize = 15.dp, danger = true)
        }

        // On-screen controls, bottom corners.
        Box(Modifier.align(Alignment.BottomStart).padding(Space.md)) {
            TouchPad(
                onMove = { x -> state.playInput = state.playInput.copy(horizontal = x) },
                onJump = { pressed ->
                    state.playInput = state.playInput.copy(jumpPressed = pressed, jumpHeld = pressed)
                },
                onJumpRelease = { state.playInput = state.playInput.copy(jumpHeld = false) },
            )
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(Space.md)) {
            JumpButton(
                onPress = { state.playInput = state.playInput.copy(jumpPressed = true, jumpHeld = true) },
                onRelease = { state.playInput = state.playInput.copy(jumpHeld = false) },
            )
        }

        // Pause overlay.
        if (session.state == PlaySession.State.PAUSED) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xB3000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(f2d.surface)
                        .border(1.dp, f2d.panelBorder, RoundedCornerShape(16.dp))
                        .padding(Space.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Paused", style = androidx.compose.material3.MaterialTheme.typography.headlineSmall, color = f2d.textPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(world.objectiveText(), style = androidx.compose.material3.MaterialTheme.typography.bodySmall, color = f2d.textSecondary)
                    Spacer(Modifier.height(Space.lg))
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        PrimaryButton("Resume", onPauseToggle, icon = F2Icon.Play)
                        SecondaryButton("Restart", onRestart, icon = F2Icon.Restart)
                        SecondaryButton("Stop", onStop, icon = F2Icon.Stop, danger = true)
                    }
                }
            }
        }

        // Game over: out of lives or out of time.
        if (world.gameOver) {
            Box(
                Modifier.fillMaxSize().background(Color(0xC0000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(f2d.surface)
                        .border(1.dp, f2d.danger, RoundedCornerShape(16.dp))
                        .padding(Space.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(F2Icon.Error, size = 36.dp, tint = f2d.danger)
                    Spacer(Modifier.height(Space.sm))
                    Text(
                        "Game over",
                        style = androidx.compose.material3.MaterialTheme.typography.headlineSmall,
                        color = f2d.textPrimary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Score ${world.score} · ${world.deaths} fall${if (world.deaths == 1) "" else "s"}",
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        color = f2d.textSecondary,
                    )
                    Spacer(Modifier.height(Space.lg))
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        PrimaryButton("Try again", onRestart, icon = F2Icon.Restart)
                        SecondaryButton("Back to editing", onStop, icon = F2Icon.Cursor)
                    }
                }
            }
        }

        // Finished overlay.
        if (session.isFinished) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color(0xB3000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(f2d.surface)
                        .border(1.dp, f2d.panelBorder, RoundedCornerShape(16.dp))
                        .padding(Space.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(F2Icon.Success, size = 36.dp, tint = f2d.success)
                    Spacer(Modifier.height(Space.sm))
                    Text("Level complete", style = androidx.compose.material3.MaterialTheme.typography.headlineSmall, color = f2d.textPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Score ${world.score} · ${String.format("%.1f", world.elapsedSeconds)}s",
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        color = f2d.textSecondary,
                    )
                    Spacer(Modifier.height(Space.lg))
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        PrimaryButton("Play again", onRestart, icon = F2Icon.Restart)
                        SecondaryButton("Back to editing", onStop, icon = F2Icon.Cursor)
                    }
                }
            }
        }
    }
}

@Composable
private fun HudStat(icon: F2Icon, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, size = 12.dp, tint = f2d.textTertiary)
        Spacer(Modifier.width(4.dp))
        Text(
            value,
            style = androidx.compose.material3.MaterialTheme.typography.labelLarge.copy(fontFamily = com.first2d.editor.design.First2DFonts.mono),
            color = f2d.textPrimary,
        )
        Spacer(Modifier.width(3.dp))
        Text(label, style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
    }
}

/** Virtual d-pad: two large zones that report -1/0/+1 continuously. */
@Composable
private fun TouchPad(onMove: (Float) -> Unit, onJump: (Boolean) -> Unit, onJumpRelease: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(40.dp))
            .background(Color(0x99101319))
            .border(1.dp, f2d.panelBorder, RoundedCornerShape(40.dp))
            .padding(4.dp),
    ) {
        PadButton(F2Icon.ArrowLeft, { pressed -> onMove(if (pressed) -1f else 0f) })
        Spacer(Modifier.width(4.dp))
        PadButton(F2Icon.ArrowRight, { pressed -> onMove(if (pressed) 1f else 0f) })
    }
}

@Composable
private fun PadButton(icon: F2Icon, onChange: (Boolean) -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(40.dp))
            .background(if (pressed) f2d.accent.copy(alpha = 0.35f) else Color(0x33FFFFFF))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onChange(true)
                        tryAwaitRelease()
                        pressed = false
                        onChange(false)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, size = 24.dp, tint = f2d.textPrimary)
    }
}

@Composable
private fun JumpButton(onPress: () -> Unit, onRelease: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(74.dp)
            .clip(RoundedCornerShape(40.dp))
            .background(if (pressed) f2d.success.copy(alpha = 0.4f) else f2d.success.copy(alpha = 0.18f))
            .border(1.5.dp, f2d.success.copy(alpha = 0.6f), RoundedCornerShape(40.dp))
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        onPress()
                        tryAwaitRelease()
                        pressed = false
                        onRelease()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(F2Icon.ArrowUp, size = 22.dp, tint = f2d.success)
            Text("JUMP", style = androidx.compose.material3.MaterialTheme.typography.labelSmall, color = f2d.success)
        }
    }
}

/** Bottom console dock with tabs and the newest log lines. */
@Composable
private fun ConsoleDock(state: EditorState, modifier: Modifier = Modifier) {
    Column(modifier.background(f2d.surfaceSunken)) {
        Divider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .background(f2d.toolbar)
                .padding(horizontal = Space.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(F2Icon.Code, size = 12.dp, tint = f2d.textSecondary)
            Spacer(Modifier.width(6.dp))
            Text(
                "Console",
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                color = f2d.textPrimary,
            )
            Spacer(Modifier.width(10.dp))
            StatusPill("${state.console.size} lines", f2d.textTertiary)
            Spacer(Modifier.weight(1f))
            IconButtonF2(F2Icon.Close, onClick = { state.consoleVisible = false }, size = 24.dp, iconSize = 12.dp)
        }
        Divider()
        if (state.console.isEmpty()) {
            Row(Modifier.padding(Space.sm), verticalAlignment = Alignment.CenterVertically) {
                Icon(F2Icon.Info, size = 11.dp, tint = f2d.textTertiary)
                Spacer(Modifier.width(6.dp))
                Text(
                    "Events appear here — selections, edits, saves and play events.",
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = f2d.textTertiary,
                )
            }
        } else {
            // Newest first, capped so the dock stays readable.
            val lines = state.console.takeLast(6).reversed()
            for (line in lines) {
                ConsoleLine(line.level, line.text)
            }
        }
    }
}

