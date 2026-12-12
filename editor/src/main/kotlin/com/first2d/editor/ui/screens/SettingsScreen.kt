package com.first2d.editor.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.first2d.core.model.BuildSettings
import com.first2d.editor.design.Divider
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.Icon
import com.first2d.editor.design.IconButtonF2
import com.first2d.editor.design.IconTile
import com.first2d.editor.design.MenuRow
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.Space
import com.first2d.editor.design.StatusPill
import com.first2d.editor.design.SwitchF2
import com.first2d.editor.design.ToggleChip
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState

/**
 * Settings screen: editor preferences that already exist (grid, snapping,
 * camera, play debug) plus project metadata and app information.
 *
 * Only controls that do something are shown; future settings are listed in the
 * roadmap section of the README rather than as disabled switches.
 */
@Composable
fun SettingsScreen(state: EditorState, onBack: () -> Unit) {
    val project = state.project
    Row(Modifier.fillMaxSize().background(f2d.canvas)) {
        Column(
            modifier = Modifier
                .width(320.dp)
                .fillMaxHeight()
                .background(f2d.surface)
                .verticalScroll(rememberScrollState())
                .padding(Space.lg),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButtonF2(F2Icon.Back, onClick = onBack, contentDescription = "Back")
                Spacer(Modifier.width(Space.xs))
                Text("Settings", style = MaterialTheme.typography.headlineSmall, color = f2d.textPrimary)
            }
            Spacer(Modifier.height(Space.lg))

            SettingsSection("Editor") {
                SettingSwitch(
                    title = "Show grid",
                    subtitle = "Reference lines in the viewport",
                    icon = F2Icon.Grid,
                    checked = state.gridVisible,
                    onChange = { state.gridVisible = it },
                )
                SettingSwitch(
                    title = "Snap to grid",
                    subtitle = "Round positions to ${state.gridSize}px while dragging",
                    icon = F2Icon.Snap,
                    checked = state.snapEnabled,
                    onChange = { state.snapEnabled = it },
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Grid size", style = MaterialTheme.typography.bodySmall, color = f2d.textSecondary, modifier = Modifier.weight(1f))
                    for (size in listOf(16, 32, 64, 128)) {
                        ToggleChip("${size}px", state.gridSize == size, { state.gridSize = size })
                        Spacer(Modifier.width(4.dp))
                    }
                }
                SettingSwitch(
                    title = "Lighting preview",
                    subtitle = "Bake goals, checkpoints and coins as light sources",
                    icon = F2Icon.Sparkle,
                    checked = state.showLighting,
                    onChange = { state.showLighting = it },
                )
                SettingSwitch(
                    title = "Console dock",
                    subtitle = "Show the event console under the viewport",
                    icon = F2Icon.Code,
                    checked = state.consoleVisible,
                    onChange = { state.consoleVisible = it },
                )
            }

            Spacer(Modifier.height(Space.lg))
            SettingsSection("Game") {
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(F2Icon.Music, size = 14.dp, tint = f2d.textTertiary)
                    Spacer(Modifier.width(8.dp))
                    Text("Master volume", style = MaterialTheme.typography.bodySmall, color = f2d.textSecondary, modifier = Modifier.weight(1f))
                    for (percent in listOf(0f, 0.5f, 1f)) {
                        ToggleChip(
                            "${(percent * 100).toInt()}%",
                            project != null && kotlin.math.abs(project.settings.masterVolume - percent) < 0.01f,
                            {
                                state.updateGameSettings { it.copy(masterVolume = percent) }
                                if (percent == 0f) state.warn("Sound muted") else state.info("Volume ${(percent * 100).toInt()}%")
                            },
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(F2Icon.Touch, size = 14.dp, tint = f2d.textTertiary)
                    Spacer(Modifier.width(8.dp))
                    Text("Lives", style = MaterialTheme.typography.bodySmall, color = f2d.textSecondary, modifier = Modifier.weight(1f))
                    for (lives in listOf(1, 3, 5)) {
                        ToggleChip(
                            "$lives",
                            project != null && project.settings.lives == lives,
                            { state.updateGameSettings { it.copy(lives = lives) } },
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(F2Icon.Clock, size = 14.dp, tint = f2d.textTertiary)
                    Spacer(Modifier.width(8.dp))
                    Text("Time limit", style = MaterialTheme.typography.bodySmall, color = f2d.textSecondary, modifier = Modifier.weight(1f))
                    for (limit in listOf(0, 60, 120, 180)) {
                        ToggleChip(
                            if (limit == 0) "None" else "${limit}s",
                            project != null && kotlin.math.abs(project.settings.levelTimeLimit - limit.toFloat()) < 0.5f,
                            { state.updateGameSettings { it.copy(levelTimeLimit = limit.toFloat()) } },
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                }
            }

            Spacer(Modifier.height(Space.lg))
            SettingsSection("Play testing") {
                SettingSwitch(
                    title = "Collision overlay",
                    subtitle = "Draw collider boxes while playing",
                    icon = F2Icon.Box,
                    checked = state.playDebug,
                    onChange = { state.playDebug = it },
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(F2Icon.Touch, size = 14.dp, tint = f2d.textTertiary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Touch controls (d-pad + jump) appear automatically during Play.",
                        style = MaterialTheme.typography.labelSmall,
                        color = f2d.textTertiary,
                    )
                }
            }
        }

        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(Space.xl)) {
            Text("Project", style = MaterialTheme.typography.headlineMedium, color = f2d.textPrimary)
            Spacer(Modifier.height(Space.md))
            if (project == null) {
                Text(
                    "Open a project to edit its name, package id, orientation and start scene.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = f2d.textSecondary,
                )
                Spacer(Modifier.height(Space.md))
                PrimaryButton("Go to projects", { state.go(EditorState.Screen.Dashboard) }, icon = F2Icon.Folder)
            } else {
                SettingsCard {
                    InfoRow("Name", project.name)
                    Divider()
                    InfoRow("Package id", project.build.packageId)
                    Divider()
                    InfoRow("Scenes", "${project.scenes.size}")
                    Divider()
                    InfoRow("Objects", "${project.objectCount}")
                    Divider()
                    InfoRow("Assets", "${project.assets.size}")
                    Divider()
                    InfoRow("Start scene", project.sceneById(project.startSceneId)?.name ?: "—")
                    Divider()
                    InfoRow("Orientation", project.build.orientationLabel)
                }
                Spacer(Modifier.height(Space.md))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    SecondaryButton("Open build settings", {
                        state.go(EditorState.Screen.Build)
                    }, icon = F2Icon.Export)
                    SecondaryButton("Save now", { state.saveNow() }, icon = F2Icon.Save)
                }
            }

            Spacer(Modifier.height(Space.xl))
            Text("About First2D", style = MaterialTheme.typography.headlineSmall, color = f2d.textPrimary)
            Spacer(Modifier.height(Space.md))
            SettingsCard {
                Row(Modifier.fillMaxWidth().padding(Space.md), verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(40.dp)
                    Spacer(Modifier.width(Space.md))
                    Column(Modifier.weight(1f)) {
                        Text("First2D", style = MaterialTheme.typography.titleMedium, color = f2d.textPrimary)
                        Text(
                            "A 2D game engine and editor built for Android phones.",
                            style = MaterialTheme.typography.bodySmall,
                            color = f2d.textSecondary,
                        )
                    }
                    StatusPill("v0.1.0", f2d.accent)
                }
                Divider()
                InfoRow("Renderer", "Custom Android Canvas painter (ES-ready abstraction)")
                Divider()
                InfoRow("Audio", "Synthesised SFX + generated music loop (SoundPool/AudioTrack)")
                Divider()
                InfoRow("Engine core", "Pure Kotlin, fixed 60 Hz simulation")
                Divider()
                InfoRow("Storage", "Private app storage, JSON projects")
                Divider()
                InfoRow("Licence", "Original code · Manrope font under OFL")
            }
            Spacer(Modifier.height(Space.md))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                StatusPill("No ads", f2d.success, icon = F2Icon.Check)
                StatusPill("Offline", f2d.success, icon = F2Icon.Check)
                StatusPill("No telemetry", f2d.success, icon = F2Icon.Check)
            }
            Spacer(Modifier.height(Space.xl))
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = f2d.textTertiary,
        modifier = Modifier.padding(vertical = 6.dp),
    )
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(f2d.surfaceRaised)
            .border(1.dp, f2d.panelBorder, RoundedCornerShape(12.dp))
            .padding(6.dp),
        content = content,
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(f2d.surface)
            .border(1.dp, f2d.panelBorder, RoundedCornerShape(12.dp)),
        content = content,
    )
}

@Composable
private fun SettingSwitch(
    title: String,
    subtitle: String,
    icon: F2Icon,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.sm, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, f2d.accent, size = 28.dp, iconSize = 14.dp)
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = f2d.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary)
        }
        SwitchF2(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = f2d.textSecondary,
            modifier = Modifier.width(140.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = f2d.textPrimary,
        )
    }
}
