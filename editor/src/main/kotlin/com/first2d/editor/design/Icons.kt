package com.first2d.editor.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * First2D's icon set, drawn with vectors on a 24×24 grid.
 *
 * Hand-drawn rather than imported: keeps the APK small, keeps stroke weight and
 * corner radii perfectly consistent across every icon, and lets the visual
 * language (rounded terminals, 1.8 dp strokes) match the rest of the product.
 * All icons are decorative unless a [contentDescription] is passed through the
 * component that hosts them.
 */
enum class F2Icon {
    // Navigation / project
    Play, Pause, Stop, Restart, Add, Close, More, Search, Back, Forward,
    Folder, Save, Undo, Redo, Home, Settings, Trash, Copy, Edit, Export, Check,
    // Tools
    Cursor, Hand, Rotate, Scale, ZoomIn, ZoomOut, Fit, Grid, Snap, Layers,
    // Content
    Sprite, Image, Music, Code, Box, Bolt, Puzzle, Eye, EyeOff, Lock, Unlock,
    ArrowUp, ArrowDown, ArrowLeft, ArrowRight, ChevronDown, ChevronRight,
    // Status
    Info, Warning, Error, Success, Sparkle, Phone, Palette, Camera, Node,
    Location, Clock, Star, Plus, Minus, Keyboard, Touch,
}

/** Draws [icon] as a vector path. Sizes default to 20 dp. */
@Composable
fun Icon(
    icon: F2Icon,
    modifier: Modifier = Modifier,
    tint: Color = f2d.textPrimary,
    size: Dp = 20.dp,
    contentDescription: String? = null,
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Canvas(modifier = modifier.then(semanticsModifier).size(size)) {
        drawIcon(icon, tint)
    }
}

/**
 * Draws an icon into the current canvas; the 24 unit grid is scaled to the
 * canvas bounds so any size stays crisp.
 */
fun DrawScope.drawIcon(icon: F2Icon, tint: Color, alpha: Float = 1f) {
    val s = size.minDimension / 24f
    val strokeWidth = 1.9f * s
    val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val color = tint.copy(alpha = tint.alpha * alpha)

    fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
        drawLine(color, Offset(x1 * s, y1 * s), Offset(x2 * s, y2 * s), strokeWidth, StrokeCap.Round)

    fun poly(vararg points: Float, close: Boolean = false, filled: Boolean = false) {
        val path = Path()
        path.moveTo(points[0] * s, points[1] * s)
        var i = 2
        while (i < points.size) {
            path.lineTo(points[i] * s, points[i + 1] * s)
            i += 2
        }
        if (close) path.close()
        if (filled) drawPath(path, color) else drawPath(path, color, style = stroke)
    }

    fun circle(cx: Float, cy: Float, r: Float, filled: Boolean = false) {
        val radius = r * s
        if (filled) {
            drawCircle(color, radius, Offset(cx * s, cy * s))
        } else {
            drawCircle(color, radius, Offset(cx * s, cy * s), style = stroke)
        }
    }

    fun rect(x: Float, y: Float, w: Float, h: Float, radius: Float = 2f, filled: Boolean = false) {
        if (filled) {
            drawRoundRect(
                color, Offset(x * s, y * s), Size(w * s, h * s), CornerRadius(radius * s),
            )
        } else {
            drawRoundRect(
                color, Offset(x * s, y * s), Size(w * s, h * s), CornerRadius(radius * s), style = stroke,
            )
        }
    }

    fun arc(x: Float, y: Float, w: Float, h: Float, start: Float, sweep: Float) {
        drawArc(
            color, start, sweep, useCenter = false,
            topLeft = Offset(x * s, y * s), size = Size(w * s, h * s), style = stroke,
        )
    }

    when (icon) {
        F2Icon.Play -> poly(8f, 5.5f, 19f, 12f, 8f, 18.5f, close = true, filled = true)
        F2Icon.Pause -> {
            rect(7f, 5f, 3.6f, 14f, 1.4f, filled = true)
            rect(13.4f, 5f, 3.6f, 14f, 1.4f, filled = true)
        }
        F2Icon.Stop -> rect(6.5f, 6.5f, 11f, 11f, 2f, filled = true)
        F2Icon.Restart -> {
            arc(5f, 5f, 14f, 14f, 40f, 290f)
            poly(17.6f, 5.2f, 19.4f, 9.4f, 15.2f, 8.6f, close = true, filled = true)
        }
        F2Icon.Add, F2Icon.Plus -> {
            line(12f, 5.5f, 12f, 18.5f)
            line(5.5f, 12f, 18.5f, 12f)
        }
        F2Icon.Minus -> line(5.5f, 12f, 18.5f, 12f)
        F2Icon.Close -> {
            line(6.5f, 6.5f, 17.5f, 17.5f)
            line(17.5f, 6.5f, 6.5f, 17.5f)
        }
        F2Icon.More -> {
            circle(6f, 12f, 1.6f, filled = true)
            circle(12f, 12f, 1.6f, filled = true)
            circle(18f, 12f, 1.6f, filled = true)
        }
        F2Icon.Search -> {
            circle(10.5f, 10.5f, 5.4f)
            line(14.6f, 14.6f, 19f, 19f)
        }
        F2Icon.Back -> poly(14.5f, 5.5f, 8f, 12f, 14.5f, 18.5f)
        F2Icon.Forward -> poly(9.5f, 5.5f, 16f, 12f, 9.5f, 18.5f)
        F2Icon.Folder -> {
            poly(3.5f, 7.5f, 9f, 7.5f, 10.6f, 9.4f, 20.5f, 9.4f, 20.5f, 18f, 3.5f, 18f, close = true)
            line(3.5f, 11f, 20.5f, 11f)
        }
        F2Icon.Save -> {
            poly(4.5f, 4.5f, 17f, 4.5f, 19.5f, 7f, 19.5f, 19.5f, 4.5f, 19.5f, close = true)
            rect(8f, 4.5f, 8f, 5f, 0.8f)
            rect(7.5f, 13f, 9f, 6.5f, 1f)
        }
        F2Icon.Undo -> {
            arc(5.5f, 7f, 13f, 11f, 0f, 220f)
            poly(3.4f, 7.6f, 8.4f, 6.6f, 6.4f, 11.2f, close = true, filled = true)
        }
        F2Icon.Redo -> {
            arc(5.5f, 7f, 13f, 11f, -40f, 220f)
            poly(20.6f, 7.6f, 15.6f, 6.6f, 17.6f, 11.2f, close = true, filled = true)
        }
        F2Icon.Home -> {
            poly(4f, 11f, 12f, 4f, 20f, 11f)
            poly(6f, 10f, 6f, 19.5f, 18f, 19.5f, 18f, 10f)
            rect(10f, 14.5f, 4f, 5f, 0.8f)
        }
        F2Icon.Settings -> {
            circle(12f, 12f, 3.2f)
            for (i in 0 until 8) {
                val angle = Math.toRadians((i * 45).toDouble())
                val c = Math.cos(angle).toFloat()
                val sn = Math.sin(angle).toFloat()
                line(12f + c * 6f, 12f + sn * 6f, 12f + c * 8.6f, 12f + sn * 8.6f)
            }
        }
        F2Icon.Trash -> {
            line(4.5f, 7f, 19.5f, 7f)
            poly(7f, 7f, 8.2f, 20f, 15.8f, 20f, 17f, 7f)
            poly(9.5f, 7f, 10f, 4.5f, 14f, 4.5f, 14.5f, 7f)
            line(10.5f, 10.5f, 10.8f, 16.5f)
            line(13.5f, 10.5f, 13.2f, 16.5f)
        }
        F2Icon.Copy -> {
            rect(8.5f, 8.5f, 11.5f, 11.5f, 2f)
            poly(15.5f, 8.5f, 15.5f, 4.5f, 4.5f, 4.5f, 4.5f, 15.5f, 8.5f, 15.5f)
        }
        F2Icon.Edit -> {
            poly(4.5f, 19.5f, 5.6f, 15f, 15.5f, 5.1f, 18.9f, 8.5f, 9f, 18.4f, close = true)
            line(13.8f, 6.8f, 17.2f, 10.2f)
        }
        F2Icon.Export -> {
            poly(5f, 14f, 5f, 19.5f, 19f, 19.5f, 19f, 14f)
            line(12f, 4.5f, 12f, 14.5f)
            poly(8f, 8.5f, 12f, 4.5f, 16f, 8.5f)
        }
        F2Icon.Check -> poly(5f, 12.5f, 10f, 17.5f, 19.5f, 6.8f)
        F2Icon.Cursor -> {
            poly(6f, 4.5f, 18f, 11.6f, 12.6f, 13.4f, 10.2f, 19.4f, close = true, filled = true)
        }
        F2Icon.Hand -> {
            poly(7.5f, 12f, 7.5f, 7.2f)
            poly(10.4f, 11f, 10.4f, 5.4f)
            poly(13.4f, 11f, 13.4f, 5.8f)
            poly(16.4f, 11.4f, 16.4f, 8f)
            poly(7.5f, 10.5f, 5.6f, 12f, 8.4f, 19f, 16.4f, 19f, 16.4f, 11f)
        }
        F2Icon.Rotate -> {
            arc(5f, 5f, 14f, 14f, 90f, 300f)
            poly(5f, 5.5f, 9f, 4.8f, 6.6f, 8.6f, close = true, filled = true)
        }
        F2Icon.Scale -> {
            rect(4.5f, 4.5f, 9f, 9f, 1.6f)
            rect(13.5f, 12.5f, 6f, 6f, 1.6f)
            line(15f, 9.5f, 19.5f, 5f)
            poly(19.5f, 9f, 19.5f, 5f, 15.5f, 5f)
        }
        F2Icon.ZoomIn -> {
            circle(10.5f, 10.5f, 5.4f)
            line(14.6f, 14.6f, 19f, 19f)
            line(8f, 10.5f, 13f, 10.5f)
            line(10.5f, 8f, 10.5f, 13f)
        }
        F2Icon.ZoomOut -> {
            circle(10.5f, 10.5f, 5.4f)
            line(14.6f, 14.6f, 19f, 19f)
            line(8f, 10.5f, 13f, 10.5f)
        }
        F2Icon.Fit -> {
            poly(4.5f, 9f, 4.5f, 4.5f, 9f, 4.5f)
            poly(15f, 4.5f, 19.5f, 4.5f, 19.5f, 9f)
            poly(19.5f, 15f, 19.5f, 19.5f, 15f, 19.5f)
            poly(9f, 19.5f, 4.5f, 19.5f, 4.5f, 15f)
            rect(9f, 9f, 6f, 6f, 1.2f)
        }
        F2Icon.Grid -> {
            for (i in 1 until 3) {
                line(4.5f + i * 5f, 4.5f, 4.5f + i * 5f, 19.5f)
                line(4.5f, 4.5f + i * 5f, 19.5f, 4.5f + i * 5f)
            }
            rect(4.5f, 4.5f, 15f, 15f, 2f)
        }
        F2Icon.Snap -> {
            poly(4.5f, 13f, 9f, 7f, 15f, 7f, 19.5f, 13f)
            line(9f, 7f, 9f, 3.5f)
            line(15f, 7f, 15f, 3.5f)
            circle(9f, 3.5f, 1.4f, filled = true)
            circle(15f, 3.5f, 1.4f, filled = true)
            line(4.5f, 17.5f, 19.5f, 17.5f)
            line(12f, 13f, 12f, 21f)
        }
        F2Icon.Layers -> {
            poly(12f, 3.5f, 20.5f, 8f, 12f, 12.5f, 3.5f, 8f, close = true)
            poly(3.5f, 12.5f, 12f, 17f, 20.5f, 12.5f)
            poly(3.5f, 16.5f, 12f, 21f, 20.5f, 16.5f)
        }
        F2Icon.Sprite -> {
            rect(4f, 4f, 16f, 16f, 2.4f)
            circle(9f, 9f, 1.6f, filled = true)
            poly(5f, 18f, 10f, 12.5f, 13f, 15.5f, 16f, 12f, 19.5f, 16f)
        }
        F2Icon.Image -> {
            rect(3.5f, 5.5f, 17f, 13f, 2f)
            poly(5.5f, 16f, 10f, 11f, 13f, 14f, 15.5f, 11.5f, 18.5f, 15f)
            circle(16f, 9f, 1.4f, filled = true)
        }
        F2Icon.Music -> {
            line(10f, 17.5f, 10f, 6f)
            line(10f, 6f, 18f, 4.5f)
            line(18f, 4.5f, 18f, 15f)
            circle(7.6f, 17.8f, 2.5f, filled = true)
            circle(15.6f, 15.4f, 2.5f, filled = true)
        }
        F2Icon.Code -> poly(8.5f, 6.5f, 3f, 12f, 8.5f, 17.5f)
        F2Icon.Box -> {
            poly(12f, 3.5f, 20.5f, 7.6f, 20.5f, 16.4f, 12f, 20.5f, 3.5f, 16.4f, 3.5f, 7.6f, close = true)
            poly(3.5f, 7.6f, 12f, 11.8f, 20.5f, 7.6f)
            line(12f, 11.8f, 12f, 20.5f)
        }
        F2Icon.Bolt -> poly(13f, 3f, 6f, 13.5f, 11.5f, 13.5f, 10.5f, 21f, 18f, 10f, 12.5f, 10f, close = true, filled = true)
        F2Icon.Puzzle -> {
            poly(
                6f, 4.5f, 12f, 4.5f, 12f, 7.5f, 14f, 7.5f, 14f, 5.5f, 19f, 5.5f, 19f, 11f, 16.5f, 11f,
                16.5f, 13f, 19f, 13f, 19f, 19f, 4.5f, 19f, 4.5f, 13f, 6.6f, 13f, 6.6f, 11f, 4.5f, 11f,
                4.5f, 6.5f, 6f, 6f, close = true,
            )
        }
        F2Icon.Eye -> {
            poly(2.5f, 12f, 7f, 7f, 12f, 5.5f, 17f, 7f, 21.5f, 12f)
            poly(2.5f, 12f, 7f, 17f, 12f, 18.5f, 17f, 17f, 21.5f, 12f)
            circle(12f, 12f, 2.6f)
        }
        F2Icon.EyeOff -> {
            poly(2.5f, 12f, 7f, 7f, 12f, 5.5f, 17f, 7f, 21.5f, 12f)
            poly(2.5f, 12f, 7f, 17f, 12f, 18.5f, 17f, 17f, 21.5f, 12f)
            line(4f, 20f, 20f, 4f)
        }
        F2Icon.Lock -> {
            rect(5f, 10.5f, 14f, 10f, 2f)
            arc(7.8f, 4f, 8.4f, 9f, 180f, 180f)
            circle(12f, 15.5f, 1.5f, filled = true)
        }
        F2Icon.Unlock -> {
            rect(5f, 10.5f, 14f, 10f, 2f)
            arc(7.8f, 3f, 8.4f, 9f, 180f, 180f)
            line(16.2f, 7.5f, 16.2f, 10.5f)
            circle(12f, 15.5f, 1.5f, filled = true)
        }
        F2Icon.ArrowUp -> {
            line(12f, 19f, 12f, 5.5f)
            poly(7.5f, 10f, 12f, 5.5f, 16.5f, 10f)
        }
        F2Icon.ArrowDown -> {
            line(12f, 5f, 12f, 18.5f)
            poly(7.5f, 14f, 12f, 18.5f, 16.5f, 14f)
        }
        F2Icon.ArrowLeft -> {
            line(19f, 12f, 5.5f, 12f)
            poly(10f, 7.5f, 5.5f, 12f, 10f, 16.5f)
        }
        F2Icon.ArrowRight -> {
            line(5f, 12f, 18.5f, 12f)
            poly(14f, 7.5f, 18.5f, 12f, 14f, 16.5f)
        }
        F2Icon.ChevronDown -> poly(7f, 10f, 12f, 15f, 17f, 10f)
        F2Icon.ChevronRight -> poly(10f, 7f, 15f, 12f, 10f, 17f)
        F2Icon.Info -> {
            circle(12f, 12f, 8.5f)
            line(12f, 11f, 12f, 16.5f)
            circle(12f, 8f, 1.1f, filled = true)
        }
        F2Icon.Warning -> {
            poly(12f, 3.8f, 21f, 19.5f, 3f, 19.5f, close = true)
            line(12f, 9f, 12f, 14f)
            circle(12f, 16.8f, 1.05f, filled = true)
        }
        F2Icon.Error -> {
            circle(12f, 12f, 8.5f)
            line(9f, 9f, 15f, 15f)
            line(15f, 9f, 9f, 15f)
        }
        F2Icon.Success -> {
            circle(12f, 12f, 8.5f)
            poly(7.8f, 12.2f, 10.8f, 15.2f, 16.2f, 8.8f)
        }
        F2Icon.Sparkle -> {
            poly(12f, 3.5f, 13.6f, 10.4f, 20.5f, 12f, 13.6f, 13.6f, 12f, 20.5f, 10.4f, 13.6f, 3.5f, 12f, 10.4f, 10.4f, close = true, filled = true)
            poly(18.5f, 3f, 19.2f, 5.2f, 21.4f, 6f, 19.2f, 6.8f, 18.5f, 9f, 17.8f, 6.8f, 15.6f, 6f, 17.8f, 5.2f, close = true, filled = true)
        }
        F2Icon.Phone -> {
            rect(6f, 3f, 12f, 18f, 2.6f)
            line(10f, 18f, 14f, 18f)
        }
        F2Icon.Palette -> {
            poly(12f, 3.5f, 17f, 5f, 20f, 8.5f, 20f, 13.5f, 17.5f, 16f, 14.5f, 16f, 13.5f, 18f, 14f, 20f, 10f, 20.5f, 6f, 19f, 3.6f, 15.5f, 3.5f, 10f, 6f, 5.5f, 9f, 4f, close = true)
            circle(8f, 9.5f, 1.2f, filled = true)
            circle(12.6f, 8f, 1.2f, filled = true)
            circle(15.8f, 11f, 1.2f, filled = true)
        }
        F2Icon.Camera -> {
            poly(3.5f, 8f, 8f, 8f, 9.4f, 6f, 14.6f, 6f, 16f, 8f, 20.5f, 8f, 20.5f, 19f, 3.5f, 19f, close = true)
            circle(12f, 13.2f, 3.4f)
        }
        F2Icon.Node -> {
            rect(3f, 4f, 7f, 5f, 1.2f)
            rect(14f, 15f, 7f, 5f, 1.2f)
            line(10f, 6.5f, 14.5f, 17.5f)
            circle(12.2f, 12f, 1.2f, filled = true)
        }
        F2Icon.Location -> {
            poly(12f, 21f, 5.5f, 12f, 5.5f, 8.5f, 8.2f, 4.6f, 12f, 3.4f, 15.8f, 4.6f, 18.5f, 8.5f, 18.5f, 12f, close = true)
            circle(12f, 9.7f, 2.4f)
        }
        F2Icon.Clock -> {
            circle(12f, 12f, 8.5f)
            poly(12f, 7f, 12f, 12.4f, 16f, 14.5f)
        }
        F2Icon.Star -> poly(
            12f, 3.5f, 14.5f, 9.2f, 20.7f, 9.7f, 15.9f, 13.8f, 17.4f, 20f, 12f, 16.6f,
            6.6f, 20f, 8.1f, 13.8f, 3.3f, 9.7f, 9.5f, 9.2f, close = true,
        )
        F2Icon.Keyboard -> {
            rect(2.5f, 6.5f, 19f, 11f, 2f)
            line(6f, 10f, 6f, 10f)
            line(9.5f, 10f, 9.5f, 10f)
            line(13f, 10f, 13f, 10f)
            line(16.5f, 10f, 16.5f, 10f)
            line(8f, 14f, 16f, 14f)
        }
        F2Icon.Touch -> {
            circle(12f, 12f, 3f)
            arc(5.5f, 5.5f, 13f, 13f, 0f, 360f)
            arc(2.5f, 2.5f, 19f, 19f, 0f, 360f)
        }
    }
}

/** Convenience for drawing an icon inside a sub-rectangle of a canvas. */
fun DrawScope.drawIconIn(icon: F2Icon, rect: Rect, tint: Color) {
    translate(rect.left, rect.top) {
        scale(rect.width / 24f, rect.width / 24f, pivot = Offset.Zero) {
            drawIcon(icon, tint)
        }
    }
}
