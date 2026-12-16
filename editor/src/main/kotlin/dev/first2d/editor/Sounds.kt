package dev.first2d.editor

import dev.first2d.engine.audio.Bus
import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.projects.SoundAsset
import dev.first2d.projects.SoundPreset
import dev.first2d.runtime.*
import kotlin.math.roundToInt

internal fun Workspace.assetTabs(ui: Ui, area: Box) = with(ui) {
    val tab = area.copy(w = 141f, y = area.y + 3f, h = 44f)
    fun option(rect: Box, title: String, icon: String, target: Sheet) {
        val active = sheet == target
        if (active) s.rect(rect, Theme.active, 9f)
        val color = if (active) Theme.accent else Theme.muted
        icon(icon, rect.copy(w = 43f), color, 18f)
        s.text(title, rect.x + 42f, rect.cy, 15f, color, Weight.MEDIUM)
        feedback(rect)
        controls.hit(rect, title.substringBefore(" (")) { sheet = target }
    }
    option(tab, "Images (${session.project.images.size})", "images", Sheet.ASSETS)
    option(tab.translate(145f, 0f), "Audio (${session.project.sounds.size})", "music", Sheet.AUDIO)
    option(tab.translate(290f, 0f), "Prefabs (${session.project.prefabs.size})", "box", Sheet.PREFABS)
}

internal fun Workspace.sounds(ui: Ui) = with(ui) {
    val area = modal("Assets", 664f, 434f) { sheet = null }
    val header = Box(area.x + 22f, area.y + 60f, area.w - 44f, 50f)
    button(Box(area.right - 229f, area.y + 11f, 166f, 42f), "Sound library", "audio-waveform", font = 14f) { sheet = Sheet.SOUNDS }
    assetTabs(this, header)
    button(header.copy(x = header.right - 172f, w = 172f), if (importing) "Importing…" else "Import audio",
        "upload", true) { importSound() }
    val sounds = session.project.sounds
    val list = Box(header.x, header.bottom + 12f, header.w, area.bottom - header.bottom - 34f)
    if (sounds.isEmpty()) {
        s.rect(list, Theme.bg, 12f)
        icon("audio-lines", list.translate(0f, -40f), Theme.muted, 40f)
        s.text("Import music and effects", list.cx, list.cy + 10f, 18f, Theme.text, Weight.MEDIUM, Align.CENTER)
        s.text("Choose a game event for each sound. Up to 16 MB per file.", list.cx, list.cy + 41f,
            15f, Theme.muted, align = Align.CENTER)
    } else scrollable(list, sheetScroll, sounds.size * 68f) { start ->
        sounds.asReversed().forEachIndexed { i, sound ->
            val row = Box(list.x, start + 68f * i, list.w - 8f, 60f)
            if (row.bottom > list.y && row.y < list.bottom) soundRow(this, sound, row)
        }
    }
}

private fun Workspace.soundRow(ui: Ui, sound: SoundAsset, row: Box) = with(ui) {
    val audio = studio.host.audio
    val active = audition == sound.id
    val pause = active && !pausedAudio
    val play = Box(row.x, row.cy - 22f, 44f, 44f)
    tool(play, if (pause) "pause" else "play", if (pause) "Pause audio" else "Play audio", active) {
        when {
            !active -> {
                stopSound()
                audition = sound.id
                auditionVoice = audio.start(sound.path(session.project.id), sound.volume, Bus.UI) { auditionEnded(sound.id) }
            }
            pause -> { auditionVoice?.pause(); pausedAudio = true }
            else -> { auditionVoice?.resume(); pausedAudio = false }
        }
    }
    if (active) tool(play.translate(48f, 0f), "square", "Stop audio", size = 17f) { stopSound() }
    label(sound.name, row.x + 100f, row.cy, row.w - 414f, 15f, weight = Weight.MEDIUM)
    val cue = Box(row.right - 302f, row.cy - 21f, 132f, 42f)
    button(cue, sound.cue.title, font = 14f) { soundId = sound.id; sheet = Sheet.CUE }
    val volume = (sound.volume * 100).roundToInt()
    val level = cue.translate(142f, 0f).copy(w = 96f)
    button(level, "$volume%", "volume-2", font = 14f) {
        studio.host.input("Volume (0–100)", volume.toString(), numeric = true) { value ->
            val adjusted = value.toIntOrNull()
            if (adjusted == null || adjusted !in 0..100) studio.inform("Enter a volume from 0 to 100.")
            else {
                session.updateSound(sound.copy(volume = adjusted / 100f))
                auditionVoice?.volume(adjusted / 100f)
            }
        }
    }
    tool(play.copy(x = row.right - 50f), "trash-2", "Remove ${sound.name}", size = 18f) {
        if (active) stopSound()
        session.removeSound(sound)
        studio.inform("Audio removed. Use Undo to restore it.")
    }
}

private fun Workspace.importSound() {
    stopSound()
    importing = true
    studio.host.pickSound { result ->
        val source = result?.getOrNull()
        if (source == null) {
            importing = false
            result?.exceptionOrNull()?.let { studio.inform(it.message ?: "Cannot open this sound.") }
            studio.host.redraw()
        } else {
            val id = session.project.id
            studio.host.disk({ studio.store.saveSound(id, source) }) { write ->
                importing = false
                write.fold({ session.addSound(source.info); sheetScroll.reset() },
                    { studio.inform(it.message ?: "Audio import failed.") })
                studio.host.redraw()
            }
        }
    }
}

internal fun Workspace.soundLibrary(ui: Ui) = with(ui) {
    val area = modal("Sound library", 544f, 366f) { sheet = Sheet.AUDIO }
    val first = Box(area.x + 19f, area.y + 70f, area.w - 38f, 61f)
    SoundPreset.entries.forEachIndexed { i, item ->
        val row = first.translate(0f, 65f * i)
        val exists = session.project.sounds.firstOrNull { it.preset == item }
        s.rect(row, Theme.elevated, 9f)
        icon(if (i == 0) "music" else "audio-waveform", row.copy(w = 53f), Theme.accent, 22f)
        s.text(item.label, row.x + 56f, row.cy - 11f, 16f, Theme.text, Weight.MEDIUM)
        s.text(item.suggested.title, row.x + 56f, row.cy + 12f, 14f, Theme.muted)
        val button = Box(row.right - 122f, row.cy - 20f, 112f, 40f)
        if (exists == null) button(button, "Add", "plus", true, font = 14f) {
            val cue = if (session.project.sounds.any { it.cue == item.suggested }) dev.first2d.engine.audio.Cue.NONE else item.suggested
            session.addSound(item.asset(cue)); sheet = Sheet.AUDIO
        } else button(button, "View", "check", font = 14f) { sheet = Sheet.AUDIO }
    }
}
