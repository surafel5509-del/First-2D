package dev.first2d.platform

import android.content.Context
import android.graphics.*
import android.util.LruCache
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Polygon
import dev.first2d.engine.render.LightStamp
import android.graphics.PorterDuffXfermode
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Surface
import dev.first2d.engine.render.Weight
import java.io.IOException
import kotlin.math.roundToInt

/** Hardware-accelerated Canvas backend; one instance per view, used only on its UI thread. */
internal class AndroidSurface(private val context: Context) : Surface {
    lateinit var canvas: Canvas
    private val shape = Paint(Paint.ANTI_ALIAS_FLAG)
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val bitmap = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val path = Path()
    private val lit = Path()
    private val cut = Path()
    private val src = Rect()
    private val dst = RectF()
    private val fonts = Weight.entries.associateWith {
        Typeface.createFromAsset(context.assets, "fonts/Inter-${it.value}.ttf")
    }
    private val tints = mutableMapOf<Int, PorterDuffColorFilter>()
    private val images = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        override fun create(key: String): Bitmap? = try {
            val file = context.filesDir.resolve(key)
            val stream = if (key.startsWith("projects/") && file.isFile) file.inputStream() else context.assets.open(key)
            stream.use { BitmapFactory.decodeStream(it) }
        } catch (_: IOException) { null }
    }

    override fun save() { canvas.save() }
    override fun scale(factor: Float) = canvas.scale(factor, factor)
    override fun restore() = canvas.restore()
    override fun rotate(degrees: Float, cx: Float, cy: Float) = canvas.rotate(degrees, cx, cy)
    override fun clip(box: Box, radius: Float) {
        if (radius == 0f) canvas.clipRect(box.x, box.y, box.right, box.bottom)
        else {
            clip.rewind()
            clip.addRoundRect(box.x, box.y, box.right, box.bottom, radius, radius, Path.Direction.CW)
            canvas.clipPath(clip)
        }
    }

    override fun rect(box: Box, color: Int, radius: Float, stroke: Float) {
        shape.style = if (stroke > 0) Paint.Style.STROKE else Paint.Style.FILL
        shape.strokeWidth = stroke
        shape.color = color
        canvas.drawRoundRect(box.x, box.y, box.right, box.bottom, radius, radius, shape)
    }

    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, stroke: Float) {
        shape.strokeWidth = stroke
        shape.color = color
        canvas.drawLine(x1, y1, x2, y2, shape)
    }

    override fun polygon(points: Polygon, color: Int) {
        if (points.size < 3) return
        trace(path, points)
        shape.style = Paint.Style.FILL
        shape.shader = null
        shape.xfermode = null
        shape.color = color
        canvas.drawPath(path, shape)
    }

    override fun outline(points: Polygon, color: Int, stroke: Float) {
        if (points.size < 2) return
        trace(path, points)
        shape.style = Paint.Style.STROKE
        shape.strokeWidth = stroke
        shape.shader = null
        shape.xfermode = null
        shape.color = color
        canvas.drawPath(path, shape)
    }

    private fun trace(target: Path, points: Polygon) {
        target.rewind()
        target.moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) target.lineTo(points[i].x, points[i].y)
        target.close()
    }

    override fun fade(box: Box, left: Int, right: Int) {
        shape.style = Paint.Style.FILL
        shape.color = Color.WHITE
        shape.shader = LinearGradient(box.x, 0f, box.right, 0f, left, right, Shader.TileMode.CLAMP)
        canvas.drawRect(box.x, box.y, box.right, box.bottom, shape)
        shape.shader = null
    }

    private fun font(size: Float, weight: Weight) {
        letters.typeface = fonts.getValue(weight)
        letters.textSize = size
    }
    override fun textWidth(text: String, size: Float, weight: Weight): Float {
        font(size, weight)
        return letters.measureText(text)
    }
    override fun text(text: String, x: Float, cy: Float, size: Float, color: Int, weight: Weight, align: Align) {
        font(size, weight)
        letters.textAlign = when (align) {
            Align.LEFT -> Paint.Align.LEFT
            Align.CENTER -> Paint.Align.CENTER
            Align.RIGHT -> Paint.Align.RIGHT
        }
        letters.color = color
        canvas.drawText(text, x, cy - (letters.ascent() + letters.descent()) / 2, letters)
    }

    override fun lightOverlay(area: Box, ambient: Float, lights: List<LightStamp>) {
        if (ambient >= 1f && lights.isEmpty()) return
        val save = canvas.saveLayer(area.x, area.y, area.right, area.bottom, null)
        try {
            val shade = ((1f - ambient.coerceIn(0f, 1f)) * 255).roundToInt()
            shape.shader = null
            shape.xfermode = null
            shape.color = Color.argb(shade, 0, 0, 0)
            shape.style = Paint.Style.FILL
            canvas.drawRect(area.x, area.y, area.right, area.bottom, shape)
            // Each light draws one gradient twice over its lit area: full strength at the light, nothing at its edge.
            // DST_OUT thins the darkness by its reach, then SRC_OVER lays its colour over the same pixels.
            val stops = floatArrayOf(0f, 1f)
            val erase = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            shape.color = Color.WHITE
            for (light in lights) {
                val cx = light.center.x
                val cy = light.center.y
                val radius = light.radius
                val strength = (light.intensity * 255).roundToInt().coerceIn(0, 255)
                val rgb = light.color and 0x00ffffff
                val full = intArrayOf(strength shl 24, rgb or ((LightStamp.TINT * strength).roundToInt() shl 24))
                val fade = intArrayOf(0, rgb)
                val disc = light.shadows.isEmpty()
                if (!disc) {
                    // Every umbra is a chord of the disc, so the lit area is exactly the disc minus the shadows.
                    lit.rewind()
                    lit.addCircle(cx, cy, radius, Path.Direction.CW)
                    for (shadow in light.shadows) {
                        if (shadow.size < 3) continue
                        trace(cut, shadow)
                        lit.op(cut, Path.Op.DIFFERENCE)
                    }
                }
                for (pass in 0..1) {
                    shape.shader = RadialGradient(cx, cy, radius, intArrayOf(full[pass], fade[pass]), stops, Shader.TileMode.CLAMP)
                    shape.xfermode = if (pass == 0) erase else null
                    if (disc) canvas.drawCircle(cx, cy, radius, shape) else canvas.drawPath(lit, shape)
                }
            }
        } finally {
            shape.shader = null
            shape.xfermode = null
            canvas.restoreToCount(save)
        }
    }

    override fun imageBounds(key: String) = images.get(key)?.let { Box(0f, 0f, it.width.toFloat(), it.height.toFloat()) }
    override fun blit(key: String, source: Box, dest: Box, opacity: Float, tint: Int?, smooth: Boolean) {
        val image = images.get(key) ?: return
        src.set(source.x.roundToInt(), source.y.roundToInt(), source.right.roundToInt(), source.bottom.roundToInt())
        dst.set(dest.x, dest.y, dest.right, dest.bottom)
        bitmap.isFilterBitmap = smooth
        bitmap.colorFilter = tint?.let { tints.getOrPut(it) { PorterDuffColorFilter(it, PorterDuff.Mode.SRC_IN) } }
        bitmap.alpha = (opacity * 255).roundToInt().coerceIn(0, 255)
        canvas.drawBitmap(image, src, dst, bitmap)
    }
}
