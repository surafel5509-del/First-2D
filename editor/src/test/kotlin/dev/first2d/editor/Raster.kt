package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Polygon
import dev.first2d.engine.core.bounds
import dev.first2d.engine.core.encloses
import dev.first2d.engine.core.Point
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.LightStamp
import dev.first2d.engine.render.Surface
import dev.first2d.engine.render.Weight
import java.awt.*
import java.awt.geom.AffineTransform
import java.awt.geom.Line2D
import java.awt.geom.Path2D
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Test renderer: exercises the very same layout, clipping, art and hit targets without an Android device. */
class Raster(width: Int, height: Int, val files: File? = null, val assets: File = File(System.getProperty("assets"))) : Surface {
    val frame = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    private var g = frame.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
    }
    private val stack = ArrayDeque<Graphics2D>()
    /** The clips of each open state, in device pixels: a drawn pixel must lie inside every shape of the current list. */
    private val openClips = ArrayDeque<List<Shape>>()
    private var clips: List<Shape> = emptyList()
    private val fonts = Weight.entries.associateWith {
        Font.createFont(Font.TRUETYPE_FONT, assets.resolve("fonts/Inter-${it.value}.ttf"))
    }
    private val images = mutableMapOf<String, BufferedImage>()
    private fun bitmap(key: String): BufferedImage = images.getOrPut(key) { ImageIO.read((if (key.startsWith("projects/")) requireNotNull(files) else assets).resolve(key)) }
    private fun shape(box: Box, r: Float) = RoundRectangle2D.Float(box.x, box.y, box.w, box.h, 2 * r, 2 * r)
    override fun save() { stack.addLast(g); openClips.addLast(clips); g = g.create() as Graphics2D }
    override fun scale(factor: Float) = g.scale(factor.toDouble(), factor.toDouble())
    override fun restore() { g.dispose(); g = stack.removeLast(); clips = openClips.removeLast() }
    override fun clip(box: Box, radius: Float) {
        val form = shape(box, radius)
        g.clip(form)
        val t = g.transform
        val moved = t.createTransformedShape(form)
        // A plain box under a plain scale is exactly its bounds; a rounded or slanted clip keeps its shape.
        val plain = radius <= 0f && t.shearX == 0.0 && t.shearY == 0.0 && t.scaleX > 0.0 && t.scaleY > 0.0
        clips = clips + (if (plain) moved.bounds2D else moved)
    }
    override fun rotate(degrees: Float, cx: Float, cy: Float) =
        g.rotate(Math.toRadians(degrees.toDouble()), cx.toDouble(), cy.toDouble())

    override fun rect(box: Box, color: Int, radius: Float, stroke: Float) {
        g.color = Color(color, true)
        if (stroke > 0) { g.stroke = BasicStroke(stroke); g.draw(shape(box, radius)) }
        else g.fill(shape(box, radius))
    }
    override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, stroke: Float) {
        g.color = Color(color, true)
        g.stroke = BasicStroke(stroke)
        g.draw(Line2D.Float(x1, y1, x2, y2))
    }
    override fun polygon(points: Polygon, color: Int) {
        if (points.size < 3) return
        g.color = Color(color, true)
        g.fill(trace(points))
    }
    override fun outline(points: Polygon, color: Int, stroke: Float) {
        if (points.size < 2) return
        g.color = Color(color, true)
        g.stroke = BasicStroke(stroke)
        g.draw(trace(points))
    }
    private fun trace(points: Polygon) = Path2D.Float().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
        closePath()
    }
    override fun fade(box: Box, left: Int, right: Int) {
        g.paint = GradientPaint(box.x, 0f, Color(left, true), box.right, 0f, Color(right, true))
        g.fill(shape(box, 0f))
    }
    override fun textWidth(text: String, size: Float, weight: Weight): Float {
        g.font = fonts.getValue(weight).deriveFont(size)
        return g.fontMetrics.getStringBounds(text, g).width.toFloat()
    }
    override fun text(text: String, x: Float, cy: Float, size: Float, color: Int, weight: Weight, align: Align) {
        val offset = textWidth(text, size, weight) * align.ordinal / 2
        g.color = Color(color, true)
        g.drawString(text, x - offset, cy + (g.fontMetrics.ascent - g.fontMetrics.descent) / 2f)
    }
    override fun imageBounds(key: String) = bitmap(key).let { Box(0f, 0f, it.width.toFloat(), it.height.toFloat()) }
    override fun blit(key: String, source: Box, dest: Box, opacity: Float, tint: Int?, smooth: Boolean) {
        val raw = bitmap(key)
        val image = if (tint == null) raw else images.getOrPut("$key:$tint") {
            val tinted = BufferedImage(raw.width, raw.height, BufferedImage.TYPE_INT_ARGB)
            tinted.createGraphics().apply {
                drawImage(raw, 0, 0, null)
                composite = AlphaComposite.SrcIn
                color = Color(tint, true)
                fillRect(0, 0, raw.width, raw.height)
                dispose()
            }
            tinted
        }
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, if (smooth) RenderingHints.VALUE_INTERPOLATION_BILINEAR
            else RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
        g.composite = AlphaComposite.SrcOver.derive(opacity)
        g.drawImage(image, dest.x.roundToInt(), dest.y.roundToInt(), dest.right.roundToInt(), dest.bottom.roundToInt(),
            source.x.roundToInt(), source.y.roundToInt(), source.right.roundToInt(), source.bottom.roundToInt(), null)
        g.composite = AlphaComposite.SrcOver
    }

    // ---- Lighting: a software twin of the platform overlay, so previews and play mode render, and can be checked, without a device.

    private var layer = IntArray(0)
    private var under = IntArray(0)
    private val probe = Point2D.Double()

    /**
     * Mirrors the platform: a layer holding the scene's darkness; every light thins it and lays its colour over
     * its lit area (the disc less its shadows); the layer is then composited over the scene.
     * Coordinates are logical; the frame is not.
     */
    override fun lightOverlay(area: Box, ambient: Float, lights: List<LightStamp>) {
        if (ambient >= 1f && lights.isEmpty()) return
        val t = g.transform
        val inverse = t.createInverse()
        val diagonal = t.shearX == 0.0 && t.shearY == 0.0
        val box = t.createTransformedShape(Rectangle2D.Double(area.x.toDouble(), area.y.toDouble(), area.w.toDouble(), area.h.toDouble())).bounds2D
        var limits: Rectangle2D = box
        for (clip in clips) limits = limits.createIntersection(clip.bounds2D)
        // Device pixels whose centre lies inside the area and every clip.
        val x0 = max(0, ceil(limits.minX - .5).toInt())
        val y0 = max(0, ceil(limits.minY - .5).toInt())
        val x1 = min(frame.width, ceil(limits.maxX - .5).toInt())
        val y1 = min(frame.height, ceil(limits.maxY - .5).toInt())
        val w = x1 - x0
        val h = y1 - y0
        if (w <= 0 || h <= 0) return
        // A plain box clip is its own bounds; only a rounded or slanted one is tested against each pixel.
        val masks = clips.filter { it !is Rectangle2D }
        fun covered(px: Int, py: Int) = masks.all { it.contains(px + .5, py + .5) }
        if (under.size < w * h) { under = IntArray(w * h); layer = IntArray(w * h) }
        frame.getRGB(x0, y0, w, h, under, 0, w)
        val shade = ((1f - ambient.coerceIn(0f, 1f)) * 255f).roundToInt()
        val darkness = shade shl 24
        if (masks.isEmpty()) layer.fill(darkness, 0, w * h)
        else {
            var index = 0
            for (py in y0 until y1) for (px in x0 until x1) layer[index++] = if (covered(px, py)) darkness else 0
        }
        for (light in lights) {
            val radius = light.radius
            val cx = light.center.x
            val cy = light.center.y
            val red = light.color ushr 16 and 255
            val green = light.color ushr 8 and 255
            val blue = light.color and 255
            val shadows = light.shadows.filter { it.size >= 3 }.map { it to it.bounds }
            val disc = t.createTransformedShape(Rectangle2D.Double((cx - radius).toDouble(), (cy - radius).toDouble(),
                2.0 * radius, 2.0 * radius)).bounds2D
            val left = max(x0, ceil(disc.minX - .5).toInt())
            val right = min(x1, ceil(disc.maxX - .5).toInt())
            val top = max(y0, ceil(disc.minY - .5).toInt())
            val bottom = min(y1, ceil(disc.maxY - .5).toInt())
            for (py in top until bottom) {
                val y = logicalY(py, t, inverse, diagonal)
                if (abs(y - cy) >= radius) continue
                var index = (py - y0) * w + (left - x0)
                for (px in left until right) {
                    val x = if (diagonal) ((px + .5 - t.translateX) / t.scaleX).toFloat()
                    else { probe.setLocation(px + .5, py + .5); inverse.transform(probe, probe).x.toFloat() }
                    if (masks.isEmpty() || covered(px, py)) illuminate(index, x, y, light, shadows, red, green, blue)
                    index++
                }
            }
        }
        var index = 0
        for (py in y0 until y1) for (px in x0 until x1) {
            val d = layer[index]
            val scene = under[index]
            val rest = 255 - (d ushr 24)
            under[index] = 0xff000000.toInt() or
                (((scene ushr 16 and 255) * rest / 255 + (d ushr 16 and 255)).coerceAtMost(255) shl 16) or
                (((scene ushr 8 and 255) * rest / 255 + (d ushr 8 and 255)).coerceAtMost(255) shl 8) or
                ((scene and 255) * rest / 255 + (d and 255)).coerceAtMost(255)
            index++
        }
        frame.setRGB(x0, y0, w, h, under, 0, w)
    }

    private fun logicalY(py: Int, t: AffineTransform, inverse: AffineTransform, diagonal: Boolean): Float = if (diagonal)
        ((py + .5 - t.translateY) / t.scaleY).toFloat()
    else { probe.setLocation(0.0, py + .5); inverse.transform(probe, probe).y.toFloat() }

    /** DST_OUT keeps (1 - reach) of the layer pixel at [index], then SRC_OVER lays the light's colour over it. */
    private fun illuminate(index: Int, x: Float, y: Float, light: LightStamp, shadows: List<Pair<Polygon, Box>>,
                           red: Int, green: Int, blue: Int) {
        val dx = x - light.center.x
        val dy = y - light.center.y
        val t = sqrt((dx * dx + dy * dy).toDouble()).toFloat() / light.radius
        val reach = light.reach(t)
        if (reach <= 0f) return
        for ((polygon, bounds) in shadows) {
            if (x < bounds.x || x > bounds.right || y < bounds.y || y > bounds.bottom) continue
            if (polygon.encloses(Point(x, y))) return
        }
        val d = layer[index]
        val keep = 255 - (reach * 255f).roundToInt()
        val a = (d ushr 24) * keep / 255
        val r = (d ushr 16 and 255) * keep / 255
        val g = (d ushr 8 and 255) * keep / 255
        val b = (d and 255) * keep / 255
        val tint = (light.tint(t) * 255f).roundToInt()
        val rest = 255 - tint
        layer[index] = ((tint + a * rest / 255) shl 24) or ((red * tint / 255 + r * rest / 255) shl 16) or
            ((green * tint / 255 + g * rest / 255) shl 8) or (blue * tint / 255 + b * rest / 255)
    }

}
