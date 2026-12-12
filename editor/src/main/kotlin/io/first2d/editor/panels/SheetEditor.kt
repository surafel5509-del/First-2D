package io.first2d.editor.panels

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.utils.Align
import io.first2d.assets.Sheets
import io.first2d.assets.Slicing
import io.first2d.editor.*
import io.first2d.editor.ui.*
import io.first2d.engine.*
import kotlin.math.*

/**
 * Sprite sheet and animation editing: grid or automatic slicing, clip selection with per-frame
 * preview, FPS and loop control. Every frame rectangle is drawn over the real sheet pixels, and
 * only the selected frame is played back, so what the designer sees is what ships.
 */
class SheetEditor(private val app: Studio) {
    private val ui get() = app.ui
    private val doc get() = app.doc
    private var frame = 0
    private var clock = 0f
    private var playing = true
    var active = false

    private val target get() = doc.primary?.takeIf { it.sprite != null }
    private val editable get() = app.player == null
    private val file get() = target?.sprite?.image?.let { app.store.assets.resolve(it) }

    fun toggle() { active = !active; frame = 0; clock = 0f }

    fun update(dt: Float) {
        if (!active || !playing) return
        val clip = current ?: return
        if (clip.frames.isEmpty()) return
        clock += dt
        val step = 1f / clip.fps.coerceAtLeast(.1f)
        while (clock >= step) { clock -= step; frame = (frame + 1) % clip.frames.size }
    }

    private val animator get() = target?.animation
    private val current get() = animator?.let { it.clips.getOrNull(it.start) }

    fun draw(a: Area) = with(ui) {
        fill(a.x, a.y, a.w, a.h, Ink.BACK)
        val e = target
        if (e == null) {
            text("Select an object with a sprite to author its animation", a.x, a.y + a.h / 2, a.w, Ink.MUTED, 13, align = Align.center)
            return@with
        }
        val clips = Area(a.x, a.y, a.w, 34)
        clip(clips)
        clipBar(clips, e)
        clip(a)
        val bars = if (a.h > 260) 40 else 0
        val track = if (a.h > 340) 62 else 0
        val body = Area(a.x, clips.bottom, a.w, a.h - clips.h - bars - track)
        val sheet = file
        val side = if (body.w > 460) minOf(200, body.w / 3) else 0
        if (side > 0) preview(Area(body.x + 10, body.y + 8, side - 10, body.h - 16), e, sheet)
        sheetArea(Area(body.x + side + 10, body.y + 8, body.w - side - 20, body.h - 16), e, sheet)
        if (track > 0) timeline(Area(a.x, a.bottom - bars - track, a.w, track), e)
        if (bars > 0) controls(Area(a.x, a.bottom - bars, a.w, bars), e)
        clip(null)
    }

    private fun clipBar(area: Area, e: Entity) = with(ui) {
        val list = animator?.clips.orEmpty()
        var x = area.x + 8
        for ((i, item) in list.withIndex()) {
            val width = min(150, 28 + item.name.length * 7)
            if (x + width > area.end - 40) break
            val selected = animator?.start == i
            if (selected) { fill(x, area.y + 4, width, 26, Ink.SELECT); fill(x, area.y + 4, 2, 26, Ink.BLUE) }
            text(item.name, x + 10, area.y + 17, width - 14, if (selected) Ink.WHITE else Ink.SOFT, 12, selected)
            if (hit(x, area.y + 4, width, 26)) later { app.doc.select(e.id); doc.edit { animator?.start = i }; frame = 0; clock = 0f }
            x += width + 4
        }
        if (editable) {
            if (button("plus", "New clip", area.end - 34, area.y + 2, size = 16)) later {
                app.ask("Clip name", "Run") { name ->
                    val clean = name.trim().ifEmpty { return@ask }
                    app.attempt {
                        doc.edit {
                            val anim = e.animation ?: Slicing.animator(listOf(Slicing.clip("Idle", emptyList()))).also { e.animation = it }
                            if (anim.clips.none { it.name == clean }) anim.clips.add(Slicing.clip(clean, emptyList()))
                            anim.start = anim.clips.indexOfFirst { it.name == clean }
                        }
                        frame = 0
                    }
                }
            }
            if (button("trash-2", "Delete clip", area.end - 66, area.y + 2, size = 15, enabled = (animator?.clips?.size ?: 0) > 1)) later {
                app.attempt { doc.edit {
                    val anim = e.animation ?: return@edit
                    if (anim.clips.size > 1) { anim.clips.removeAt(anim.start.coerceIn(0, anim.clips.size - 1)); anim.start = 0 }
                }; frame = 0 }
            }
        }
    }

    private fun preview(area: Area, e: Entity, sheet: java.io.File?) = with(ui) {
        fill(area.x, area.y, area.w, area.h, Ink.PANEL)
        text("PREVIEW", area.x + 10, area.y + 14, area.w - 20, Ink.MUTED, 10, true)
        val box = Area(area.x + 8, area.y + 24, area.w - 16, area.h - 36)
        val item = current?.frames?.getOrNull(frame)
        val image = sheet?.takeIf { it.isFile }?.let { e.sprite?.let { s -> app.resources.image(s.image) } }
        if (image != null && item != null) {
            // The preview replays the animation by offsetting into the sheet region copy.
            val region = com.badlogic.gdx.graphics.g2d.TextureRegion(image.texture, item.x, item.y, item.w, item.h)
            picture(region, box.x, box.y, box.w, box.h)
            border(box.x, box.y, box.w, box.h, Ink.EDGE)
            val label = "${item.w}×${item.h} @ ${item.x},${item.y}"
            text(label, box.x, box.bottom - 8, box.w, Ink.DIM, 10, align = Align.center)
        } else if (image != null) {
            picture(image, box.x, box.y, box.w, box.h)
            text("No frames sliced", box.x, box.bottom - 8, box.w, Ink.GOLD, 10, align = Align.center)
        } else {
            text("No sheet pixels", box.x, box.y + box.h / 2, box.w, Ink.DIM, 11, align = Align.center)
        }
    }

    private fun sheetArea(area: Area, e: Entity, sheet: java.io.File?) = with(ui) {
        val frames = current?.frames.orEmpty()
        if (sheet == null || !sheet.isFile) {
            text("Sprite image is missing: ${e.sprite?.image.orEmpty()}", area.x + 6, area.y + 26, area.w - 12, Ink.RED, 12)
            if (editable && push("Choose image", "image", area.x + 6, area.y + 44, 124, 28)) later {
                app.ask("Image path (relative to assets)", e.sprite?.image.orEmpty()) { path ->
                    app.attempt { doc.edit { e.sprite?.image = path.trim() }; frame = 0 }
                }
            }
            return@with
        }
        val image = app.resources.image(e.sprite?.image.orEmpty())
        val scale = min(area.w.toFloat() / image.regionWidth, area.h.toFloat() / image.regionHeight)
        val w = (image.regionWidth * scale).roundToInt().coerceAtLeast(1)
        val h = (image.regionHeight * scale).roundToInt().coerceAtLeast(1)
        val ox = area.x + (area.w - w) / 2
        val oy = area.y + (area.h - h) / 2
        fill(ox, oy, w, h, 0x0d1017ff, .9f)
        picture(image, ox, oy, w, h)
        for ((i, f) in frames.withIndex()) {
            val x = ox + (f.x * scale).roundToInt()
            val y = oy + ((image.regionHeight - f.y - f.h) * scale).roundToInt()
            val fw = max(2, (f.w * scale).roundToInt())
            val fh = max(2, (f.h * scale).roundToInt())
            val current = i == frame
            border(x, y, fw, fh, if (current) Ink.BLUE else Ink.EDGE, if (current) 2 else 1)
            if (current) fill(x, y, fw, fh, Ink.BLUE, .13f)
            if (hit(x, y, fw, fh)) later { frame = i; playing = false }
        }
        if (frames.isEmpty()) text("Slice the sheet to create frames", area.x, area.y + area.h / 2, area.w, Ink.GOLD, 12, align = Align.center)
        val info = "${image.regionWidth}×${image.regionHeight} sheet · ${frames.size} frames"
        text(info, ox, oy + h + 13, maxOf(w, 40), Ink.MUTED, 10, align = Align.center)
    }

    /**
     * Key track for transform animation. Clicking the strip scrubs the clip, dragging a key retimes
     * it and the diamond buttons add or remove a key at the playhead.
     */
    private fun timeline(area: Area, e: Entity) = with(ui) {
        fill(area.x, area.y, area.w, area.h, Ink.PANEL)
        fill(area.x, area.y, area.w, 1, Ink.BASE)
        val item = current
        text("TIMELINE", area.x + 10, area.y + 12, 80, Ink.MUTED, 10, true)
        if (item == null) { text("Select a clip", area.x + 10, area.y + 32, area.w - 20, Ink.DIM, 11); return@with }
        val span = io.first2d.project.Tween.duration(item).coerceAtLeast(.25f)
        val trackX = area.x + 96
        val trackW = max(60, area.end - trackX - 78)
        val lane = area.y + 30
        val play = (area.x + 10)
        text("%.2fs".format(span), play, area.y + 12, 84, Ink.SOFT, 10)
        fill(trackX, lane - 1, trackW, 2, Ink.EDGE)
        fun timeAt(x: Int) = ((x - trackX).toFloat() / trackW * span).coerceIn(0f, span)
        fun xAt(t: Float) = trackX + (t / span * trackW).roundToInt()
        // Playhead
        val head = if (item.keys.isEmpty()) xAt(item.frames.size.coerceAtLeast(1) / item.fps.coerceAtLeast(.1f) % span) else xAt(elapsedOf(item))
        fill(head, lane - 9, 1, 20, Ink.BLUE)
        if (pointer.click && hover(trackX, lane - 8, trackW, 18)) later {
            app.attempt { doc.edit { timeline_scrub(item, timeAt(pointer.x)) } }
        }
        for (key in item.keys.toList()) {
            val x = xAt(key.time)
            val over = hover(x - 6, lane - 6, 12, 12)
            icon("diamond", x, lane, 11, if (over) Ink.WHITE else Ink.GOLD)
            if (over) hint("Key %.2fs".format(key.time) + " — drag to retime, right-click to delete")
            val id = "key${key.hashCode()}"
            if (pointer.pressed && over && pointer.capture.isEmpty()) pointer.capture = id
            // A drag is one undo entry: begin on press, move inside the open transaction, finish on
            // release. Calling edit() per mouse-move would flood history with hundreds of steps.
            if (pointer.capture == id && pointer.held) {
                val next = timeAt(pointer.x)
                if (next != key.time) app.attempt {
                    if (!doc.editing) doc.begin()
                    key.time = next
                    item.keys.sortBy { it.time }
                }
            }
            if (pointer.released && pointer.capture == id) {
                if (doc.editing) app.attempt { doc.finish() }
                pointer.capture = ""
            }
            if (over && pointer.context && pointer.released) later { app.attempt { doc.edit { item.keys.remove(key) } } }
        }
        if (editable) {
            if (button("diamond", "Add key at playhead", area.end - 70, area.y + 3, size = 14)) later {
                app.attempt { doc.edit {
                    val t = elapsedOf(item).coerceAtMost(span)
                    val snapped = (t * 20f).roundToInt() / 20f
                    io.first2d.project.Tween.key(item, snapped)
                } }
            }
            if (button("trash-2", "Delete key at playhead", area.end - 38, area.y + 3, size = 14, enabled = item.keys.isNotEmpty())) later {
                app.attempt { doc.edit {
                    val t = elapsedOf(item)
                    item.keys.minByOrNull { abs(it.time - t) }?.takeIf { abs(it.time - t) < span / 24f }?.let { item.keys.remove(it) }
                } }
            }
        }
        text("${item.keys.size} keys", area.end - 74, area.y + 24, 66, Ink.DIM, 9, align = Align.right)
    }

    private fun elapsedOf(item: Clip): Float {
        val a = animator ?: return 0f
        val span = io.first2d.project.Tween.duration(item)
        return if (span <= 0f) 0f else a.elapsed % span
    }

    /** Scrubbing keyed clips retimes the animator so the preview and the timeline agree. */
    private fun timeline_scrub(item: Clip, time: Float) {
        val a = animator ?: return
        a.elapsed = time
        a.frame = (time * item.fps).toInt().coerceIn(0, maxOf(0, item.frames.size - 1))
    }

    private fun controls(area: Area, e: Entity) = with(ui) {
        fill(area.x, area.y, area.w, area.h, Ink.PANEL)
        fill(area.x, area.y, area.w, 1, Ink.BASE)
        var x = area.x + 10
        val item = current
        if (button(if (playing) "pause" else "play", if (playing) "Pause preview" else "Play preview", x, area.y + 5, playing && item != null, size = 16)) later {
            playing = !playing; clock = 0f
        }
        x += 38
        if (item != null) {
            if (button("chevron-left", "Previous frame", x, area.y + 5, size = 16)) later {
                frame = if (frame <= 0) maxOf(0, item.frames.size - 1) else frame - 1; playing = false
            }
            x += 30
            text("${if (item.frames.isEmpty()) 0 else frame + 1}/${item.frames.size}", x, area.y + 20, 52, Ink.SOFT, 11, align = Align.center)
            x += 54
            if (button("chevron-right", "Next frame", x, area.y + 5, size = 16)) later {
                frame = if (item.frames.isEmpty()) 0 else (frame + 1) % item.frames.size; playing = false
            }
            x += 40
        }
        if (button(if (item?.loop == true) "refresh-cw" else "arrow-right", "Loop clip", x, area.y + 5, item?.loop == true, size = 15)) later {
            app.attempt { doc.edit { item?.loop = item?.loop != true } }
        }
        x += 34
        if (editable && push("${item?.fps?.roundToInt() ?: 8} fps", "gauge", x, area.y + 6, 74, 26)) later {
            app.ask("Frames per second", (item?.fps ?: 8f).toString()) { value ->
                val fps = value.trim().toFloatOrNull() ?: return@ask
                app.attempt { doc.edit { item?.fps = fps.coerceIn(.5f, 120f) } }
            }
        }
        if (area.w > 460 && item != null) {
            val label = if (item.name.isEmpty()) "unnamed" else item.name
            text("clip: $label", x + 84, area.y + 20, area.w - (x - area.x) - 260, Ink.MUTED, 11)
        }
        if (editable) {
            if (push("Grid slice", "scissors", area.end - 216, area.y + 6, 116, 26)) later { slice(e) }
            if (push("Auto detect", "sparkles", area.end - 94, area.y + 6, 86, 26)) later { detect(e) }
        }
    }

    private fun slice(e: Entity) = app.ask("Grid slice: columns,rows[,margin,spacing]", "4,1", false) { text ->
        val parts = text.split(',').mapNotNull { it.trim().toIntOrNull() }
        if (parts.size < 2) { app.report("Expected columns,rows"); return@ask }
        val sheet = file
        if (sheet == null || !sheet.isFile) { app.report("Choose a sheet image first"); return@ask }
        app.attempt {
            val pixmap = com.badlogic.gdx.graphics.Pixmap(Gdx.files.absolute(sheet.absolutePath))
            try {
                val frames = Slicing.grid(pixmap.width, pixmap.height, parts[0], parts[1],
                    parts.getOrElse(2) { 0 }, parts.getOrElse(2) { 0 },
                    parts.getOrElse(3) { 0 }, parts.getOrElse(3) { 0 })
                apply(e, Slicing.names(frames, "frame"))
                app.report("Sliced ${frames.size} frames from ${pixmap.width}×${pixmap.height}")
            } finally { pixmap.dispose() }
        }
    }

    private fun detect(e: Entity) {
        val sheet = file ?: return
        if (!sheet.isFile) { app.report("Choose a sheet image first"); return }
        app.attempt {
            val frames = Sheets.detect(sheet)
            if (frames.isEmpty()) { app.report("No transparent gutters found; use grid slicing"); return@attempt }
            apply(e, Slicing.names(frames, "frame"))
            app.report("Detected ${frames.size} frames")
        }
    }

    /** Slicing replaces the frames of the current clip and keeps the clip name and cursor valid. */
    private fun apply(e: Entity, frames: List<Frame>) {
        val name = current?.name ?: "Idle"
        val fps = current?.fps ?: 8f
        val loop = current?.loop ?: true
        val others = animator?.clips.orEmpty().filter { it.name != name }
        val rebuilt = Slicing.clip(name, frames, fps, loop)
        doc.edit {
            e.animation = Slicing.animator(listOf(rebuilt) + others)
            e.animation!!.start = 0
        }
        frame = 0; clock = 0f
    }
}
