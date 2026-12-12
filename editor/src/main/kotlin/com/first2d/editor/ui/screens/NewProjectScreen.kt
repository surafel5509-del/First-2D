package com.first2d.editor.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.first2d.core.model.Ids
import com.first2d.editor.design.Banner
import com.first2d.editor.design.Divider
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.HintText
import com.first2d.editor.design.Icon
import com.first2d.editor.design.IconButtonF2
import com.first2d.editor.design.IconTile
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.Space
import com.first2d.editor.design.StatusPill
import com.first2d.editor.design.TextFieldF2
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState

/**
 * New project screen (also used from the dashboard).
 *
 * Two delivery paths — the built-in demo or an empty level — plus name and
 * package id. Validation is live and explains exactly what to fix, which
 * matters on a phone keyboard where retyping an id is painful.
 *
 * Package ids are auto-suggested from the project name and only become manual
 * when the user edits them, so beginners never have to think about reverse
 * domain names.
 */
@Composable
fun NewProjectScreen(state: EditorState, onCancel: () -> Unit) {
    var name by remember { mutableStateOf("My first game") }
    var packageId by remember { mutableStateOf("com.first2d.myfirstgame") }
    var packageTouched by remember { mutableStateOf(false) }
    var useStarter by remember { mutableStateOf(true) }
    var template by remember { mutableStateOf(com.first2d.core.demo.GameTemplate.default) }

    val slug = name.lowercase().filter { it.isLetterOrDigit() }.take(24).ifBlank { "game" }
    val suggestedPackage = "com.first2d.$slug"
    val effectivePackage = if (packageTouched) packageId else suggestedPackage
    val packageValid = Ids.isValidPackageId(effectivePackage)
    val nameValid = name.trim().isNotEmpty() && name.length <= 32

    Row(Modifier.fillMaxSize().background(f2d.canvas)) {
        // Left summary panel.
        Column(
            modifier = Modifier
                .width(300.dp)
                .fillMaxHeight()
                .background(f2d.surface)
                .verticalScroll(rememberScrollState())
                .padding(Space.xl),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButtonF2(F2Icon.Back, onClick = onCancel, contentDescription = "Back")
                Spacer(Modifier.width(Space.xs))
                Column {
                    Text("New game", style = MaterialTheme.typography.headlineSmall, color = f2d.textPrimary)
                    Text("Set up the basics", style = MaterialTheme.typography.bodySmall, color = f2d.textSecondary)
                }
            }
            Spacer(Modifier.height(Space.xl))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF1D3557), Color(0xFF457B9D), Color(0xFFA8DADC)))),
            ) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(46.dp)
                        .background(Color(0xFF3A7D44)),
                )
                Row(Modifier.align(Alignment.TopStart).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(F2Icon.Sparkle, size = 13.dp, tint = Color.White.copy(alpha = 0.9f))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        template.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                }
            }
            Spacer(Modifier.height(Space.md))
            Text(
                template.blurb,
                style = MaterialTheme.typography.bodySmall,
                color = f2d.textSecondary,
            )
            Spacer(Modifier.height(6.dp))
            StatusPill(template.difficulty, f2d.accent, icon = F2Icon.Star)
            Spacer(Modifier.height(Space.lg))
            Banner(
                text = "Projects are stored privately on this device and saved automatically.",
                color = f2d.info,
                icon = F2Icon.Lock,
            )
        }

        // Form.
        Column(Modifier.weight(1f).fillMaxHeight().padding(Space.xl)) {
            Text("Game details", style = MaterialTheme.typography.headlineSmall, color = f2d.textPrimary)
            Spacer(Modifier.height(Space.lg))

            TextFieldF2(
                value = name,
                onValueChange = { name = it },
                label = "Game name",
                placeholder = "My first game",
                modifier = Modifier.fillMaxWidth(),
                isError = !nameValid,
            )
            if (!nameValid) {
                Spacer(Modifier.height(4.dp))
                HintText("Give the game a name of up to 32 characters.", color = f2d.danger)
            }
            Spacer(Modifier.height(Space.md))

            TextFieldF2(
                value = effectivePackage,
                onValueChange = {
                    packageId = it
                    packageTouched = true
                },
                label = "Package id (used when exporting an APK)",
                placeholder = "com.yourname.game",
                modifier = Modifier.fillMaxWidth(),
                isError = !packageValid,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = com.first2d.editor.design.First2DFonts.mono),
            )
            Spacer(Modifier.height(4.dp))
            if (packageValid) {
                HintText("Unique app id. Letters, digits and dots; each dot-separated part starts with a letter.")
            } else {
                HintText("Invalid: use at least two parts, e.g. com.studio.game", color = f2d.danger)
            }
            Spacer(Modifier.height(Space.lg))

            Text("Template", style = MaterialTheme.typography.titleSmall, color = f2d.textPrimary)
            Spacer(Modifier.height(4.dp))
            HintText("Every template is a complete, playable level — not a mockup. Pick one, press Play, then take it apart.")
            Spacer(Modifier.height(Space.sm))
            // Two columns of template cards; each is a real project factory.
            Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                for (row in com.first2d.core.demo.GameTemplate.entries.chunked(2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                        for (option in row) {
                            TemplateCard(
                                template = option,
                                selected = template == option,
                                onClick = {
                                    template = option
                                    useStarter = option == com.first2d.core.demo.GameTemplate.MEADOW
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(
                    if (nameValid && packageValid) "Ready to create" else "Check the fields",
                    if (nameValid && packageValid) f2d.success else f2d.warning,
                    icon = if (nameValid && packageValid) F2Icon.Success else F2Icon.Warning,
                )
                Spacer(Modifier.weight(1f))
                SecondaryButton("Cancel", onCancel)
                Spacer(Modifier.width(Space.sm))
                PrimaryButton(
                    "Create game",
                    onClick = {
                        state.createProject(
                            name = name.trim(),
                            useStarterScene = useStarter,
                            packageId = effectivePackage,
                            template = template,
                        )
                    },
                    enabled = nameValid && packageValid,
                    icon = F2Icon.Plus,
                )
            }
        }
    }
}

@Composable
private fun StartOption(
    title: String,
    subtitle: String,
    icon: F2Icon,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) f2d.accentSoft else f2d.surface)
            .border(
                1.dp,
                if (selected) f2d.accent.copy(alpha = 0.7f) else f2d.panelBorder,
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, size = 22.dp, tint = if (selected) f2d.accent else f2d.textSecondary)
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = f2d.textPrimary, maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = f2d.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selected) Icon(F2Icon.Check, size = 16.dp, tint = f2d.accent)
    }
}

/** A selectable project template card. */
@Composable
private fun TemplateCard(
    template: com.first2d.core.demo.GameTemplate,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) f2d.accentSoft else f2d.surfaceRaised)
            .border(
                1.dp,
                if (selected) f2d.accent.copy(alpha = 0.7f) else f2d.panelBorder,
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(Space.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(
                when (template) {
                    com.first2d.core.demo.GameTemplate.BLANK -> F2Icon.Box
                    com.first2d.core.demo.GameTemplate.MEADOW -> F2Icon.Sparkle
                    com.first2d.core.demo.GameTemplate.DUNGEON -> F2Icon.Location
                    com.first2d.core.demo.GameTemplate.RUNNER -> F2Icon.Forward
                },
                if (selected) f2d.accent else f2d.textSecondary,
                size = 26.dp,
                iconSize = 13.dp,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                template.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (selected) f2d.accent else f2d.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            template.blurb,
            style = MaterialTheme.typography.labelSmall,
            color = f2d.textTertiary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
