package com.first2d.renderer.art

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.first2d.core.model.Vec2

/**
 * Procedural art for First2D's built-in assets.
 *
 * All starter sprites are drawn with vectors at 2x the world size so they stay
 * crisp at any zoom, and they are generated on demand (a few milliseconds) and
 * cached instead of shipping binary PNGs. This keeps the APK small, guarantees
 * every install looks identical, and makes it trivial to add a new built-in
 * sprite.
 *
 * Painters work in bitmap pixel space; the scene painter scales by
 * [ART_SCALE] when mapping to world units.
 */
object BuiltinArt {

    /** Bitmaps are authored at twice the world-space pixel size. */
    const val ART_SCALE = 2f

    private val cache = HashMap<String, Bitmap>()

    @Synchronized
    fun bitmap(key: String): Bitmap? = cache[key] ?: create(key)?.also { cache[key] = it }

    private fun create(key: String): Bitmap? = when (key) {
        "builtin:coin" -> coin(96, 96)
        "builtin:hero" -> hero(176, 264)
        "builtin:grass" -> grassTile(128, 128)
        "builtin:flag" -> flag(192, 320)
        "builtin:crate" -> crate(192, 192)
        "builtin:hills" -> hills(1280, 520)
        "builtin:clouds" -> clouds(800, 320)
        "builtin:walker" -> walker(168, 168)
        "builtin:flyer" -> flyer(160, 160)
        "builtin:spike" -> spike(320, 112)
        "builtin:checkpoint" -> checkpoint(128, 256)
        "builtin:gate" -> gate(192, 440)
        "builtin:lift" -> lift(512, 96)
        "builtin:hero_sheet" -> heroSheet()
        else -> null
    }

    // ------------------------------------------------------------------
    // Gameplay art (enemies, hazards, props)
    // ------------------------------------------------------------------

    /** Four-frame walk cycle for the game's hero, in a 4x1 sheet. */
    fun heroSheet(): Bitmap {
        val frameW = 176
        val frameH = 264
        val sheet = Bitmap.createBitmap(frameW * 4, frameH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        // The hero bitmap is the base; the frames add a leg swing by drawing
        // the body at slight vertical offsets, which reads as a walk at game
        // speed without a hand-drawn atlas.
        val base = hero(frameW, frameH)
        val offsets = intArrayOf(0, -6, 0, 6)
        for (i in 0 until 4) {
            canvas.drawBitmap(base, (i * frameW).toFloat(), offsets[i].toFloat(), null)
        }
        base.recycle()
        return sheet
    }

    /** Purple slime walker with two eyes and a shadow. */
    private fun walker(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        val cx = w / 2f
        val body = 0xFF9B4FD1.toInt()
        val bodyDark = 0xFF7A34AC.toInt()
        val belly = 0xFFC08BE8.toInt()

        val shadow = fill().apply {
            color = Color.argb(60, 0, 0, 0)
            maskFilter = android.graphics.BlurMaskFilter(8f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawOval(RectF(w * 0.18f, h * 0.80f, w * 0.82f, h * 0.94f), shadow)

        val path = Path().apply {
            moveTo(w * 0.10f, h * 0.82f)
            cubicTo(w * 0.06f, h * 0.36f, w * 0.32f, h * 0.10f, cx, h * 0.12f)
            cubicTo(w * 0.70f, h * 0.10f, w * 0.94f, h * 0.36f, w * 0.90f, h * 0.82f)
            close()
        }
        canvas.drawPath(path, fill().apply { color = body })
        canvas.drawOval(RectF(w * 0.26f, h * 0.56f, w * 0.74f, h * 0.84f), fill().apply { color = belly })
        // Glossy top highlight.
        canvas.drawOval(RectF(w * 0.30f, h * 0.20f, w * 0.55f, h * 0.38f), fill().apply { color = Color.argb(120, 255, 255, 255) })
        // Feet.
        canvas.drawRoundRect(RectF(w * 0.18f, h * 0.80f, w * 0.40f, h * 0.92f), 10f, 10f, fill().apply { color = bodyDark })
        canvas.drawRoundRect(RectF(w * 0.60f, h * 0.80f, w * 0.82f, h * 0.92f), 10f, 10f, fill().apply { color = bodyDark })
        // Eyes.
        for (ex in floatArrayOf(0.36f, 0.64f)) {
            canvas.drawCircle(w * ex, h * 0.44f, w * 0.085f, fill().apply { color = Color.WHITE })
            canvas.drawCircle(w * (ex + 0.012f), h * 0.45f, w * 0.042f, fill().apply { color = 0xFF20162B.toInt() })
        }
        return bitmap
    }

    /** Bat-like flyer with wings spread. */
    private fun flyer(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        val cx = w / 2f
        val cy = h / 2f
        val wing = 0xFF4C63C8.toInt()
        val wingLight = 0xFF7E93F0.toInt()
        val body = 0xFF2E3B7A.toInt()

        val left = Path().apply {
            moveTo(cx - w * 0.04f, cy)
            cubicTo(cx - w * 0.26f, cy - h * 0.22f, cx - w * 0.46f, cy - h * 0.10f, cx - w * 0.48f, cy + h * 0.04f)
            cubicTo(cx - w * 0.34f, cy + h * 0.02f, cx - w * 0.18f, cy + h * 0.12f, cx - w * 0.04f, cy + h * 0.10f)
            close()
        }
        val right = Path().apply {
            moveTo(cx + w * 0.04f, cy)
            cubicTo(cx + w * 0.26f, cy - h * 0.22f, cx + w * 0.46f, cy - h * 0.10f, cx + w * 0.48f, cy + h * 0.04f)
            cubicTo(cx + w * 0.34f, cy + h * 0.02f, cx + w * 0.18f, cy + h * 0.12f, cx + w * 0.04f, cy + h * 0.10f)
            close()
        }
        canvas.drawPath(left, fill().apply { color = wing })
        canvas.drawPath(right, fill().apply { color = wing })
        canvas.drawPath(left, fill().apply { color = wingLight; alpha = 90 })
        canvas.drawPath(right, fill().apply { color = wingLight; alpha = 90 })
        canvas.drawOval(RectF(cx - w * 0.14f, cy - h * 0.18f, cx + w * 0.14f, cy + h * 0.18f), fill().apply { color = body })
        canvas.drawCircle(cx - w * 0.06f, cy - h * 0.02f, w * 0.045f, fill().apply { color = 0xFFFFE066.toInt() })
        canvas.drawCircle(cx + w * 0.06f, cy - h * 0.02f, w * 0.045f, fill().apply { color = 0xFFFFE066.toInt() })
        return bitmap
    }

    /** Row of metal spikes on a dark base. */
    private fun spike(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        val baseH = h * 0.28f
        canvas.drawRect(RectF(0f, h - baseH, w.toFloat(), h.toFloat()), fill().apply { color = 0xFF4A3B5C.toInt() })
        val count = 5
        val step = w.toFloat() / count
        for (i in 0 until count) {
            val left = i * step
            val path = Path().apply {
                moveTo(left + 2f, h - baseH)
                lineTo(left + step / 2f, h * 0.06f)
                lineTo(left + step - 2f, h - baseH)
                close()
            }
            canvas.drawPath(path, fill().apply { color = 0xFFD7DEE8.toInt() })
            val shine = Path().apply {
                moveTo(left + step * 0.28f, h - baseH)
                lineTo(left + step / 2f, h * 0.10f)
                lineTo(left + step * 0.42f, h - baseH)
                close()
            }
            canvas.drawPath(shine, fill().apply { color = Color.argb(150, 255, 255, 255) })
        }
        canvas.drawLine(0f, h - baseH, w.toFloat(), h - baseH, stroke(4f, 0xFF2C2238.toInt()))
        return bitmap
    }

    /** Checkpoint flag post with a glowing pennant. */
    private fun checkpoint(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        val poleX = w * 0.30f
        canvas.drawRoundRect(RectF(poleX - 5f, h * 0.06f, poleX + 5f, h * 0.96f), 4f, 4f, fill().apply { color = 0xFFE8EEF6.toInt() })
        canvas.drawCircle(poleX, h * 0.06f, 9f, fill().apply { color = 0xFFFFD166.toInt() })
        val pennant = Path().apply {
            moveTo(poleX + 5f, h * 0.10f)
            cubicTo(w * 0.62f, h * 0.12f, w * 0.88f, h * 0.16f, w * 0.92f, h * 0.26f)
            cubicTo(w * 0.80f, h * 0.36f, w * 0.60f, h * 0.36f, poleX + 5f, h * 0.34f)
            close()
        }
        canvas.drawPath(pennant, fill().apply { color = 0xFF57C7E3.toInt() })
        canvas.drawPath(pennant, fill().apply { color = Color.argb(70, 255, 255, 255) })
        canvas.drawOval(
            RectF(w * 0.12f, h * 0.94f, w * 0.88f, h * 0.99f),
            fill().apply { color = Color.argb(50, 0, 0, 0) },
        )
        return bitmap
    }

    /** Purple gate bar with rivets, used by the coin logic gate. */
    private fun gate(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        val frame = RectF(w * 0.08f, h * 0.02f, w * 0.92f, h * 0.98f)
        canvas.drawRoundRect(frame, 10f, 10f, fill().apply {
            shader = LinearGradient(
                frame.left, 0f, frame.right, 0f,
                intArrayOf(0xFF5B3FA8.toInt(), 0xFF9B7BF0.toInt(), 0xFF5B3FA8.toInt()),
                null, Shader.TileMode.CLAMP,
            )
        })
        val inner = RectF(w * 0.18f, h * 0.06f, w * 0.82f, h * 0.94f)
        canvas.drawRoundRect(inner, 8f, 8f, fill().apply {
            shader = LinearGradient(
                inner.left, 0f, inner.right, 0f,
                intArrayOf(0xFF3A2570.toInt(), 0xFF6C4BC4.toInt(), 0xFF3A2570.toInt()),
                null, Shader.TileMode.CLAMP,
            )
        })
        val rivet = fill().apply { color = 0xFFD9CFFF.toInt() }
        var y = h * 0.12f
        while (y < h * 0.92f) {
            canvas.drawCircle(w * 0.13f, y, 5f, rivet)
            canvas.drawCircle(w * 0.87f, y, 5f, rivet)
            y += h * 0.14f
        }
        return bitmap
    }

    /** Wide wooden/metal lift platform. */
    private fun lift(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        canvas.drawRoundRect(RectF(2f, 2f, w - 2f, h - 2f), h * 0.35f, h * 0.35f, fill().apply {
            shader = LinearGradient(
                0f, 0f, 0f, h.toFloat(),
                intArrayOf(0xFFB98B57.toInt(), 0xFF8A6238.toInt()),
                null, Shader.TileMode.CLAMP,
            )
        })
        // Planks.
        var x = w * 0.06f
        while (x < w * 0.94f) {
            canvas.drawLine(x, h * 0.18f, x, h * 0.72f, stroke(3f, Color.argb(60, 40, 26, 14)))
            x += w * 0.10f
        }
        // Metal trim and hanging brackets.
        canvas.drawRoundRect(RectF(2f, h * 0.08f, w - 2f, h * 0.30f), h * 0.12f, h * 0.12f, fill().apply { color = 0xFF5E6B7A.toInt() })
        canvas.drawCircle(w * 0.08f, h * 0.5f, h * 0.14f, fill().apply { color = 0xFF39424E.toInt() })
        canvas.drawCircle(w * 0.92f, h * 0.5f, h * 0.14f, fill().apply { color = 0xFF39424E.toInt() })
        return bitmap
    }

    // ------------------------------------------------------------------
    // Drawing helpers
    // ------------------------------------------------------------------

    private fun canvasOf(width: Int, height: Int): Pair<Bitmap, Canvas> {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return bitmap to Canvas(bitmap)
    }

    private fun fill(): Paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun stroke(width: Float, color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color
    }

    // ------------------------------------------------------------------
    // Coin: spinning gold disc with a star
    // ------------------------------------------------------------------

    private fun coin(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        val cx = w / 2f
        val cy = h / 2f
        val r = w * 0.44f

        val shadow = fill().apply {
            color = Color.argb(70, 0, 0, 0)
            maskFilter = android.graphics.BlurMaskFilter(6f, android.graphics.BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawCircle(cx, cy + 5f, r, shadow)

        val body = fill().apply {
            shader = RadialGradient(
                cx - r * 0.35f, cy - r * 0.45f, r * 1.7f,
                intArrayOf(0xFFFFE9A8.toInt(), 0xFFFFC23C.toInt(), 0xFFE09A12.toInt()),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, r, body)

        canvas.drawCircle(cx, cy, r, stroke(r * 0.13f, 0xFFB7730A.toInt()))
        canvas.drawCircle(cx, cy, r * 0.68f, stroke(r * 0.075f, 0xFFB7730A.toInt()).apply { alpha = 210 })

        // Star mark.
        val star = Path()
        val outer = r * 0.44f
        val inner = outer * 0.45f
        for (i in 0 until 10) {
            val angle = Math.toRadians((i * 36 - 90).toDouble())
            val radius = if (i % 2 == 0) outer else inner
            val x = cx + (Math.cos(angle) * radius).toFloat()
            val y = cy + (Math.sin(angle) * radius).toFloat()
            if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
        }
        star.close()
        canvas.drawPath(star, fill().apply { color = 0xFFFFF3C4.toInt() })
        canvas.drawPath(star, stroke(r * 0.04f, 0xFFC8830F.toInt()))

        // Specular glint.
        val glint = fill().apply { color = Color.argb(190, 255, 255, 255) }
        canvas.drawOval(RectF(cx - r * 0.55f, cy - r * 0.72f, cx + r * 0.05f, cy - r * 0.38f), glint)
        return bitmap
    }

    // ------------------------------------------------------------------
    // Hero: chibi adventurer with red scarf
    // ------------------------------------------------------------------

    private fun hero(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        val cx = w / 2f
        val skin = 0xFFF3C39B.toInt()
        val skinShade = 0xFFDCA57A.toInt()
        val tunic = 0xFF2F7FBF.toInt()
        val tunicDark = 0xFF235F91.toInt()
        val scarf = 0xFFE2574C.toInt()
        val scarfDark = 0xFFC13F37.toInt()
        val hair = 0xFF4A3226.toInt()
        val hairLight = 0xFF6B4A36.toInt()
        val boot = 0xFF3B2F3F.toInt()
        val pants = 0xFF2E3A57.toInt()

        // Cape / scarf tail (behind everything).
        val cape = Path().apply {
            moveTo(cx + 8f, h * 0.40f)
            cubicTo(
                cx + w * 0.46f, h * 0.42f,
                cx + w * 0.42f, h * 0.66f,
                cx + w * 0.20f, h * 0.70f,
            )
            cubicTo(
                cx + w * 0.28f, h * 0.60f,
                cx + w * 0.18f, h * 0.48f,
                cx + 8f, h * 0.40f,
            )
            close()
        }
        canvas.drawPath(cape, fill().apply { color = scarfDark })
        val capeLight = Path().apply {
            moveTo(cx + 12f, h * 0.42f)
            cubicTo(
                cx + w * 0.36f, h * 0.46f,
                cx + w * 0.33f, h * 0.60f,
                cx + w * 0.20f, h * 0.65f,
            )
            cubicTo(cx + w * 0.26f, h * 0.55f, cx + w * 0.18f, h * 0.48f, cx + 12f, h * 0.42f)
            close()
        }
        canvas.drawPath(capeLight, fill().apply { color = scarf })

        // Legs and boots.
        val legTop = h * 0.66f
        val legBottom = h * 0.88f
        for (side in listOf(-1f, 1f)) {
            val lx = cx + side * w * 0.115f
            canvas.drawRoundRect(
                RectF(lx - w * 0.075f, legTop, lx + w * 0.075f, legBottom),
                w * 0.06f, w * 0.06f,
                fill().apply { color = pants },
            )
            canvas.drawRoundRect(
                RectF(lx - w * 0.085f, legBottom - h * 0.015f, lx + w * 0.085f, legBottom + h * 0.07f),
                w * 0.05f, w * 0.05f,
                fill().apply { color = boot },
            )
        }

        // Tunic.
        val tunicRect = RectF(cx - w * 0.235f, h * 0.40f, cx + w * 0.235f, h * 0.73f)
        canvas.drawRoundRect(tunicRect, w * 0.16f, w * 0.16f, fill().apply { color = tunic })
        canvas.drawRoundRect(
            RectF(cx - w * 0.235f, h * 0.40f, cx + w * 0.235f, h * 0.56f),
            w * 0.16f, w * 0.16f,
            fill().apply { color = 0xFF3B93D6.toInt() },
        )
        // Belt.
        canvas.drawRoundRect(
            RectF(cx - w * 0.225f, h * 0.60f, cx + w * 0.225f, h * 0.645f),
            w * 0.02f, w * 0.02f,
            fill().apply { color = 0xFF7A5230.toInt() },
        )
        canvas.drawRoundRect(
            RectF(cx - w * 0.045f, h * 0.595f, cx + w * 0.045f, h * 0.65f),
            w * 0.02f, w * 0.02f,
            fill().apply { color = 0xFFFFC94A.toInt() },
        )

        // Arms.
        for (side in listOf(-1f, 1f)) {
            canvas.save()
            canvas.rotate(side * 10f, cx + side * w * 0.26f, h * 0.45f)
            canvas.drawRoundRect(
                RectF(cx + side * w * 0.30f, h * 0.42f, cx + side * w * 0.42f, h * 0.62f),
                w * 0.07f, w * 0.07f,
                fill().apply { color = tunicDark },
            )
            canvas.drawCircle(cx + side * w * 0.36f, h * 0.645f, w * 0.058f, fill().apply { color = skin })
            canvas.restore()
        }

        // Scarf around the neck.
        canvas.drawRoundRect(
            RectF(cx - w * 0.20f, h * 0.355f, cx + w * 0.20f, h * 0.425f),
            w * 0.05f, w * 0.05f,
            fill().apply { color = scarf },
        )
        canvas.drawRoundRect(
            RectF(cx - w * 0.20f, h * 0.395f, cx + w * 0.20f, h * 0.425f),
            w * 0.02f, w * 0.02f,
            fill().apply { color = scarfDark },
        )

        // Head.
        val headCx = cx
        val headCy = h * 0.245f
        val headR = w * 0.26f
        canvas.drawOval(
            RectF(headCx - headR * 0.92f, headCy - headR * 0.12f, headCx + headR * 0.92f, headCy + headR * 1.55f),
            fill().apply { color = skinShade },
        )
        canvas.drawOval(
            RectF(headCx - headR, headCy - headR, headCx + headR, headCy + headR * 1.28f),
            fill().apply { color = skin },
        )

        // Ears.
        for (side in listOf(-1f, 1f)) {
            canvas.drawCircle(headCx + side * headR * 0.98f, headCy + headR * 0.42f, headR * 0.16f, fill().apply { color = skin })
        }

        // Hair: cap + fringe + side locks.
        val hairPath = Path().apply {
            moveTo(headCx - headR * 1.06f, headCy + headR * 0.20f)
            cubicTo(
                headCx - headR * 1.12f, headCy - headR * 0.95f,
                headCx - headR * 0.20f, headCy - headR * 1.30f,
                headCx + headR * 0.35f, headCy - headR * 1.05f,
            )
            cubicTo(
                headCx + headR * 1.05f, headCy - headR * 0.82f,
                headCx + headR * 1.12f, headCy - headR * 0.05f,
                headCx + headR * 1.02f, headCy + headR * 0.22f,
            )
            cubicTo(
                headCx + headR * 0.80f, headCy - headR * 0.22f,
                headCx + headR * 0.55f, headCy - headR * 0.30f,
                headCx + headR * 0.30f, headCy - headR * 0.18f,
            )
            cubicTo(
                headCx + headR * 0.02f, headCy - headR * 0.02f,
                headCx - headR * 0.42f, headCy - headR * 0.36f,
                headCx - headR * 0.72f, headCy + headR * 0.30f,
            )
            cubicTo(
                headCx - headR * 0.86f, headCy + headR * 0.48f,
                headCx - headR * 0.98f, headCy + headR * 0.42f,
                headCx - headR * 1.06f, headCy + headR * 0.20f,
            )
            close()
        }
        canvas.drawPath(hairPath, fill().apply { color = hair })

        // Fringe highlights.
        val fringe = Path().apply {
            moveTo(headCx - headR * 0.80f, headCy - headR * 0.40f)
            cubicTo(
                headCx - headR * 0.20f, headCy - headR * 0.92f,
                headCx + headR * 0.55f, headCy - headR * 0.78f,
                headCx + headR * 0.85f, headCy - headR * 0.30f,
            )
            cubicTo(
                headCx + headR * 0.45f, headCy - headR * 0.58f,
                headCx - headR * 0.20f, headCy - headR * 0.52f,
                headCx - headR * 0.80f, headCy - headR * 0.40f,
            )
            close()
        }
        canvas.drawPath(fringe, fill().apply { color = hairLight })

        // Side locks.
        for (side in listOf(-1f, 1f)) {
            val lock = Path().apply {
                moveTo(headCx + side * headR * 0.92f, headCy - headR * 0.30f)
                cubicTo(
                    headCx + side * headR * 1.05f, headCy + headR * 0.25f,
                    headCx + side * headR * 0.98f, headCy + headR * 0.55f,
                    headCx + side * headR * 0.82f, headCy + headR * 0.62f,
                )
                cubicTo(
                    headCx + side * headR * 0.90f, headCy + headR * 0.30f,
                    headCx + side * headR * 0.84f, headCy + headR * 0.05f,
                    headCx + side * headR * 0.80f, headCy - headR * 0.10f,
                )
                close()
            }
            canvas.drawPath(lock, fill().apply { color = hair })
        }

        // Face: eyes, brows, blush, smile.
        val eyeY = headCy + headR * 0.42f
        for (side in listOf(-1f, 1f)) {
            val ex = headCx + side * headR * 0.38f
            canvas.drawOval(
                RectF(ex - headR * 0.115f, eyeY - headR * 0.16f, ex + headR * 0.115f, eyeY + headR * 0.16f),
                fill().apply { color = 0xFF2A2233.toInt() },
            )
            canvas.drawCircle(ex + headR * 0.035f, eyeY - headR * 0.05f, headR * 0.045f, fill().apply { color = Color.WHITE })
            canvas.drawCircle(ex - headR * 0.03f, eyeY + headR * 0.05f, headR * 0.022f, fill().apply { color = Color.WHITE })
        }
        for (side in listOf(-1f, 1f)) {
            canvas.drawRoundRect(
                RectF(
                    headCx + side * headR * 0.48f - headR * 0.16f,
                    eyeY - headR * 0.36f,
                    headCx + side * headR * 0.48f + headR * 0.16f,
                    eyeY - headR * 0.27f,
                ),
                headR * 0.05f, headR * 0.05f,
                fill().apply { color = hair },
            )
            canvas.drawOval(
                RectF(
                    headCx + side * headR * 0.62f - headR * 0.05f,
                    eyeY + headR * 0.18f,
                    headCx + side * headR * 0.62f + headR * 0.13f,
                    eyeY + headR * 0.30f,
                ),
                fill().apply { color = Color.argb(110, 255, 120, 120) },
            )
        }
        val smile = Path().apply {
            moveTo(headCx - headR * 0.13f, eyeY + headR * 0.30f)
            quadTo(headCx, eyeY + headR * 0.46f, headCx + headR * 0.13f, eyeY + headR * 0.30f)
        }
        canvas.drawPath(smile, stroke(headR * 0.055f, 0xFF8C4A3C.toInt()))

        return bitmap
    }

    // ------------------------------------------------------------------
    // Grass tile
    // ------------------------------------------------------------------

    private fun grassTile(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        val grassTop = h * 0.24f
        val grassDeep = h * 0.42f

        // Dirt with vertical gradient.
        val dirt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, grassDeep, 0f, h.toFloat(),
                intArrayOf(0xFF7A5539.toInt(), 0xFF5A3D29.toInt(), 0xFF4A3120.toInt()),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), dirt)

        // Pebbles / dirt speckles.
        val speck = fill()
        val random = java.util.Random(7)
        for (i in 0 until 26) {
            val x = random.nextFloat() * w
            val y = grassDeep + random.nextFloat() * (h - grassDeep)
            val r = 1.5f + random.nextFloat() * 3f
            speck.color = if (i % 3 == 0) 0xFF8D6A4B.toInt() else 0xFF4A3221.toInt()
            speck.alpha = 90
            canvas.drawCircle(x, y, r, speck)
        }

        // Grass top with wavy lower edge.
        val grass = Path().apply {
            moveTo(0f, grassTop)
            var x = 0f
            var up = true
            while (x < w) {
                val next = x + w / 8f
                val y = if (up) grassDeep - h * 0.03f else grassDeep + h * 0.02f
                quadTo(x + w / 16f, y, next, grassDeep)
                x = next
                up = !up
            }
            lineTo(w.toFloat(), 0f)
            lineTo(0f, 0f)
            close()
        }
        canvas.drawPath(
            grass,
            fill().apply {
                shader = LinearGradient(
                    0f, 0f, 0f, grassDeep,
                    intArrayOf(0xFF7ED957.toInt(), 0xFF4FAE45.toInt(), 0xFF3C8C39.toInt()),
                    floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
                )
            },
        )

        // Bright grass rim.
        canvas.drawRect(0f, 0f, w.toFloat(), grassTop * 0.45f, fill().apply { color = 0xFF9BE86E.toInt() })

        // Blades.
        for (i in 0 until 7) {
            val bx = (i + 0.5f) * w / 7f + (if (i % 2 == 0) 3f else -3f)
            val blade = Path().apply {
                moveTo(bx - 3f, grassTop + 2f)
                quadTo(bx, grassTop - h * 0.10f, bx + 4f, grassTop + 2f)
                close()
            }
            canvas.drawPath(blade, fill().apply { color = 0xFF6FCB52.toInt() })
        }

        // Dark soil line under the grass.
        canvas.drawRect(0f, grassDeep - 2f, w.toFloat(), grassDeep + 3f, fill().apply { color = 0xFF3B2717.toInt() })
        return bitmap
    }

    // ------------------------------------------------------------------
    // Goal flag
    // ------------------------------------------------------------------

    private fun flag(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        val poleX = w * 0.32f
        val poleTop = h * 0.06f
        val poleBottom = h * 0.92f
        val pole = fill().apply {
            shader = LinearGradient(
                poleX - 8f, 0f, poleX + 8f, 0f,
                intArrayOf(0xFF9AA6B2.toInt(), 0xFFE3E9F0.toInt(), 0xFF8A96A3.toInt()),
                null, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(RectF(poleX - w * 0.035f, poleTop, poleX + w * 0.035f, poleBottom), 6f, 6f, pole)

        // Base.
        canvas.drawOval(
            RectF(poleX - w * 0.20f, poleBottom - h * 0.02f, poleX + w * 0.20f, poleBottom + h * 0.05f),
            fill().apply { color = 0xFF3B4351.toInt() },
        )

        // Finial.
        canvas.drawCircle(poleX, poleTop + 4f, w * 0.055f, fill().apply { color = 0xFFFFCB5B.toInt() })

        // Waving banner (green with white chevron).
        val banner = Path().apply {
            moveTo(poleX + w * 0.02f, poleTop + h * 0.02f)
            cubicTo(
                poleX + w * 0.28f, poleTop - h * 0.01f,
                poleX + w * 0.52f, poleTop + h * 0.07f,
                poleX + w * 0.73f, poleTop + h * 0.04f,
            )
            lineTo(poleX + w * 0.64f, poleTop + h * 0.19f)
            lineTo(poleX + w * 0.75f, poleTop + h * 0.34f)
            cubicTo(
                poleX + w * 0.50f, poleTop + h * 0.33f,
                poleX + w * 0.26f, poleTop + h * 0.29f,
                poleX + w * 0.02f, poleTop + h * 0.31f,
            )
            close()
        }
        canvas.drawPath(
            banner,
            fill().apply {
                shader = LinearGradient(
                    poleX, poleTop, poleX + w * 0.7f, poleTop + h * 0.34f,
                    intArrayOf(0xFF48D597.toInt(), 0xFF1FA26C.toInt()),
                    null, Shader.TileMode.CLAMP,
                )
            },
        )
        canvas.drawPath(banner, stroke(w * 0.012f, 0xFF11744C.toInt()))

        // Chevron.
        val chevron = Path().apply {
            moveTo(poleX + w * 0.20f, poleTop + h * 0.10f)
            lineTo(poleX + w * 0.30f, poleTop + h * 0.17f)
            lineTo(poleX + w * 0.20f, poleTop + h * 0.24f)
        }
        canvas.drawPath(chevron, stroke(w * 0.035f, Color.WHITE))
        return bitmap
    }

    // ------------------------------------------------------------------
    // Crate
    // ------------------------------------------------------------------

    private fun crate(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        val inset = w * 0.05f
        val rect = RectF(inset, inset, w - inset, h - inset)

        val wood = fill().apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(0xFFCF9455.toInt(), 0xFFB4773B.toInt(), 0xFF9A5F2C.toInt()),
                null, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(rect, w * 0.05f, w * 0.05f, wood)

        // Planks.
        val plankLine = stroke(w * 0.018f, 0xFF7A4720.toInt()).apply { alpha = 170 }
        for (i in 1 until 4) {
            val y = rect.top + rect.height() * i / 4f
            canvas.drawLine(rect.left + 3f, y, rect.right - 3f, y, plankLine)
        }
        // Frame.
        val frame = stroke(w * 0.07f, 0xFF8A5427.toInt())
        canvas.drawRoundRect(rect, w * 0.05f, w * 0.05f, frame)
        // Cross braces.
        val brace = stroke(w * 0.055f, 0xFF9C6331.toInt())
        canvas.drawLine(rect.left + w * 0.07f, rect.top + h * 0.07f, rect.right - w * 0.07f, rect.bottom - h * 0.07f, brace)
        canvas.drawLine(rect.right - w * 0.07f, rect.top + h * 0.07f, rect.left + w * 0.07f, rect.bottom - h * 0.07f, brace)
        // Nails.
        for (x in listOf(rect.left + w * 0.09f, rect.right - w * 0.09f)) {
            for (y in listOf(rect.top + h * 0.09f, rect.bottom - h * 0.09f)) {
                canvas.drawCircle(x, y, w * 0.018f, fill().apply { color = 0xFF5A3416.toInt() })
            }
        }
        // Top highlight.
        canvas.drawRoundRect(
            RectF(rect.left + 4f, rect.top + 4f, rect.right - 4f, rect.top + h * 0.10f),
            w * 0.03f, w * 0.03f,
            fill().apply { color = Color.argb(60, 255, 255, 255) },
        )
        return bitmap
    }

    // ------------------------------------------------------------------
    // Parallax hills
    // ------------------------------------------------------------------

    private fun hills(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)

        fun ridge(points: FloatArray, ridgeColor: Int, offsetY: Float) {
            val path = Path()
            path.moveTo(0f, h.toFloat())
            path.lineTo(0f, points[0] * h + offsetY)
            var i = 1
            while (i < points.size) {
                val x = w.toFloat() * i / (points.size - 1)
                val y = points[i] * h + offsetY
                val prevX = w.toFloat() * (i - 1) / (points.size - 1)
                val prevY = points[i - 1] * h + offsetY
                path.cubicTo(
                    (prevX + x) / 2f, prevY,
                    (prevX + x) / 2f, y,
                    x, y,
                )
                i++
            }
            path.lineTo(w.toFloat(), h.toFloat())
            path.close()
            canvas.drawPath(path, fill().apply { color = ridgeColor })
        }

        ridge(floatArrayOf(0.72f, 0.42f, 0.30f, 0.55f, 0.34f, 0.48f, 0.66f, 0.38f, 0.58f, 0.74f), 0xFF8FB7C6.toInt(), 40f)
        ridge(floatArrayOf(0.85f, 0.55f, 0.46f, 0.68f, 0.44f, 0.60f, 0.38f, 0.62f, 0.72f, 0.86f), 0xFF6FA3AE.toInt(), -10f)
        ridge(floatArrayOf(0.95f, 0.70f, 0.60f, 0.78f, 0.56f, 0.72f, 0.52f, 0.74f, 0.84f, 0.96f), 0xFF4F7F60.toInt(), -40f)

        // Trees on the nearest ridge.
        val treePaint = fill().apply { color = 0xFF35614A.toInt() }
        val trunk = fill().apply { color = 0xFF4A3A2A.toInt() }
        val random = java.util.Random(11)
        for (i in 0 until 14) {
            val x = w * (i + 0.5f) / 14f + random.nextFloat() * 20f
            val baseY = h * (0.86f) + random.nextFloat() * 12f
            val height = 46f + random.nextFloat() * 34f
            canvas.drawRect(x - 4f, baseY - height * 0.5f, x + 4f, baseY, trunk)
            val crown = Path().apply {
                moveTo(x, baseY - height)
                lineTo(x - height * 0.36f, baseY - height * 0.30f)
                lineTo(x + height * 0.36f, baseY - height * 0.30f)
                close()
            }
            canvas.drawPath(crown, treePaint)
        }

        // Haze at the bottom.
        val haze = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, h * 0.55f, 0f, h.toFloat(),
                intArrayOf(Color.TRANSPARENT, 0x88DDEEF2.toInt()),
                null, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, h * 0.55f, w.toFloat(), h.toFloat(), haze)
        return bitmap
    }

    // ------------------------------------------------------------------
    // Clouds
    // ------------------------------------------------------------------

    private fun clouds(w: Int, h: Int): Bitmap {
        val (bitmap, canvas) = canvasOf(w, h)
        fun puff(cx: Float, cy: Float, r: Float, alpha: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy - r * 0.25f, r * 1.35f,
                    intArrayOf(Color.argb(alpha, 255, 255, 255), Color.argb(alpha / 2, 255, 255, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(cx, cy, r * 1.35f, p)
        }
        puff(w * 0.18f, h * 0.62f, h * 0.22f, 235)
        puff(w * 0.30f, h * 0.48f, h * 0.28f, 245)
        puff(w * 0.44f, h * 0.55f, h * 0.24f, 235)
        puff(w * 0.55f, h * 0.66f, h * 0.18f, 220)
        puff(w * 0.72f, h * 0.58f, h * 0.20f, 210)
        puff(w * 0.84f, h * 0.68f, h * 0.14f, 190)
        // Flattened bottom haze.
        val base = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.5f, h * 0.66f, w * 0.36f,
                intArrayOf(Color.argb(160, 255, 255, 255), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP,
            )
        }
        canvas.drawOval(RectF(w * 0.12f, h * 0.55f, w * 0.9f, h * 0.82f), base)
        return bitmap
    }

    /** Small rounded "sun" used behind the welcome screen. */
    fun sun(radiusPx: Int): Bitmap {
        val size = radiusPx * 4
        val (bitmap, canvas) = canvasOf(size, size)
        val c = size / 2f
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                c, c, radiusPx * 2f,
                intArrayOf(0x66FFE08A, 0x22FFD166, Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(c, c, radiusPx * 2f, glow)
        canvas.drawCircle(
            c, c, radiusPx.toFloat(),
            fill().apply {
                shader = RadialGradient(
                    c - radiusPx * 0.3f, c - radiusPx * 0.35f, radiusPx * 1.4f,
                    intArrayOf(0xFFFFF3C2.toInt(), 0xFFFFD166.toInt()),
                    null, Shader.TileMode.CLAMP,
                )
            },
        )
        return bitmap
    }

    /** World-space size of a built-in texture, keyed by asset source. */
    fun worldSize(source: String): Vec2? = when (source) {
        "builtin:coin" -> Vec2(48f, 48f)
        "builtin:hero" -> Vec2(88f, 132f)
        "builtin:grass" -> Vec2(128f, 128f)
        "builtin:flag" -> Vec2(96f, 160f)
        "builtin:crate" -> Vec2(96f, 96f)
        "builtin:hills" -> Vec2(640f, 260f)
        "builtin:clouds" -> Vec2(400f, 160f)
        "builtin:walker" -> Vec2(84f, 84f)
        "builtin:flyer" -> Vec2(80f, 80f)
        "builtin:spike" -> Vec2(160f, 56f)
        "builtin:checkpoint" -> Vec2(64f, 128f)
        "builtin:gate" -> Vec2(96f, 220f)
        "builtin:lift" -> Vec2(256f, 48f)
        "builtin:hero_sheet" -> Vec2(352f, 264f)
        else -> null
    }
}
