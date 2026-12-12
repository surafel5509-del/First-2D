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
import com.first2d.core.export.BuildIssue
import com.first2d.core.export.GameExporter
import com.first2d.core.model.BuildSettings
import com.first2d.core.model.Ids
import com.first2d.editor.design.Banner
import com.first2d.editor.design.Divider
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.HintText
import com.first2d.editor.design.Icon
import com.first2d.editor.design.IconButtonF2
import com.first2d.editor.design.IconTile
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.ProgressBarF2
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.Space
import com.first2d.editor.design.StatusPill
import com.first2d.editor.design.TextFieldF2
import com.first2d.editor.design.ToggleChip
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState
import com.first2d.editor.state.BuildController
import com.first2d.editor.state.BuildPhase

/**
 * Build & export screen.
 *
 * Honest by construction: the screen always shows the real export pipeline and
 * its actual outcome. Today the pipeline validates the game and writes a
 * verified `.f2d` game bundle (shown with its size and entry count); the APK
 * stage is listed as not yet available with a short explanation, rather than a
 * disabled fake button claiming success.
 */
@Composable
fun BuildScreen(state: EditorState, controller: BuildController, onBack: () -> Unit, onShare: (String) -> Unit = {}) {
    val project = state.project
    if (project == null) {
        Column(Modifier.fillMaxSize().padding(Space.xl)) {
            Text("No project open", style = MaterialTheme.typography.headlineMedium, color = f2d.textPrimary)
            Spacer(Modifier.height(Space.md))
            PrimaryButton("Go to projects", { state.go(EditorState.Screen.Dashboard) }, icon = F2Icon.Folder)
        }
        return
    }

    val issues: List<BuildIssue> = remember(project) { GameExporter.validate(project) }
    val fatal = issues.filter { it.fatal }
    val warnings = issues.filterNot { it.fatal }
    var packageText by remember(project.id) { mutableStateOf(project.build.packageId) }
    var nameText by remember(project.id) { mutableStateOf(project.build.appName) }

    Row(Modifier.fillMaxSize().background(f2d.canvas)) {
        // ---------------------------------------------------------------
        // Left: configuration
        // ---------------------------------------------------------------
        Column(
            modifier = Modifier
                .width(420.dp)
                .fillMaxHeight()
                .background(f2d.surface)
                .verticalScroll(rememberScrollState())
                .padding(Space.lg),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButtonF2(F2Icon.Back, onClick = onBack, contentDescription = "Back")
                Spacer(Modifier.width(Space.xs))
                Column {
                    Text("Build & export", style = MaterialTheme.typography.headlineSmall, color = f2d.textPrimary)
                    Text(project.name, style = MaterialTheme.typography.bodySmall, color = f2d.textSecondary)
                }
            }
            Spacer(Modifier.height(Space.lg))

            FieldLabel("App name")
            TextFieldF2(
                value = nameText,
                onValueChange = {
                    nameText = it
                    state.updateBuild { build -> build.copy(appName = it) }
                },
                placeholder = "My game",
                modifier = Modifier.fillMaxWidth(),
                isError = nameText.isBlank() || nameText.length > 32,
            )
            Spacer(Modifier.height(Space.md))

            FieldLabel("Package id")
            TextFieldF2(
                value = packageText,
                onValueChange = {
                    packageText = it
                    state.updateBuild { build -> build.copy(packageId = it.trim()) }
                },
                placeholder = "com.studio.game",
                modifier = Modifier.fillMaxWidth(),
                isError = !Ids.isValidPackageId(packageText),
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = com.first2d.editor.design.First2DFonts.mono),
            )
            Spacer(Modifier.height(4.dp))
            HintText(
                if (Ids.isValidPackageId(packageText)) "Valid package id."
                else "Invalid: needs at least two dot-separated parts, e.g. com.studio.game",
                color = if (Ids.isValidPackageId(packageText)) f2d.textTertiary else f2d.danger,
            )
            Spacer(Modifier.height(Space.md))

            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Column(Modifier.weight(1f)) {
                    FieldLabel("Version name")
                    TextFieldF2(
                        value = project.build.versionName,
                        onValueChange = { state.updateBuild { b -> b.copy(versionName = it) } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Column(Modifier.width(110.dp)) {
                    FieldLabel("Version code")
                    TextFieldF2(
                        value = project.build.versionCode.toString(),
                        onValueChange = { raw ->
                            raw.toIntOrNull()?.let { code ->
                                state.updateBuild { b -> b.copy(versionCode = code.coerceIn(1, 2_000_000_000)) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(Space.md))

            FieldLabel("Screen orientation")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ToggleChip("Landscape", project.build.orientation == BuildSettings.ORIENTATION_LANDSCAPE, {
                    state.updateBuild { b -> b.copy(orientation = BuildSettings.ORIENTATION_LANDSCAPE) }
                }, icon = F2Icon.Phone)
                ToggleChip("Auto landscape", project.build.orientation == BuildSettings.ORIENTATION_AUTO_LANDSCAPE, {
                    state.updateBuild { b -> b.copy(orientation = BuildSettings.ORIENTATION_AUTO_LANDSCAPE) }
                })
                ToggleChip("Portrait", project.build.orientation == BuildSettings.ORIENTATION_PORTRAIT, {
                    state.updateBuild { b -> b.copy(orientation = BuildSettings.ORIENTATION_PORTRAIT) }
                })
            }
            Spacer(Modifier.height(Space.md))

            FieldLabel("Launch icon")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ToggleChip("Default First2D", project.build.iconAssetId == null, {
                    state.updateBuild { b -> b.copy(iconAssetId = null) }
                })
                val images = project.assets.filter { it.kind == com.first2d.core.model.AssetKind.IMAGE }
                for (asset in images.take(3)) {
                    ToggleChip(
                        asset.name.removeSuffix(".png"),
                        project.build.iconAssetId == asset.id,
                        { state.updateBuild { b -> b.copy(iconAssetId = asset.id) } },
                    )
                }
            }
            Spacer(Modifier.height(Space.md))
            FieldLabel("Start scene")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (scene in project.scenes.take(4)) {
                    ToggleChip(scene.name, scene.id == project.startSceneId, {
                        state.setStartScene(scene.id)
                    })
                }
            }

            Spacer(Modifier.height(Space.lg))
            Divider()
            Spacer(Modifier.height(Space.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(F2Icon.Success, size = 14.dp, tint = f2d.textSecondary)
                Spacer(Modifier.width(6.dp))
                Text("Checks", style = MaterialTheme.typography.titleSmall, color = f2d.textPrimary)
                Spacer(Modifier.weight(1f))
                StatusPill(
                    if (fatal.isEmpty()) "${warnings.size} warning${if (warnings.size == 1) "" else "s"}" else "${fatal.size} blocking",
                    if (fatal.isEmpty()) f2d.success else f2d.danger,
                    icon = if (fatal.isEmpty()) F2Icon.Check else F2Icon.Error,
                )
            }
            Spacer(Modifier.height(Space.sm))
            if (issues.isEmpty()) {
                Banner("Everything checks out — this game is ready to export.", f2d.success, icon = F2Icon.Success)
            } else {
                for (issue in issues) {
                    IssueRow(issue)
                    Spacer(Modifier.height(6.dp))
                }
            }
            Spacer(Modifier.height(Space.md))
            PrimaryButton(
                text = if (controller.phase == BuildPhase.Running) "Exporting…" else "Export game package",
                onClick = {
                    state.saveProjectMeta()
                    controller.exportBundle(state)
                },
                enabled = controller.phase != BuildPhase.Running && fatal.isEmpty(),
                icon = F2Icon.Export,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Space.sm))
            HintText("Writes a .f2d game bundle into this device's app storage and verifies its contents.")
        }

        // ---------------------------------------------------------------
        // Right: status + pipeline details
        // ---------------------------------------------------------------
        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(Space.xl)) {
            BuildStatusCard(state, controller, onShare)

            Spacer(Modifier.height(Space.lg))
            Text("Packaging pipeline", style = MaterialTheme.typography.titleLarge, color = f2d.textPrimary)
            Spacer(Modifier.height(Space.sm))
            PipelineStep(
                index = 1,
                title = "Validate game",
                detail = "Scene, player, goal, package id and asset integrity",
                status = if (fatal.isEmpty()) StepStatus.Done else StepStatus.Blocked,
            )
            PipelineStep(
                index = 2,
                title = "Freeze project data",
                detail = "project.json + ${project.scenes.size} scene file(s) in the First2D format",
                status = StepStatus.Done,
            )
            PipelineStep(
                index = 3,
                title = "Write game bundle (.f2d)",
                detail = "ZIP with scenes, assets, manifest and build report",
                status = when (controller.phase) {
                    BuildPhase.Success -> StepStatus.Done
                    BuildPhase.Failed -> StepStatus.Blocked
                    else -> StepStatus.Ready
                },
            )
            PipelineStep(
                index = 4,
                title = "Package installable APK",
                detail = "Needs the game runtime DEX + resource packaging + debug signing",
                status = StepStatus.NotAvailable,
            )
            Spacer(Modifier.height(Space.md))
            Banner(
                "APK packaging is the next milestone. This build writes a verified game bundle and " +
                    "reports exactly what it produced — it never pretends an APK exists.",
                f2d.warning,
                icon = F2Icon.Info,
            )

            Spacer(Modifier.height(Space.lg))
            Text("Export report", style = MaterialTheme.typography.titleLarge, color = f2d.textPrimary)
            Spacer(Modifier.height(Space.sm))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(f2d.surfaceSunken)
                    .border(1.dp, f2d.panelBorder, RoundedCornerShape(12.dp))
                    .padding(Space.md),
            ) {
                for (line in controller.log) {
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = com.first2d.editor.design.First2DFonts.mono),
                        color = when {
                            line.startsWith("ERROR") -> f2d.danger
                            line.startsWith("OK") -> f2d.success
                            line.startsWith("WARN") -> f2d.warning
                            else -> f2d.textSecondary
                        },
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun BuildStatusCard(stateRef: EditorState, controller: BuildController, onShare: (String) -> Unit) {
    val (title, subtitle, color, icon) = when (controller.phase) {
        BuildPhase.Idle -> Quadruple("Ready to export", "Game data is validated on demand", f2d.textSecondary, F2Icon.Export)
        BuildPhase.Running -> Quadruple("Exporting…", controller.currentStep, f2d.accent, F2Icon.Restart)
        BuildPhase.Success -> Quadruple(
            "Game bundle created",
            controller.resultPath ?: "",
            f2d.success,
            F2Icon.Success,
        )
        BuildPhase.Failed -> Quadruple("Export failed", controller.error ?: "Unknown error", f2d.danger, F2Icon.Error)
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(f2d.surface)
            .border(1.dp, if (controller.phase == BuildPhase.Failed) f2d.danger.copy(alpha = 0.5f) else f2d.panelBorder, RoundedCornerShape(14.dp))
            .padding(Space.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, color, size = 44.dp, iconSize = 22.dp)
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = f2d.textPrimary)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = f2d.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (controller.phase == BuildPhase.Running) {
                StatusPill("Working", f2d.accent, icon = F2Icon.Restart)
            } else if (controller.resultBytes > 0) {
                StatusPill("${controller.resultBytes / 1024} KB", color, icon = F2Icon.Box)
            }
        }
        if (controller.phase == BuildPhase.Running) {
            Spacer(Modifier.height(Space.md))
            ProgressBarF2(controller.progress)
            Spacer(Modifier.height(6.dp))
            Text(
                controller.currentStep,
                style = MaterialTheme.typography.labelSmall,
                color = f2d.textTertiary,
            )
        }
        if (controller.phase == BuildPhase.Success) {
            Spacer(Modifier.height(Space.md))
            Divider()
            Spacer(Modifier.height(Space.sm))
            ReportRow("File", controller.resultFile ?: "—")
            ReportRow("Entries", "${controller.resultEntries}")
            ReportRow("Scenes", "${controller.resultScenes}")
            ReportRow("Assets", "${controller.resultAssets}")
            Spacer(Modifier.height(Space.sm))
            Text(
                "The bundle is stored in this app's private files and listed in the report below. " +
                    "It is a game data archive, not an APK.",
                style = MaterialTheme.typography.labelSmall,
                color = f2d.textTertiary,
            )
            Spacer(Modifier.height(Space.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                SecondaryButton("Share bundle", {
                    controller.resultPath?.let(onShare)
                }, icon = F2Icon.Export)
                SecondaryButton("Export again", {
                    controller.exportBundle(stateRef)
                }, icon = F2Icon.Restart)
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

@Composable
private fun ReportRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary, modifier = Modifier.width(70.dp))
        Text(
            value,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = com.first2d.editor.design.First2DFonts.mono),
            color = f2d.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private enum class StepStatus { Done, Ready, Blocked, NotAvailable }

@Composable
private fun PipelineStep(index: Int, title: String, detail: String, status: StepStatus) {
    val (color, icon, tag) = when (status) {
        StepStatus.Done -> Triple(f2d.success, F2Icon.Check, "done")
        StepStatus.Ready -> Triple(f2d.accent, F2Icon.Play, "ready")
        StepStatus.Blocked -> Triple(f2d.danger, F2Icon.Error, "blocked")
        StepStatus.NotAvailable -> Triple(f2d.textTertiary, F2Icon.Lock, "next")
    }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(color.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, size = 13.dp, tint = color)
        }
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            Text("$index. $title", style = MaterialTheme.typography.bodyMedium, color = f2d.textPrimary)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            tag.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = f2d.textSecondary,
        modifier = Modifier.padding(bottom = 5.dp),
    )
}

@Composable
private fun IssueRow(issue: BuildIssue) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background((if (issue.fatal) f2d.danger else f2d.warning).copy(alpha = 0.08f))
            .border(
                1.dp,
                (if (issue.fatal) f2d.danger else f2d.warning).copy(alpha = 0.25f),
                RoundedCornerShape(8.dp),
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (issue.fatal) F2Icon.Error else F2Icon.Warning,
            size = 14.dp,
            tint = if (issue.fatal) f2d.danger else f2d.warning,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            issue.message,
            style = MaterialTheme.typography.bodySmall,
            color = f2d.textPrimary,
            modifier = Modifier.weight(1f),
        )
    }
}
