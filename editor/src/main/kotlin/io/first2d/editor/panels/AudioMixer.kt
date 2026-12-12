package io.first2d.editor.panels

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.utils.Align
import kotlin.math.min
import io.first2d.editor.Studio
import io.first2d.editor.ui.Area
import io.first2d.editor.ui.Ink
import io.first2d.runtime.Audio
import io.first2d.engine.Bus
import io.first2d.engine.Mix
import io.first2d.project.Codec

/**
 * Project mix, with auditioning.
 *
 * The project stores one [Mix]; this panel edits it and plays a preview through the same
 * [Audio] implementation the game uses, so the volume a designer hears is the volume the build
 * applies. Previews are cheap to restart, so dragging a fader re-triggers it rather than trying to
 * interpolate a channel that may already have finished.
 */
class AudioMixer(val app: Studio) {
    private val ui get() = app.ui
    var open = false
        private set
    private var preview = ""
    private var previewBus = Bus.SFX
    private var lastPlay = 0L
    private var audio: Audio? = null

    private val mix get() = app.doc.project.mix

    fun show() { open = true }
    fun dispose() { audio?.dispose(); audio = null }
    fun hide() { open = false }

    private fun engine(): Audio {
        audio?.let { it.mix = mix; return it }
        return Audio(Gdx.files.absolute(app.store.assets.absolutePath), mix).also { audio = it }
    }

    /** Plays a real asset so the faders can be judged by ear, not by number. */
    fun audition(path: String, bus: Bus) {
        if (path.isEmpty()) return
        preview = path; previewBus = bus
        play()
    }

    private fun play() {
        val player = engine()
        val now = System.currentTimeMillis()
        if (now - lastPlay < 60) return
        lastPlay = now
        player.mix = mix
        app.attempt { player.play(preview, previewBus, 1f, false) }
    }

    fun draw(a: Area) = with(ui) {
        if (!open) return@with
        fill(0, 0, w, h, 0x0a0c11, .74f)
        val width = min(420, w - 24)
        val height = min(430, h - 24)
        val x = (w - width) / 2
        val y = (h - height) / 2
        card(x, y, width, height, Ink.BACK, 1f)
        border(x, y, width, height, Ink.EDGE)
        icon("sliders-horizontal", x + 24, y + 26, 17, Ink.CYAN)
        text("Audio mix", x + 42, y + 26, width - 120, Ink.TEXT, 15, true)
        if (button("x", "Close", x + width - 42, y + 14, size = 17)) later { hide() }
        fill(x, y + 46, width, 1, Ink.EDGE)
        var cursor = y + 66
        cursor = fader("Master", mix.master, x, cursor, width) { mix.master = it }
        cursor = fader("Music", mix.music, x, cursor, width) { mix.music = it }
        cursor = fader("SFX", mix.sfx, x, cursor, width) { mix.sfx = it }
        cursor += 6
        text("Preview", x + 22, cursor, width - 44, Ink.MUTED, 12)
        cursor += 16
        val sounds = app.browser.files.filter { it.substringAfterLast('.').lowercase() in setOf("wav", "ogg") }
        if (sounds.isEmpty()) {
            text("No audio assets in this project", x + 22, cursor + 14, width - 44, Ink.MUTED, 12)
        } else {
            val shown = if (preview in sounds || preview.isEmpty()) sounds else listOf(preview) + sounds
            for (file in shown.take(7)) {
                val active = file == preview
                fill(x + 20, cursor, width - 40, 26, if (active) Ink.SELECT else Ink.CARD)
                icon(if (active) "play" else "audio-lines", x + 34, cursor + 13, 14,
                    if (active) Ink.CYAN else Ink.SOFT)
                text(file.substringAfterLast('/'), x + 48, cursor + 13, width - 140, Ink.TEXT, 12)
                if (hit(x + 20, cursor, width - 96, 26)) later { audition(file, Bus.SFX) }
                if (button("music", "Audition on the music bus", x + width - 60, cursor + 4, size = 14,
                        color = if (active && previewBus == Bus.MUSIC) Ink.CYAN else Ink.SOFT)) {
                    later { audition(file, Bus.MUSIC) }
                }
                cursor += 28
            }
        }
        fill(x, y + height - 30, width, 1, Ink.EDGE)
        text("Changes apply to the running game immediately", x + 22, y + height - 15, width - 140, Ink.MUTED, 11)
        text("${(mix.master * 100).toInt()}%", x + width - 70, y + height - 15, 50, Ink.SOFT, 12, align = Align.right)
    }

    /** One labelled slider; returns the y for the next row. */
    private fun fader(name: String, value: Float, x: Int, y: Int, width: Int, set: (Float) -> Unit): Int = with(ui) {
        text(name, x + 22, y + 10, 80, Ink.SOFT, 12)
        val trackX = x + 96
        val trackW = width - 190
        fill(trackX, y + 7, trackW, 6, Ink.EDGE)
        fill(trackX, y + 7, (trackW * value).toInt(), 6, Ink.CYAN)
        fill(trackX + (trackW * value).toInt() - 4, y + 3, 8, 14, Ink.WHITE)
        val over = hover(trackX, y, trackW, 20)
        if (over && ui.pointer.held) {
            // Dragging the handle is the only way to set a value the user can see while they do it.
            app.doc.edit { set(((ui.pointer.x - trackX).toFloat() / trackW).coerceIn(0f, 1f)) }
            if (preview.isNotEmpty()) play()
        }
        text("${(value * 100).toInt()}", x + width - 86, y + 10, 40, Ink.MUTED, 11, align = Align.right)
        if (button("rotate-ccw", "Reset $name", x + width - 46, y + 4, size = 13)) later {
            app.doc.edit { set(1f) }
        }
        y + 30
    }

    /** Shape of the saved document, used by the status bar so a mix change marks the project dirty. */
    fun encoded(): String = Codec.encode(mix)
}
