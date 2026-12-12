package com.first2d.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import com.first2d.core.model.F2Color
import com.first2d.core.model.GameObject
import com.first2d.core.model.Scene
import com.first2d.core.model.Vec2
import com.first2d.core.model.spriteRenderer
import com.first2d.renderer.art.AssetImageCache
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Lookup used to turn a sprite component's asset id into pixels. */
/** A point light used by [ScenePainter.drawLighting]. */
data class Light(val position: Vec2, val radius: Float, val strength: Float = 0.9f)

fun interface TextureProvider {
    fun bitmapFor(assetId: String?): Bitmap?

    companion object {
        val NONE = TextureProvider { null }
    }
}

/** Adapter that lets [AssetImageCache] serve the painter. */
class AssetTextureProvider(
    private val assets: Map<String, com.first2d.core.model.AssetInfo>,
    private val cache: AssetImageCache,
    private val resolveFile: (com.first2d.core.model.AssetInfo) -> java.io.File?,
) : TextureProvider {
    override fun bitmapFor(assetId: String?): Bitmap? {
        val asset = assetId?.let { assets[it] } ?: return null
        return cache.image(asset, resolveFile)
    }
}

/**
 * Draws scenes, editor overlays and game previews onto a [Canvas].
 *
 * A single painter is used by the editor viewport and the play overlay, so what
 * the designer lays out is exactly what the game renders. Rendering is immediate
 * mode today; the painter owns no scene state, which keeps the door open for an
 * OpenGL ES backend later (same inputs, different draw calls).
 *
 * Threading: create and use on the UI thread (or hold a lock), like any
 * Canvas user.
 */
class ScenePainter(
    private val textures: TextureProvider = TextureProvider.NONE,
) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 26f
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }

    /** Optional sprite flash (used by the editor to highlight a selection). */
    var selectionTint: Int = 0

    // ------------------------------------------------------------------
    // Background
    // ------------------------------------------------------------------

    fun drawBackground(canvas: Canvas, view: WorldView, scene: Scene) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val top = F2Color.parseOr(scene.skyTop, F2Color(0xFF5BC0EB))
        val bottom = F2Color.parseOr(scene.skyBottom, F2Color(0xFFBFE8F5))
        fill.shader = LinearGradient(
            0f, 0f, 0f, height * 1.05f,
            top.toArgbInt(), bottom.toArgbInt(), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width, height, fill)
        fill.shader = null

        // Soft vignette so the viewport feels layered rather than flat.
        fill.shader = android.graphics.RadialGradient(
            width / 2f, height / 2f, max(width, height) * 0.75f,
            intArrayOf(Color.TRANSPARENT, 0x33000000),
            floatArrayOf(0.55f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, width, height, fill)
        fill.shader = null
    }

    // ------------------------------------------------------------------
    // Objects
    // ------------------------------------------------------------------

    /**
     * Paints one object. [position] and [scale] allow the play loop to pass
     * interpolated/animating values while the editor passes the raw transform.
     */
    fun drawObject(
        canvas: Canvas,
        view: WorldView,
        obj: GameObject,
        position: Vec2 = obj.transform.position,
        scale: Float = 1f,
        alphaMultiplier: Float = 1f,
        rotationOverride: Float? = null,
        silhouette: Int? = null,
        animationFrame: Int = 0,
    ) {
        val sprite = obj.spriteRenderer() ?: return
        val width = obj.transform.worldWidth * scale
        val height = obj.transform.worldHeight * scale
        if (width <= 0f || height <= 0f) return

        val center = view.worldToScreen(position)
        val screenW = view.worldLengthToScreen(width)
        val screenH = view.worldLengthToScreen(height)
        if (center.x + screenW < -64f || center.x - screenW > canvas.width + 64f ||
            center.y + screenH < -64f || center.y - screenH > canvas.height + 64f
        ) {
            return
        }

        val alpha = (sprite.alpha * alphaMultiplier).coerceIn(0f, 1f)
        if (alpha <= 0.01f) return

        canvas.save()
        canvas.rotate(rotationOverride ?: obj.transform.rotation, center.x, center.y)
        val left = center.x - screenW / 2f
        val top = center.y - screenH / 2f
        val dest = RectF(left, top, left + screenW, top + screenH)

        val texture = if (silhouette == null) textures.bitmapFor(sprite.assetId) else null
        if (silhouette != null) {
            fill.color = silhouette
            fill.alpha = (alpha * 255).toInt()
            if (sprite.rounded) {
                canvas.drawRoundRect(dest, min(screenW, screenH) * 0.18f, min(screenW, screenH) * 0.18f, fill)
            } else {
                canvas.drawRect(dest, fill)
            }
        } else if (texture != null) {
            val animator = obj.components.filterIsInstance<com.first2d.core.model.Component.Animator>().firstOrNull()
            if (animator != null) {
                drawAnimatedFrame(canvas, texture, dest, sprite, alpha, animator, animationFrame)
            } else {
                drawTexture(canvas, texture, dest, sprite, alpha)
            }
        } else {
            drawFallback(canvas, dest, sprite, alpha)
        }

        sprite.label?.takeIf { it.isNotBlank() }?.let { label ->
            textPaint.alpha = (alpha * 255).toInt()
            textPaint.textSize = (screenH * 0.22f).coerceIn(12f, 54f)
            textPaint.textAlign = Paint.Align.CENTER
            val textWidth = textPaint.measureText(label)
            if (textWidth < screenW * 1.6f) {
                canvas.drawText(label, center.x, center.y + textPaint.textSize * 0.35f, textPaint)
            }
            textPaint.textAlign = Paint.Align.LEFT
        }
        canvas.restore()
    }

    private fun drawTexture(canvas: Canvas, texture: Bitmap, dest: RectF, sprite: com.first2d.core.model.Component.SpriteRenderer, alpha: Float) {
        bitmapPaint.alpha = (alpha * 255).toInt()
        // Keep aspect ratio for non-tiling sprites unless the designer stretched
        // the box deliberately (aspect differs by more than 10%).
        if (sprite.tile) {
            bitmapPaint.shader = android.graphics.BitmapShader(
                texture, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT,
            ).also { shader ->
                val matrix = android.graphics.Matrix()
                val sx = dest.width() / texture.width
                val sy = dest.height() / texture.height
                matrix.setScale(sx, sy)
                shader.setLocalMatrix(matrix)
            }
            canvas.drawRect(dest, bitmapPaint)
            bitmapPaint.shader = null
            return
        }
        if (sprite.flipX || sprite.flipY) {
            canvas.save()
            canvas.scale(if (sprite.flipX) -1f else 1f, if (sprite.flipY) -1f else 1f, dest.centerX(), dest.centerY())
        }
        canvas.drawBitmap(texture, null, dest, bitmapPaint)
        if (sprite.flipX || sprite.flipY) canvas.restore()
    }

    /**
     * Draws one cell of a sprite sheet. Sheets are laid out row-major with
     * `columns` cells per row; the source rectangle is derived from the frame
     * index so the painter never needs per-asset metadata.
     */
    private fun drawAnimatedFrame(
        canvas: Canvas,
        texture: Bitmap,
        dest: RectF,
        sprite: com.first2d.core.model.Component.SpriteRenderer,
        alpha: Float,
        animator: com.first2d.core.model.Component.Animator,
        frame: Int,
    ) {
        val columns = animator.columns.coerceAtLeast(1)
        val rows = animator.rows.coerceAtLeast(1)
        val cellW = texture.width / columns
        val cellH = texture.height / rows
        if (cellW <= 0 || cellH <= 0) {
            drawTexture(canvas, texture, dest, sprite, alpha)
            return
        }
        val index = frame.coerceIn(0, columns * rows - 1)
        val col = index % columns
        val row = index / columns
        val src = android.graphics.Rect(col * cellW, row * cellH, (col + 1) * cellW, (row + 1) * cellH)
        bitmapPaint.alpha = (alpha * 255).toInt()
        if (sprite.flipX || sprite.flipY) {
            canvas.save()
            canvas.scale(if (sprite.flipX) -1f else 1f, if (sprite.flipY) -1f else 1f, dest.centerX(), dest.centerY())
        }
        canvas.save()
        canvas.clipRect(dest)
        canvas.drawBitmap(texture, src, dest, bitmapPaint)
        canvas.restore()
        if (sprite.flipX || sprite.flipY) canvas.restore()
    }

    private fun drawFallback(canvas: Canvas, dest: RectF, sprite: com.first2d.core.model.Component.SpriteRenderer, alpha: Float) {
        val color = F2Color.parseOr(sprite.color, F2Color.editorOrange)
        fill.color = color.toArgbInt()
        fill.alpha = (alpha * 255).toInt()
        if (sprite.rounded) {
            val radius = min(dest.width(), dest.height()) * 0.16f
            canvas.drawRoundRect(dest, radius, radius, fill)
        } else {
            canvas.drawRect(dest, fill)
        }
        // Subtle inner border keeps flat rectangles readable against sky.
        stroke.color = Color.argb((alpha * 90).toInt(), 255, 255, 255)
        stroke.strokeWidth = max(1.5f, min(dest.width(), dest.height()) * 0.02f)
        val inset = stroke.strokeWidth
        if (sprite.rounded) {
            canvas.drawRoundRect(
                RectF(dest.left + inset, dest.top + inset, dest.right - inset, dest.bottom - inset),
                dest.width() * 0.14f, dest.height() * 0.14f, stroke,
            )
        } else {
            canvas.drawRect(dest.left + inset, dest.top + inset, dest.right - inset, dest.bottom - inset, stroke)
        }
    }

    // ------------------------------------------------------------------
    // Editor overlays
    // ------------------------------------------------------------------

    /** Draws the scene grid aligned to world multiples of [spacing]. */
    fun drawGrid(canvas: Canvas, view: WorldView, spacing: Float, majorEvery: Int = 4) {
        if (spacing * view.zoom < 6f) return
        val visible = view.visibleRect()
        val startX = floor(visible.left / spacing) * spacing
        val endX = ceil(visible.right / spacing) * spacing
        val startY = floor(visible.top / spacing) * spacing
        val endY = ceil(visible.bottom / spacing) * spacing

        val minor = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, 255, 255, 255)
            strokeWidth = 1f
        }
        val major = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(80, 255, 255, 255)
            strokeWidth = 1.5f
        }
        var x = startX
        var index = Math.round(startX / spacing).toInt()
        while (x <= endX) {
            val sx = view.worldToScreen(Vec2(x, 0f)).x
            canvas.drawLine(sx, 0f, sx, canvas.height.toFloat(), if (index % majorEvery == 0) major else minor)
            index++
            x += spacing
        }
        var y = startY
        index = Math.round(startY / spacing).toInt()
        while (y <= endY) {
            val sy = view.worldToScreen(Vec2(0f, y)).y
            canvas.drawLine(0f, sy, canvas.width.toFloat(), sy, if (index % majorEvery == 0) major else minor)
            index++
            y += spacing
        }
    }

    /** Dashed outline of the playable world bounds. */
    fun drawWorldBounds(canvas: Canvas, view: WorldView, scene: Scene) {
        val topLeft = view.worldToScreen(Vec2(0f, 0f))
        val bottomRight = view.worldToScreen(Vec2(scene.width.toFloat(), scene.height.toFloat()))
        stroke.color = Color.argb(140, 120, 220, 255)
        stroke.strokeWidth = 2f
        val effect = android.graphics.DashPathEffect(floatArrayOf(14f, 10f), 0f)
        stroke.pathEffect = effect
        canvas.drawRect(topLeft.x, topLeft.y, bottomRight.x, bottomRight.y, stroke)
        stroke.pathEffect = null

        textPaint.textSize = 22f
        textPaint.color = Color.argb(150, 200, 240, 255)
        canvas.drawText("${scene.width} × ${scene.height}", topLeft.x + 8f, topLeft.y - 10f, textPaint)
        textPaint.color = Color.WHITE
    }

    /** Selection chrome: bounds, corner handles, center dot and name badge. */
    fun drawSelection(canvas: Canvas, view: WorldView, obj: GameObject, position: Vec2 = obj.transform.position) {
        val center = view.worldToScreen(position)
        val w = view.worldLengthToScreen(obj.transform.worldWidth)
        val h = view.worldLengthToScreen(obj.transform.worldHeight)
        val halfW = w / 2f
        val halfH = h / 2f

        canvas.save()
        canvas.rotate(obj.transform.rotation, center.x, center.y)

        fill.color = Color.argb(255, 96, 165, 250)
        fill.alpha = 255
        stroke.color = Color.argb(230, 96, 165, 250)
        stroke.strokeWidth = 2f
        canvas.drawRect(center.x - halfW, center.y - halfH, center.x + halfW, center.y + halfH, stroke)

        val handle = min(16f, max(8f, min(w, h) * 0.12f))
        for (corner in listOf(
            Vec2(center.x - halfW, center.y - halfH),
            Vec2(center.x + halfW, center.y - halfH),
            Vec2(center.x - halfW, center.y + halfH),
            Vec2(center.x + halfW, center.y + halfH),
        )) {
            canvas.drawRoundRect(
                RectF(corner.x - handle / 2f, corner.y - handle / 2f, corner.x + handle / 2f, corner.y + handle / 2f),
                3f, 3f, fill,
            )
        }
        canvas.drawCircle(center.x, center.y, 3.5f, fill)
        canvas.restore()

        // Name badge above the object.
        val badgeText = obj.name
        textPaint.textSize = 24f
        val textWidth = textPaint.measureText(badgeText)
        val badgeLeft = center.x - halfW
        val badgeTop = center.y - halfH - 40f
        fill.color = Color.argb(235, 20, 24, 34)
        canvas.drawRoundRect(
            RectF(badgeLeft - 6f, badgeTop - 24f, badgeLeft + textWidth + 20f, badgeTop + 6f),
            6f, 6f, fill,
        )
        textPaint.color = Color.argb(235, 147, 197, 253)
        canvas.drawText(badgeText, badgeLeft + 4f, badgeTop - 2f, textPaint)
        textPaint.color = Color.WHITE
    }

    /** Draws simple collision boxes, used by the play debug overlay. */
    fun drawColliders(canvas: Canvas, view: WorldView, objects: List<Pair<GameObject, Vec2>>) {
        stroke.strokeWidth = 1.8f
        for ((obj, pos) in objects) {
            val collider = obj.components.filterIsInstance<com.first2d.core.model.Component.BoxCollider>().firstOrNull()
                ?: continue
            val c = view.worldToScreen(pos)
            val w = view.worldLengthToScreen(obj.transform.worldWidth)
            val h = view.worldLengthToScreen(obj.transform.worldHeight)
            stroke.color = if (collider.solid) Color.argb(190, 80, 220, 140) else Color.argb(190, 255, 200, 60)
            canvas.drawRect(c.x - w / 2f, c.y - h / 2f, c.x + w / 2f, c.y + h / 2f, stroke)
        }
    }

    /**
     * Paints one particle burst. Particles are pure visual feedback, so they
     * are drawn after the world with additive-feeling alpha ramps instead of
     * participating in physics or lighting.
     */
    fun drawParticles(canvas: Canvas, view: WorldView, particles: List<com.first2d.core.play.Particle>) {
        if (particles.isEmpty()) return
        val radiusPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (p in particles) {
            val screen = view.worldToScreen(p.renderPosition())
            val r = (p.size * view.zoom).coerceIn(1.5f, 18f) * (1f - p.progress * 0.5f)
            radiusPaint.color = p.color
            radiusPaint.alpha = (p.alpha * 0.85f).toInt().coerceIn(0, 255)
            canvas.drawCircle(screen.x, screen.y, r, radiusPaint)
        }
    }

    /**
     * Lighting pass: darkens the frame and punches out soft light around
     * requested positions. [lights] are (world position, radius, strength).
     * The result is a cheap, Unity-style "lighting is a multiply layer" look
     * that stays readable on low-end phones because it is one bitmap.
     */
    fun drawLighting(
        canvas: Canvas,
        view: WorldView,
        lights: List<Light>,
        ambient: Float = 0.55f,
    ) {
        if (lights.isEmpty() || ambient <= 0f) return
        val width = canvas.width
        val height = canvas.height
        if (width <= 0 || height <= 0) return
        val overlay = lightingBitmap(width, height)
        val oc = Canvas(overlay)
        // Fill with the ambient darkness (alpha = how dark it is).
        val shadow = Paint().apply { color = Color.argb((ambient * 255).toInt().coerceIn(0, 255), 6, 10, 20) }
        oc.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shadow)
        // Punch light holes with DST_OUT so the darkness is removed.
        val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_OUT) }
        for (light in lights) {
            val screen = view.worldToScreen(light.position)
            val radius = (light.radius * view.zoom).coerceAtLeast(8f)
            if (screen.x + radius < 0 || screen.x - radius > width || screen.y + radius < 0 || screen.y - radius > height) continue
            hole.shader = android.graphics.RadialGradient(
                screen.x, screen.y, radius,
                intArrayOf(
                    Color.argb((255 * light.strength).toInt().coerceIn(0, 255), 255, 210, 150),
                    Color.argb((120 * light.strength).toInt().coerceIn(0, 255), 255, 200, 140),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
            oc.drawCircle(screen.x, screen.y, radius, hole)
        }
        canvas.drawBitmap(overlay, 0f, 0f, null)
        lightingBitmap = overlay
    }

    private var lightingBitmap: Bitmap? = null

    private fun lightingBitmap(width: Int, height: Int): Bitmap {
        val existing = lightingBitmap
        if (existing != null && existing.width == width && existing.height == height && !existing.isRecycled) {
            existing.eraseColor(Color.TRANSPARENT)
            return existing
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ALPHA_8)
        lightingBitmap = bitmap
        return bitmap
    }

    /** Rubber-band rectangle for marquee selection / drag previews. */
    fun drawMarquee(canvas: Canvas, from: Vec2, to: Vec2) {
        fill.color = Color.argb(38, 96, 165, 250)
        stroke.color = Color.argb(220, 96, 165, 250)
        stroke.strokeWidth = 1.5f
        val left = min(from.x, to.x)
        val top = min(from.y, to.y)
        val rect = RectF(left, top, max(from.x, to.x), max(from.x, to.y).let { max(it, to.y) })
        canvas.drawRect(rect, fill)
        canvas.drawRect(rect, stroke)
    }

    /** Small arrow used by future transform gizmos. */
    fun drawAxisGizmo(canvas: Canvas, view: WorldView, originWorld: Vec2, lengthPx: Float = 64f) {
        val origin = view.worldToScreen(originWorld)
        val xEnd = Vec2(origin.x + lengthPx, origin.y)
        val yEnd = Vec2(origin.x, origin.y - lengthPx)
        stroke.strokeWidth = 3f
        stroke.color = Color.rgb(239, 91, 91)
        canvas.drawLine(origin.x, origin.y, xEnd.x, xEnd.y, stroke)
        stroke.color = Color.rgb(96, 220, 130)
        canvas.drawLine(origin.x, origin.y, yEnd.x, yEnd.y, stroke)
        fill.color = stroke.color
        canvas.drawCircle(origin.x, origin.y, 4f, fill)

        val arrowX = Path().apply {
            moveTo(xEnd.x + 9f, xEnd.y)
            lineTo(xEnd.x - 4f, xEnd.y - 6f)
            lineTo(xEnd.x - 4f, xEnd.y + 6f)
            close()
        }
        fill.color = Color.rgb(239, 91, 91)
        canvas.drawPath(arrowX, fill)
        val arrowY = Path().apply {
            moveTo(yEnd.x, yEnd.y - 9f)
            lineTo(yEnd.x - 6f, yEnd.y + 4f)
            lineTo(yEnd.x + 6f, yEnd.y + 4f)
            close()
        }
        fill.color = Color.rgb(96, 220, 130)
        canvas.drawPath(arrowY, fill)
    }
}
