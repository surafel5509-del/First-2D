package com.first2d.editor.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.first2d.core.data.ProjectSummary
import com.first2d.editor.design.Divider
import com.first2d.editor.design.EmptyState
import com.first2d.editor.design.F2Dialog
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.Icon
import com.first2d.editor.design.IconButtonF2
import com.first2d.editor.design.IconTile
import com.first2d.editor.design.MenuRow
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.Space
import com.first2d.editor.design.StatusPill
import com.first2d.editor.design.TextFieldF2
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.sin

/**
 * Project dashboard: every game the user owns, newest first.
 *
 * Landscape-first: a left rail with brand and primary actions, then a scrolling
 * grid of project cards whose thumbnails are procedurally painted previews
 * (each project gets a stable gradient from its id, so cards are recognizable
 * before they hold real screenshots).
 */
@Composable
fun DashboardScreen(state: EditorState, onCreateProject: () -> Unit) {
    var menuFor by remember { mutableStateOf<ProjectSummary?>(null) }
    var renameFor by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleteFor by remember { mutableStateOf<ProjectSummary?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize().background(f2d.canvas)) {
        val compact = maxWidth < 720.dp
        Row(Modifier.fillMaxSize()) {
            // ------------------------------------------------------------
            // Left rail
            // ------------------------------------------------------------
            Column(
                modifier = Modifier
                    .width(if (compact) 214.dp else 248.dp)
                    .fillMaxHeight()
                    .background(f2d.surface)
                    .padding(Space.lg),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(34.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            "First2D",
                            style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                            color = f2d.textPrimary,
                        )
                        Text(
                            "PROJECTS",
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                            color = f2d.accent,
                            letterSpacing = 2.sp,
                        )
                    }
                }
                Spacer(Modifier.height(Space.xl))
                PrimaryButton(
                    text = "New game",
                    onClick = onCreateProject,
                    icon = F2Icon.Add,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(Space.sm))
                SecondaryButton(
                    text = "Refresh",
                    onClick = { state.refreshProjects() },
                    icon = F2Icon.Restart,
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(Modifier.height(Space.xl))
                Text(
                    "WORKSPACE",
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = f2d.textTertiary,
                    letterSpacing = 1.6.sp,
                )
                Spacer(Modifier.height(Space.sm))
                MenuRow("All projects", F2Icon.Folder, {}, selected = true)
                MenuRow("Assets", F2Icon.Image, {
                    state.info("Asset library is available inside a project")
                })
                MenuRow("Build & export", F2Icon.Export, {
                    state.go(EditorState.Screen.Build)
                })
                Spacer(Modifier.weight(1f))
                Divider()
                Spacer(Modifier.height(Space.sm))
                MenuRow("Settings", F2Icon.Settings, { state.go(EditorState.Screen.Settings) })
                MenuRow("Welcome", F2Icon.Home, { state.go(EditorState.Screen.Welcome) })
                Spacer(Modifier.height(Space.sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusPill("${state.projects.size} projects", f2d.textSecondary, icon = F2Icon.Box)
                }
            }

            // ------------------------------------------------------------
            // Content
            // ------------------------------------------------------------
            Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = Space.xl, vertical = Space.lg)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Your games",
                            style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                            color = f2d.textPrimary,
                        )
                        Text(
                            if (state.projects.isEmpty()) "Nothing here yet — create your first game."
                            else "${state.projects.size} project${if (state.projects.size == 1) "" else "s"} · autosaved on this device",
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            color = f2d.textSecondary,
                        )
                    }
                    if (state.storageError != null) {
                        StatusPill("Storage error", f2d.danger, icon = F2Icon.Warning)
                        Spacer(Modifier.width(Space.sm))
                    }
                    StatusPill("Private storage", f2d.success, icon = F2Icon.Lock)
                }
                Spacer(Modifier.height(Space.lg))

                when {
                    state.projects.isEmpty() && !state.projectsLoading -> {
                        EmptyState(
                            icon = F2Icon.Sparkle,
                            title = "No projects yet",
                            message = "Tap New game to start from a ready-to-play meadow or an empty level.",
                            modifier = Modifier.fillMaxSize(),
                            action = {
                                PrimaryButton("Create your first game", onCreateProject, icon = F2Icon.Add)
                            },
                        )
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = if (compact) 210.dp else 250.dp),
                            horizontalArrangement = Arrangement.spacedBy(Space.md),
                            verticalArrangement = Arrangement.spacedBy(Space.md),
                        ) {
                            items(state.projects, key = { it.id }) { project ->
                                ProjectCard(
                                    project = project,
                                    onClick = { state.openProject(project.id) },
                                    onMenu = { menuFor = project },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    menuFor?.let { project ->
        F2Dialog(title = project.displayName, onDismiss = { menuFor = null }, icon = F2Icon.Box) {
            MenuRow("Open project", F2Icon.Folder, {
                menuFor = null
                state.openProject(project.id)
            })
            MenuRow("Rename", F2Icon.Edit, {
                menuFor = null
                renameFor = project
            })
            MenuRow("Duplicate", F2Icon.Copy, {
                menuFor = null
                state.duplicateProject(project.id)
            })
            MenuRow("Delete", F2Icon.Trash, {
                menuFor = null
                deleteFor = project
            }, iconTint = f2d.danger)
        }
    }

    renameFor?.let { project ->
        var name by remember(project.id) { mutableStateOf(project.name) }
        F2Dialog(title = "Rename project", onDismiss = { renameFor = null }, icon = F2Icon.Edit) {
            TextFieldF2(
                value = name,
                onValueChange = { name = it },
                label = "Project name",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Space.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Spacer(Modifier.weight(1f))
                SecondaryButton("Cancel", { renameFor = null })
                PrimaryButton("Rename", {
                    state.renameProjectById(project.id, name)
                    renameFor = null
                }, enabled = name.isNotBlank())
            }
        }
    }

    deleteFor?.let { project ->
        F2Dialog(title = "Delete project?", onDismiss = { deleteFor = null }, icon = F2Icon.Warning) {
            Text(
                "'${project.displayName}' and all of its scenes and imported assets will be removed from this device. This cannot be undone.",
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                color = f2d.textSecondary,
            )
            Spacer(Modifier.height(Space.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Spacer(Modifier.weight(1f))
                SecondaryButton("Keep", { deleteFor = null })
                SecondaryButton("Delete", {
                    state.deleteProject(project.id)
                    deleteFor = null
                }, danger = true, icon = F2Icon.Trash)
            }
        }
    }
}

/**
 * One project card: painted thumbnail, name, metadata and an overflow menu.
 * The whole card opens the project, matching desktop engine dashboards.
 */
@Composable
private fun ProjectCard(project: ProjectSummary, onClick: () -> Unit, onMenu: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(f2d.surface)
            .border(1.dp, f2d.panelBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp)),
        ) {
            ProjectThumbnail(seed = project.id, name = project.displayName)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x66000000))
                    .clickable(onClick = onMenu)
                    .padding(3.dp),
            ) {
                Icon(F2Icon.More, size = 16.dp, tint = Color.White.copy(alpha = 0.85f))
            }
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MiniBadge("${project.sceneCount} scenes", F2Icon.Layers)
                if (project.assetCount > 0) MiniBadge("${project.assetCount} assets", F2Icon.Image)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                project.displayName,
                style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                color = f2d.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButtonF2(F2Icon.More, onClick = onMenu, size = 26.dp, iconSize = 15.dp)
        }
        Text(
            project.packageId,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(fontFamily = com.first2d.editor.design.First2DFonts.mono),
            color = f2d.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(F2Icon.Clock, size = 11.dp, tint = f2d.textTertiary)
            Spacer(Modifier.width(4.dp))
            Text(
                relativeTime(project.updatedAt),
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = f2d.textTertiary,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Open →",
                style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                color = f2d.accent,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun MiniBadge(text: String, icon: F2Icon) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0x88000000))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = 10.dp, tint = Color.White.copy(alpha = 0.8f))
        Spacer(Modifier.width(4.dp))
        Text(
            text,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.9f),
        )
    }
}

/**
 * Deterministic painted thumbnail. Projects without a screenshot get a
 * pleasing sky/terrain vignette unique to their id.
 */
@Composable
private fun ProjectThumbnail(seed: String, name: String) {
    val h = (seed.hashCode() and Int.MAX_VALUE)
    val hueShift = (h % 60).toFloat()
    val variant = h % 3
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val ht = size.height
        val top = Color.hsv((200f + hueShift) % 360f, 0.55f, if (variant == 2) 0.55f else 0.72f)
        val bottom = Color.hsv((195f + hueShift) % 360f, 0.28f, 0.96f)
        drawRect(Brush.verticalGradient(listOf(top, bottom)), size = size)

        // Sun.
        drawCircle(Color(0x40FFE9B0), radius = ht * 0.30f, center = Offset(w * 0.78f, ht * 0.26f))

        // Hills.
        val hillPath = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, ht * 0.86f)
            cubicTo(w * 0.22f, ht * 0.52f, w * 0.38f, ht * 0.86f, w * 0.58f, ht * 0.68f)
            cubicTo(w * 0.74f, ht * 0.54f, w * 0.88f, ht * 0.78f, w, ht * 0.66f)
            lineTo(w, ht)
            lineTo(0f, ht)
            close()
        }
        drawPath(hillPath, Color.hsv((160f + hueShift) % 360f, 0.36f, 0.48f))
        val nearest = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, ht * 0.92f)
            cubicTo(w * 0.3f, ht * 0.80f, w * 0.55f, ht * 0.98f, w, ht * 0.86f)
            lineTo(w, ht)
            lineTo(0f, ht)
            close()
        }
        drawPath(nearest, Color.hsv((120f + hueShift) % 360f, 0.42f, 0.38f))

        // A few platform blocks for "game" reading.
        drawRoundRect(
            Color(0xFF54A34E),
            Offset(w * 0.08f, ht * 0.72f),
            Size(w * 0.22f, ht * 0.07f),
            androidx.compose.ui.geometry.CornerRadius(3f),
        )
        drawRoundRect(
            Color(0xFF54A34E),
            Offset(w * 0.60f, ht * 0.58f),
            Size(w * 0.18f, ht * 0.07f),
            androidx.compose.ui.geometry.CornerRadius(3f),
        )
        // Coins.
        drawCircle(Color(0xFFFFC93C), ht * 0.035f, Offset(w * 0.68f, ht * 0.50f))
        drawCircle(Color(0xFFFFC93C), ht * 0.035f, Offset(w * 0.74f, ht * 0.50f))
        // Hero.
        drawCircle(Color(0xFF36283C), ht * 0.055f, Offset(w * 0.20f, ht * 0.60f))
        drawRoundRect(
            Color(0xFF4C8DF6),
            Offset(w * 0.185f, ht * 0.63f),
            Size(w * 0.03f, ht * 0.10f),
            androidx.compose.ui.geometry.CornerRadius(4f),
        )
        // Name watermark.
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color(0x55000000))),
            topLeft = Offset(0f, ht * 0.55f),
            size = Size(w, ht * 0.45f),
        )
    }
}

private fun relativeTime(timestamp: Long): String {
    if (timestamp <= 0L) return "never"
    val delta = System.currentTimeMillis() - timestamp
    val minutes = delta / 60_000
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "${minutes}m ago"
        minutes < 60 * 24 -> "${minutes / 60}h ago"
        minutes < 60 * 24 * 7 -> "${minutes / (60 * 24)}d ago"
        else -> SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(timestamp))
    }
}
