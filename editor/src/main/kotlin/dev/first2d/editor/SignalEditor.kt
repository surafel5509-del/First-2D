package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.engine.scene.Role
import dev.first2d.engine.scene.drawOrder
import dev.first2d.engine.script.*
import dev.first2d.projects.spritePath
import dev.first2d.runtime.*

/** Keep each type of reference separate so trying another command doesn't lose the current selection. */
internal class SignalDraft(val index: Int = -1, link: Signal? = null) {
    var event = link?.event ?: Event.START
    var condition = link?.condition ?: Condition.ALWAYS
    var command = link?.command ?: Command.MESSAGE
    var source = link?.source
    var millis = link?.millis ?: 1000
    var target = link?.takeIf { it.command.targetsObject }?.value
    var scene = link?.takeIf { it.command == Command.LOAD }?.value
    var message = link?.takeIf { it.command == Command.MESSAGE }?.value.orEmpty()
    var pickingSource = false

    fun build(): Signal {
        val value = when (command) {
            Command.MESSAGE -> message.also { require(it.isNotBlank()) { "Enter a message." } }
            Command.LOAD -> requireNotNull(scene) { "Choose a destination scene." }
            else -> requireNotNull(target) { "Choose a target object." }
        }
        return Signal(event, condition, command, value, source.takeIf { event.contact }, if (event.timed) millis else 1000)
    }
}

private fun Workspace.objectName(id: String?) = session.scene.objects.find { it.id == id }?.name
private fun Workspace.sceneName(id: String?) = session.project.scenes.find { it.id == id }?.name

internal fun Workspace.signalSource(link: Signal) = when (link.event) {
    Event.START -> link.event.title
    Event.ENTER -> "Touch · ${objectName(link.source) ?: "?"}"
    Event.LEAVE -> "Leave · ${objectName(link.source) ?: "?"}"
    Event.AFTER -> "After ${link.millis} ms"
    Event.EVERY -> "Every ${link.millis} ms"
}

internal fun Workspace.signalAction(link: Signal) = when (link.command) {
    Command.MESSAGE -> "Say · ${link.value}"
    Command.LOAD -> "Go to · ${sceneName(link.value)}"
    else -> "${link.command.title.substringBefore(' ')} · ${objectName(link.value)}"
}

internal fun Workspace.signalNodes(ui: Ui) = with(ui) {
    val d = signal
    val area = modal(if (d.index < 0) "New signal" else "Edit signal", 868f, 508f) { sheet = Sheet.SIGNALS }
    button(Box(area.right - 193f, area.y + 12f, 126f, 41f), "Connect", "link-2", true, font = 15f) {
        try {
            val link = d.build()
            link.issue(session.scene, session.project.scenes)?.let { throw IllegalArgumentException(it) }
            val current = session.scene.signals.toMutableList()
            if (d.index < 0) current.add(link) else current[d.index] = link
            session.signals(current)
            sheet = Sheet.SIGNALS
        } catch (error: IllegalArgumentException) { studio.inform(error.message ?: "Check the connection.") }
    }
    nodeBoard(area.copy(h = area.h - 56f), 5,
        NodeChoices(Event.entries.map { it.title }, d.event.ordinal) { d.event = Event.entries[it] },
        NodeChoices(Condition.entries.map { it.title }, d.condition.ordinal) { d.condition = Condition.entries[it] },
        NodeChoices(Command.entries.map { it.title }, d.command.ordinal) { d.command = Command.entries[it] })
    val left = Box(area.x + 24f, area.bottom - 65f, (area.w - 64f) / 2, 44f)
    val right = left.copy(x = left.right + 16f)
    fun field(box: Box, title: String, value: String?, action: () -> Unit) {
        s.rect(box, Theme.bg, 8f); s.rect(box.inset(.5f), Theme.border, 8f, 1f)
        val text = value?.takeIf { it.isNotBlank() } ?: title
        label(text, box.x + 14f, box.cy, box.w - 60f, 15f, if (text == title) Theme.muted else Theme.text)
        icon(if (title == "Message text") "pencil" else "chevron-down", box.copy(x = box.right - 40f, w = 40f), Theme.muted, 17f)
        feedback(box); controls.hit(box, title) { action() }
    }
    when {
        d.event.contact -> field(left, "Choose trigger", objectName(d.source)) { d.pickingSource = true; sheet = Sheet.SIGNAL_PICK }
        d.event.timed -> intField(ui, left, "Time (ms)", d.millis, 100..600000) { d.millis = it }
        else -> label("Runs on the first simulation tick.", left.x, left.cy, left.w, 14f, Theme.muted)
    }
    when (d.command) {
        Command.MESSAGE -> field(right, "Message text", d.message) {
            studio.host.input("Message text", d.message) { d.message = it.trim() }
        }
        Command.LOAD -> field(right, "Choose scene", sceneName(d.scene)) { d.pickingSource = false; sheet = Sheet.SIGNAL_PICK }
        else -> field(right, "Choose target", objectName(d.target)) { d.pickingSource = false; sheet = Sheet.SIGNAL_PICK }
    }
}

internal fun Workspace.signalPicker(ui: Ui) = with(ui) {
    val d = signal
    val levels = !d.pickingSource && d.command == Command.LOAD
    val title = when { levels -> "Destination scene"; d.pickingSource -> "Trigger object"; else -> "Target object" }
    val area = modal(title, 480f, 420f) { sheet = Sheet.SIGNAL_LINK }
    val list = Box(area.x + 16f, area.y + 64f, area.w - 32f, area.h - 80f)
    val items = if (levels) emptyList() else session.scene.drawOrder().asReversed().filter {
        if (d.pickingSource) it.role != Role.PLAYER else it.role.switchable
    }
    val count = if (levels) session.project.scenes.size else items.size
    if (count == 0) {
        val hint = if (d.pickingSource) "Add an object other than the player." else "Add a decoration, wall, hazard or exit."
        s.text(hint, list.cx, list.cy, 15f, Theme.muted, align = Align.CENTER)
    }
    val selected = when { levels -> d.scene; d.pickingSource -> d.source; else -> d.target }
    scrollable(list, sheetScroll, 54f * count) { top ->
        for (i in 0 until count) {
            val row = Box(list.x, top + i * 54f, list.w - 7f, 50f)
            if (row.bottom <= list.y || row.y >= list.bottom) continue
            val obj = items.getOrNull(i)
            val id = obj?.id ?: session.project.scenes[i].id
            val name = obj?.name ?: session.project.scenes[i].name
            val text = obj?.role?.title ?: "Scene ${i + 1}"
            if (id == selected) s.rect(row, Theme.active, 8f)
            val image = row.copy(w = 56f).centered(30f)
            if (obj == null) icon("layers", image, Theme.muted)
            else session.project.spritePath(obj.sprite.key)?.let { thumbnail(s, it, obj, image) }
            label(name, row.x + 56f, row.cy, row.w - 197f, 15f, if (id == selected) Theme.accent else Theme.text, Weight.MEDIUM)
            s.text(text, row.right - 16f, row.cy, 14f, Theme.muted, align = Align.RIGHT)
            feedback(row)
            controls.hit(row, "Choose $name") {
                when { levels -> d.scene = id; d.pickingSource -> d.source = id; else -> d.target = id }
                sheet = Sheet.SIGNAL_LINK
            }
        }
    }
}
