package com.first2d.editor.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.first2d.core.model.AssetInfo
import com.first2d.core.model.AssetKind
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.Icon
import com.first2d.editor.design.IconButtonF2
import com.first2d.editor.design.PanelTitle
import com.first2d.editor.design.Space
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState

/**
 * Horizontal asset strip under the viewport on wide layouts.
 *
 * Shows the assets used by the open scene first (so the art you need is one tap
 * away), then everything else, with quick access to the asset manager and the
 * image importer.
 */
@Composable
fun AssetStrip(
    state: EditorState,
    onOpenAssets: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val project = state.project ?: return
    val usedIds = state.scene?.objects
        ?.flatMap { obj -> obj.components.mapNotNull { (it as? com.first2d.core.model.Component.SpriteRenderer)?.assetId } }
        ?.toSet()
        ?: emptySet()
    val ordered = project.assets.sortedByDescending { it.id in usedIds }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .background(f2d.surface)
            .padding(horizontal = Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(58.dp)) {
            PanelTitle("Assets")
            Spacer(Modifier.height(2.dp))
            Text(
                "${project.assets.size}",
                style = MaterialTheme.typography.labelSmall,
                color = f2d.textTertiary,
            )
        }
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(ordered, key = { it.id }) { asset ->
                AssetTileSmall(asset, used = asset.id in usedIds)
            }
        }
        IconButtonF2(F2Icon.Add, onClick = onImport, contentDescription = "Import asset")
        IconButtonF2(F2Icon.Folder, onClick = onOpenAssets, contentDescription = "Open asset manager")
    }
}

@Composable
private fun AssetTileSmall(asset: AssetInfo, used: Boolean) {
    Column(
        modifier = Modifier.width(52.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(if (used) f2d.accentSoft else f2d.surfaceSunken)
                .border(
                    1.dp,
                    if (used) f2d.accent.copy(alpha = 0.55f) else f2d.panelBorder,
                    RoundedCornerShape(7.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (asset.kind == AssetKind.IMAGE) F2Icon.Image else F2Icon.Music,
                size = 18.dp,
                tint = when {
                    used -> f2d.accent
                    asset.isBuiltin -> f2d.warning
                    else -> f2d.textSecondary
                },
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            asset.name.substringBeforeLast('.').take(8),
            style = MaterialTheme.typography.labelSmall,
            color = if (used) f2d.textSecondary else f2d.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
