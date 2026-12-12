package com.first2d.editor.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.first2d.core.model.AssetInfo
import com.first2d.core.model.AssetKind
import com.first2d.core.model.spriteRenderer
import com.first2d.editor.design.ConsoleLevel
import com.first2d.editor.design.Divider
import com.first2d.editor.design.EmptyState
import com.first2d.editor.design.F2Dialog
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.HintText
import com.first2d.editor.design.Icon
import com.first2d.editor.design.IconButtonF2
import com.first2d.editor.design.IconTile
import com.first2d.editor.design.MenuRow
import com.first2d.editor.design.PanelTitle
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.Space
import com.first2d.editor.design.StatusPill
import com.first2d.editor.design.TextFieldF2
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Asset manager: import, preview, rename and delete project assets.
 *
 * Thumbnails render through the same [com.first2d.renderer.art.BuiltinArt]
 * cache the game uses, so the preview matches the sprite exactly. Imported
 * files are decoded off the UI thread and cached; audio files appear with a
 * waveform-style tile (playback arrives with the audio system milestone).
 */
@Composable
fun AssetManagerScreen(
    state: EditorState,
    onBack: () -> Unit,
    onImportImage: () -> Unit,
    thumbnails: (AssetInfo) -> Bitmap?,
) {
    val project = state.project
    if (project == null) {
        EmptyState(F2Icon.Folder, "No project open", "Open a project to manage its assets.", Modifier.fillMaxSize())
        return
    }
    var selected by remember { mutableStateOf<AssetInfo?>(null) }
    var query by remember { mutableStateOf("") }

    var renameTarget by remember { mutableStateOf<AssetInfo?>(null) }
    var deleteTarget by remember { mutableStateOf<AssetInfo?>(null) }

    Row(Modifier.fillMaxSize().background(f2d.canvas)) {
        Column(Modifier.fillMaxHeight().weight(1f)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth().height(52.dp).background(f2d.toolbar).padding(horizontal = Space.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButtonF2(F2Icon.Back, onClick = onBack, contentDescription = "Back")
                Spacer(Modifier.width(Space.sm))
                Icon(F2Icon.Image, size = 16.dp, tint = f2d.accent)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Assets", style = MaterialTheme.typography.titleLarge, color = f2d.textPrimary)
                    Text(
                        "${project.assets.size} files · imported art lives inside the project",
                        style = MaterialTheme.typography.labelSmall,
                        color = f2d.textTertiary,
                    )
                }
                PrimaryButton("Import image", onImportImage, icon = F2Icon.Add)
            }
            Divider()
            Row(Modifier.fillMaxWidth().padding(Space.md), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(260.dp)) {
                    TextFieldF2(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = "Search assets…",
                        textStyle = MaterialTheme.typography.bodySmall,
                    )
                }
                Spacer(Modifier.width(Space.sm))
                StatusPill("${project.assets.count { it.kind == AssetKind.IMAGE }} images", f2d.accent, icon = F2Icon.Image)
                Spacer(Modifier.width(6.dp))
                StatusPill("${project.assets.count { it.kind == AssetKind.AUDIO }} audio", f2d.warning, icon = F2Icon.Music)
                Spacer(Modifier.width(6.dp))
                StatusPill("${project.assets.count { it.isBuiltin }} built-in", f2d.textSecondary, icon = F2Icon.Sparkle)
                Spacer(Modifier.weight(1f))
            }
            val filtered = project.assets.filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
            if (filtered.isEmpty()) {
                EmptyState(
                    F2Icon.Image,
                    "No assets match",
                    "Import a PNG/JPG to use it as a sprite, or clear the search.",
                    Modifier.fillMaxSize(),
                    action = { PrimaryButton("Import image", onImportImage, icon = F2Icon.Add) },
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(128.dp),
                    horizontalArrangement = Arrangement.spacedBy(Space.sm),
                    verticalArrangement = Arrangement.spacedBy(Space.sm),
                    modifier = Modifier.fillMaxSize().padding(horizontal = Space.md),
                ) {
                    items(filtered, key = { it.id }) { asset ->
                        AssetCard(
                            asset = asset,
                            selected = selected?.id == asset.id,
                            usageCount = project.scenes.sumOf { scene ->
                                scene.objects.count { obj -> obj.spriteRenderer()?.assetId == asset.id }
                            },
                            onClick = { selected = asset },
                            onThumbnail = {},
                        )
                    }
                }
            }
        }

        // Right details panel
        Column(
            Modifier.width(270.dp).fillMaxHeight().background(f2d.surface).border(1.dp, f2d.panelBorder),
        ) {
            Row(
                Modifier.fillMaxWidth().height(38.dp).background(f2d.toolbar).padding(horizontal = Space.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PanelTitle("Details")
            }
            Divider()
            val asset = selected
            if (asset == null) {
                EmptyState(
                    F2Icon.Search,
                    "Nothing selected",
                    "Pick an asset to preview it and see where it is used.",
                    Modifier.fillMaxWidth().padding(top = Space.xl),
                )
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(Space.md)) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.4f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(f2d.surfaceSunken)
                            .border(1.dp, f2d.panelBorder, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        AssetThumbnail(asset, thumbnails, onReady = {})
                    }
                    Spacer(Modifier.height(Space.md))
                    Text(asset.name, style = MaterialTheme.typography.titleSmall, color = f2d.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill(
                            if (asset.kind == AssetKind.IMAGE) "Image" else "Audio",
                            if (asset.kind == AssetKind.IMAGE) f2d.accent else f2d.warning,
                            icon = if (asset.kind == AssetKind.IMAGE) F2Icon.Image else F2Icon.Music,
                        )
                        if (asset.isBuiltin) {
                            StatusPill("Built-in", f2d.textSecondary, icon = F2Icon.Lock)
                        } else {
                            StatusPill("Imported", f2d.success, icon = F2Icon.Check)
                        }
                    }
                    Spacer(Modifier.height(Space.md))
                    Divider()
                    DetailRow("Width", if (asset.width > 0) "${asset.width}px" else "—")
                    DetailRow("Height", if (asset.height > 0) "${asset.height}px" else "—")
                    DetailRow("Size", if (asset.sizeBytes > 0) "${asset.sizeBytes / 1024} KB" else "—")
                    DetailRow("Source", if (asset.isBuiltin) "Generated" else asset.source)
                    DetailRow(
                        "Used in",
                        "${project.scenes.sumOf { scene -> scene.objects.count { it.spriteRenderer()?.assetId == asset.id } }} objects",
                    )
                    Spacer(Modifier.height(Space.md))
                    if (!asset.isBuiltin) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SecondaryButton("Rename", { renameTarget = asset }, modifier = Modifier.weight(1f), icon = F2Icon.Edit)
                            SecondaryButton("Delete", { deleteTarget = asset }, modifier = Modifier.weight(1f), danger = true, icon = F2Icon.Trash)
                        }
                    } else {
                        HintText("Built-in art is generated by the engine and cannot be modified.")
                    }
                }
            }
        }
    }

    renameTarget?.let { asset ->
        var name by remember(asset.id) { mutableStateOf(asset.name) }
        F2Dialog(title = "Rename asset", onDismiss = { renameTarget = null }, icon = F2Icon.Edit) {
            TextFieldF2(value = name, onValueChange = { name = it }, label = "File name")
            Spacer(Modifier.height(Space.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Spacer(Modifier.weight(1f))
                SecondaryButton("Cancel", { renameTarget = null })
                PrimaryButton("Rename", {
                    state.renameAsset(asset.id, name)
                    selected = state.project?.assetById(asset.id)
                    renameTarget = null
                }, enabled = name.isNotBlank())
            }
        }
    }
    deleteTarget?.let { asset ->
        F2Dialog(title = "Delete asset?", onDismiss = { deleteTarget = null }, icon = F2Icon.Warning) {
            Text(
                "'${asset.name}' will be removed. Sprites still referencing it fall back to colored rectangles.",
                style = MaterialTheme.typography.bodyMedium,
                color = f2d.textSecondary,
            )
            Spacer(Modifier.height(Space.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                Spacer(Modifier.weight(1f))
                SecondaryButton("Keep", { deleteTarget = null })
                SecondaryButton("Delete", {
                    state.deleteAsset(asset.id)
                    if (selected?.id == asset.id) selected = null
                    deleteTarget = null
                }, danger = true, icon = F2Icon.Trash)
            }
        }
    }
}

@Composable
private fun AssetCard(
    asset: AssetInfo,
    selected: Boolean,
    usageCount: Int,
    onClick: () -> Unit,
    onThumbnail: () -> Unit,
) {
    Column(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) f2d.accentSoft else f2d.surface)
            .border(
                1.dp,
                if (selected) f2d.accent.copy(alpha = 0.6f) else f2d.panelBorder,
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(7.dp))
                .background(f2d.surfaceSunken),
            contentAlignment = Alignment.Center,
        ) {
            AssetThumbnail(asset, { null }, onThumbnail, fill = true)
            if (usageCount > 0) {
                Text(
                    "$usageCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = f2d.textPrimary,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(f2d.accent)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            asset.name,
            style = MaterialTheme.typography.labelMedium,
            color = f2d.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            when {
                asset.isBuiltin -> "Built-in"
                asset.width > 0 -> "${asset.width}×${asset.height}"
                else -> "Imported"
            },
            style = MaterialTheme.typography.labelSmall,
            color = f2d.textTertiary,
        )
    }
}

/**
 * Paints one asset preview. Built-in art comes from the shared procedural cache;
 * imported images use the app-provided thumbnail loader.
 */
@Composable
private fun AssetThumbnail(
    asset: AssetInfo,
    thumbnails: (AssetInfo) -> Bitmap?,
    onReady: () -> Unit,
    fill: Boolean = false,
) {
    if (asset.kind == AssetKind.AUDIO) {
        AudioTile(fill)
        return
    }
    // Built-in art is generated synchronously from the cache; imported images
    // come from the app's pre-decoded thumbnail loader.
    val bitmap = remember(asset.id, asset.source) { thumbnails(asset) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = asset.name,
            contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
            modifier = if (fill) Modifier.fillMaxSize() else Modifier.fillMaxSize().padding(8.dp),
        )
    } else {
        Icon(
            if (asset.kind == AssetKind.IMAGE) F2Icon.Image else F2Icon.Music,
            size = if (fill) 22.dp else 40.dp,
            tint = if (asset.isBuiltin) f2d.warning else f2d.textTertiary,
        )
    }
}

/** Simple waveform placeholder for audio assets. */
@Composable
private fun AudioTile(fill: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize().padding(if (fill) 10.dp else 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val heights = listOf(6, 14, 22, 10, 18, 26, 12, 20, 8, 16, 24, 10)
            for (i in 0 until if (fill) 6 else 10) {
                Box(
                    Modifier
                        .weight(1f)
                        .height((heights[i % heights.size] * (if (fill) 0.7f else 1.1f)).dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(f2d.warning.copy(alpha = 0.7f)),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Icon(F2Icon.Music, size = if (fill) 14.dp else 22.dp, tint = f2d.warning)
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary, modifier = Modifier.width(70.dp))
        Text(
            value,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = com.first2d.editor.design.First2DFonts.mono),
            color = f2d.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
