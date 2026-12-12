package com.first2d.editor.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.first2d.editor.design.First2DFonts
import com.first2d.editor.design.F2Icon
import com.first2d.editor.design.Icon
import com.first2d.editor.design.PrimaryButton
import com.first2d.editor.design.SecondaryButton
import com.first2d.editor.design.Space
import com.first2d.editor.design.StatusPill
import com.first2d.editor.design.drawIcon
import com.first2d.editor.design.f2d
import com.first2d.editor.state.EditorState
import kotlin.math.sin

/**
 * Welcome screen — the first thing a new user sees.
 *
 * A single confident action ("New game") plus "Open dashboard", on top of a
 * hand-drawn live animation of the engine's own rendering primitives: parallax
 * hills, a running hero silhouette made of the same shapes as the in-game
 * sprite. It communicates "this is a 2D engine" without a screenshots carousel.
 */
@Composable
fun WelcomeScreen(state: EditorState, onCreateProject: () -> Unit) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF0A0C11), Color(0xFF0D1220), Color(0xFF101A2C)),
                ),
            ),
    ) {
        WelcomeBackdrop(Modifier.fillMaxSize())

        val wide = maxWidth > 700.dp
        // Landscape phones are only ~360 dp tall; tighten the stack rather than
        // clipping the calls to action.
        val short = maxHeight < 460.dp
        Row(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(
                        horizontal = if (wide) 56.dp else 32.dp,
                        vertical = if (short) 18.dp else 40.dp,
                    ),
                verticalArrangement = if (short) Arrangement.Top else Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(size = 46.dp)
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(
                            "First2D",
                            style = androidx.compose.material3.MaterialTheme.typography.headlineLarge.copy(
                                fontFamily = First2DFonts.family,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.5).sp,
                            ),
                            color = f2d.textPrimary,
                        )
                        Text(
                            "ANDROID 2D GAME ENGINE",
                            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                            color = f2d.accent,
                            letterSpacing = 2.4.sp,
                        )
                    }
                }

                Spacer(Modifier.height(if (short) 16.dp else if (wide) 44.dp else 28.dp))

                Text(
                    buildAnnotatedString {
                        append("Make games\n")
                        withStyle(SpanStyle(color = f2d.accent)) { append("right on your phone.") }
                    },
                    style = androidx.compose.material3.MaterialTheme.typography.displayLarge.copy(
                        fontFamily = First2DFonts.family,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (short) 30.sp else if (wide) 52.sp else 40.sp,
                        lineHeight = if (short) 34.sp else if (wide) 58.sp else 46.sp,
                    ),
                    color = f2d.textPrimary,
                )
                Spacer(Modifier.height(if (short) 8.dp else 14.dp))
                Text(
                    "Lay out scenes, drop in sprites, wire simple events and press Play. " +
                        "First2D renders everything itself — no other game engine underneath.",
                    style = androidx.compose.material3.MaterialTheme.typography.bodyLarge,
                    color = f2d.textSecondary,
                    modifier = Modifier.width(if (wide) 440.dp else 360.dp),
                )

                Spacer(Modifier.height(if (short) 16.dp else 32.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrimaryButton(
                        text = "New game",
                        onClick = onCreateProject,
                        icon = F2Icon.Add,
                    )
                    SecondaryButton(
                        text = "Projects",
                        onClick = {
                            state.refreshProjects()
                            state.go(EditorState.Screen.Dashboard)
                        },
                        icon = F2Icon.Folder,
                    )
                }

                Spacer(Modifier.height(if (short) 16.dp else 36.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    FeatureChip("Scene editing", F2Icon.Layers)
                    FeatureChip("Platformer play", F2Icon.Play)
                    FeatureChip("Asset import", F2Icon.Image)
                }
            }

            if (wide) {
                Column(
                    modifier = Modifier
                        .weight(1.1f)
                        .fillMaxHeight()
                        .padding(end = 48.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PhonePreview()
                }
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!short) {
                StatusPill("Engine core online", f2d.success, icon = F2Icon.Success)
                Spacer(Modifier.width(8.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                "v0.1.0 · built for Android",
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = f2d.textTertiary,
            )
        }
    }
}

@Composable
private fun FeatureChip(label: String, icon: F2Icon) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, size = 14.dp, tint = f2d.textTertiary)
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
            color = f2d.textSecondary,
        )
    }
}

/** The First2D mark: a rounded tile with a play arrow split by a pixel line. */
@Composable
fun BrandMark(size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Brush.linearGradient(listOf(Color(0xFF6AA4FF), Color(0xFF3B6FE0)))),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size * 0.56f)) {
            val path = Path().apply {
                moveTo(this@Canvas.size.width * 0.18f, this@Canvas.size.height * 0.08f)
                lineTo(this@Canvas.size.width * 0.88f, this@Canvas.size.height * 0.5f)
                lineTo(this@Canvas.size.width * 0.18f, this@Canvas.size.height * 0.92f)
                close()
            }
            drawPath(path, Color.White)
            // A cut-out stripe hints at "layers".
            drawRect(
                Color(0x334C8DF6),
                topLeft = Offset(0f, this@Canvas.size.height * 0.44f),
                size = androidx.compose.ui.geometry.Size(this@Canvas.size.width, this@Canvas.size.height * 0.12f),
            )
        }
    }
}

/**
 * Animated background: gradient sky, parallax mountains and drifting clouds,
 * drawn with the canvas API — the same primitives the engine uses at runtime.
 */
@Composable
private fun WelcomeBackdrop(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "welcome")
    val drift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(26_000, easing = LinearEasing), RepeatMode.Restart),
        label = "cloudDrift",
    )
    Canvas(modifier) {
        val w = size.width
        val h = size.height

        // Sun glow.
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0x33FFD98A), Color.Transparent),
                center = Offset(w * 0.78f, h * 0.18f),
                radius = w * 0.35f,
            ),
            radius = w * 0.35f,
            center = Offset(w * 0.78f, h * 0.18f),
        )

        // Far ridge.
        drawParallaxRidge(w, h, 0.66f, Color(0xFF182233), 0.0f)
        drawParallaxRidge(w, h, 0.76f, Color(0xFF141C2B), 0.6f)
        drawParallaxRidge(w, h, 0.9f, Color(0xFF0F1622), 1.2f)

        // Clouds.
        for (i in 0 until 4) {
            val baseX = ((drift + i * 0.27f) % 1f) * (w + 400f) - 200f
            val y = h * (0.12f + i * 0.08f)
            drawCloud(baseX, y, 70f + i * 16f)
        }

        // Faint grid dots overlay.
        val step = 48f
        var x = 0f
        while (x < w) {
            var y = 0f
            while (y < h) {
                drawCircle(Color(0x0DFFFFFF), 1.4f, Offset(x, y))
                y += step
            }
            x += step
        }
    }
}

private fun DrawScope.drawParallaxRidge(w: Float, h: Float, baseY: Float, color: Color, phase: Float) {
    val path = Path()
    path.moveTo(0f, h)
    path.lineTo(0f, h * baseY)
    val steps = 24
    for (i in 0..steps) {
        val x = w * i / steps
        val t = i.toFloat() / steps + phase
        val y = h * baseY + sin(t * 6.2f) * h * 0.05f + sin(t * 2.1f) * h * 0.04f
        path.lineTo(x, y)
    }
    path.lineTo(w, h)
    path.close()
    drawPath(path, color)
}

private fun DrawScope.drawCloud(cx: Float, cy: Float, r: Float) {
    val paint = Brush.radialGradient(
        listOf(Color(0x26FFFFFF), Color(0x0AFFFFFF), Color.Transparent),
        center = Offset(cx, cy),
        radius = r * 1.6f,
    )
    drawCircle(paint, r * 1.6f, Offset(cx, cy))
    drawCircle(Color(0x14FFFFFF), r * 0.9f, Offset(cx - r * 0.7f, cy))
    drawCircle(Color(0x14FFFFFF), r * 1.1f, Offset(cx, cy - r * 0.2f))
    drawCircle(Color(0x14FFFFFF), r * 0.8f, Offset(cx + r * 0.8f, cy + r * 0.05f))
}

/** Small mock of the editor viewport used as welcome-screen hero art. */
@Composable
private fun PhonePreview() {
    val transition = rememberInfiniteTransition(label = "preview")
    val bob by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "bob",
    )
    Box(
        modifier = Modifier
            .width(440.dp)
            .height(250.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF0D1420))
            .padding(1.dp),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            // Sky
            drawRect(
                Brush.verticalGradient(listOf(Color(0xFF2C4C74), Color(0xFF7EA9CF), Color(0xFFCFE6F3))),
                size = size,
            )
            // Hills
            val hill = Path().apply {
                moveTo(0f, h * 0.72f)
                cubicTo(w * 0.2f, h * 0.55f, w * 0.35f, h * 0.8f, w * 0.55f, h * 0.66f)
                cubicTo(w * 0.7f, h * 0.56f, w * 0.85f, h * 0.74f, w, h * 0.62f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(hill, Color(0xFF4D7A6A))
            // Ground
            drawRect(Color(0xFF3A7D44), topLeft = Offset(0f, h * 0.82f), size = androidx.compose.ui.geometry.Size(w, h * 0.18f))
            drawRect(Color(0xFF6E4A2E), topLeft = Offset(0f, h * 0.86f), size = androidx.compose.ui.geometry.Size(w, h * 0.14f))
            // Platform
            drawRoundRect(
                Color(0xFF3A7D44),
                topLeft = Offset(w * 0.62f, h * 0.60f),
                size = androidx.compose.ui.geometry.Size(w * 0.22f, h * 0.05f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f),
            )
            // Coins
            for (i in 0 until 3) {
                drawCircle(
                    Color(0xFFFFC93C),
                    h * 0.028f,
                    Offset(w * (0.68f + i * 0.05f), h * (0.52f - sin(bob * Math.PI.toFloat()) * 4f)),
                )
            }
            // Hero silhouette
            val heroX = w * 0.28f
            val heroY = h * 0.79f
            drawCircle(Color(0xFF2A2233), h * 0.055f, Offset(heroX, heroY - h * 0.16f))
            drawRoundRect(
                Color(0xFF3B82F6),
                topLeft = Offset(heroX - w * 0.018f, heroY - h * 0.13f),
                size = androidx.compose.ui.geometry.Size(w * 0.036f, h * 0.10f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f),
            )
            drawRect(
                Color(0xFFE2574C),
                topLeft = Offset(heroX - w * 0.045f, heroY - h * 0.125f),
                size = androidx.compose.ui.geometry.Size(w * 0.04f, h * 0.03f),
            )
            // Selection outline
            drawRoundRect(
                Color(0xFF4C8DF6),
                topLeft = Offset(heroX - w * 0.035f, heroY - h * 0.22f),
                size = androidx.compose.ui.geometry.Size(w * 0.07f, h * 0.20f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(2f),
            )

            // Floating tool chrome.
            drawRoundRect(
                Color(0xCC12151C),
                topLeft = Offset(w * 0.04f, h * 0.05f),
                size = androidx.compose.ui.geometry.Size(w * 0.40f, h * 0.09f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
            )
            drawRoundRect(
                Color(0xCC12151C),
                topLeft = Offset(w * 0.62f, h * 0.05f),
                size = androidx.compose.ui.geometry.Size(w * 0.34f, h * 0.09f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(10f, 10f),
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(F2Icon.Layers, size = 12.dp, tint = Color(0xFF9BB4D6))
            Spacer(Modifier.width(6.dp))
            Text(
                "Meadow · Scene 1",
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = Color(0xFFB8C8DE),
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(F2Icon.Play, size = 11.dp, tint = Color(0xFF62E0A0))
            Spacer(Modifier.width(5.dp))
            Text(
                "Play",
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = Color(0xFF62E0A0),
            )
        }
    }
}
