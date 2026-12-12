package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Surface
import dev.first2d.engine.render.Weight
import java.awt.*
import java.awt.geom.Line2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.roundToInt

/** Test renderer: exercises the very same layout, clipping, art and hit targets without an Android device. */
class Raster(width: Int, height: Int, val files: File? = null, val assets: File = File(System.getProperty("assets"))) : Surface {
    val frame = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    private var g = frame.createGraphics().apply {
        setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
    }
    private val stack = ArrayDeque<Graphics2D>()
    private val fonts = Weight.entries.associateWith {
        Font.createFont(Font.TRUETYPE_FONT, assets.resolve("fonts/Inter-${it.value}.ttf"))
    }
    private val images = mutableMapOf<String, BufferedImage>()
    private fun bitmap(key: String): BufferedImage = images.getOrPut(key) { ImageIO.read((if (key.startsWith("projects/")) requireNotNull(files) else assets).resolve(key)) }
    private fun shape(box: Box, r: Float) = RoundRectangle2D.Float(box.x, box.y, box.w, box.h, 2 * r, 2 * r)
    override fun save() { stack.addLast(g); g = g.create() as Graphics2D }
    override fun scale(factor: Float) = g.scale(factor.toDouble(), factor.toDouble())
    override fun restore() { g.dispose(); g = stack.removeLast() }
    override fun clip(box: Box, radius: Float) = g.clip(shape(box, radius))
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
}
