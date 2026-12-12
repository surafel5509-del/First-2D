package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.*
import dev.first2d.engine.script.*
import dev.first2d.runtime.*

internal class Wiring {
    var sensors = false
    var editing: Link? = null
    var event: Trigger? = null
    var condition: Condition? = null
    var effect: Effect? = null
    fun start(link: Link?) {
        sensors = (link?.event?.ordinal ?: 0) >= 6
        editing = link
        event = link?.event; condition = link?.condition; effect = link?.action
    }
}

private val inputColor = 0xff75c8ff.toInt()
private val guardColor = 0xffc2a4ff.toInt()
private val effectColor = Theme.accent

private fun Ui.node(box: Box, label: String, color: Int, active: Boolean = true) {
    s.rect(box, if (active) Theme.bg else Theme.elevated, 9f)
    s.rect(box.inset(.6f), if (active) color else Theme.border, 9f, 1.2f)
    val ink = if (active) color else Theme.muted
    if (s.textWidth(label, 15f, Weight.MEDIUM) <= box.w - 16f) {
        s.text(label, box.cx, box.cy, 15f, ink, Weight.MEDIUM, Align.CENTER)
    } else label(label, box.x + 10f, box.cy, box.w - 20f, 15f, ink, Weight.MEDIUM)
    feedback(box)
}

private fun Ui.wire(from: Box, to: Box, color: Int) {
    val mid = (from.right + to.x) / 2
    s.line(from.right, from.cy, mid, from.cy, color, 2f)
    s.line(mid, from.cy, mid, to.cy, color, 2f)
    s.line(mid, to.cy, to.x, to.cy, color, 2f)
    s.rect(Box(from.right - 4f, from.cy - 4f, 8f, 8f), color, 5f)
    s.rect(Box(to.x - 4f, to.cy - 4f, 8f, 8f), color, 5f)
}

internal fun Workspace.scriptEditor(ui: Ui, signals: Boolean = false) = with(ui) {
    val area = modal(if (signals) "Scene signals" else "Visual scripts", 864f, 514f) {
        sheet = if (signals) Sheet.LOGIC else null
    }
    val add = Box(area.right - 202f, area.y + 12f, 134f, 41f)
    val switch = add.translate(-128f, 0f).copy(w = 118f)
    if (signals) {
        button(add, "New signal", "plus", true, font = 15f) {
            if (session.scene.signals.size == 128) studio.inform("Up to 128 signals per level.")
            else { signal = SignalDraft(); sheet = Sheet.SIGNAL_LINK }
        }
        button(switch, "Scripts", "arrow-left", font = 15f) { sheet = Sheet.LOGIC }
    } else {
        button(add, "New link", "plus", true, font = 15f) { wiring.start(null); sheet = Sheet.CONNECT }
        button(switch, "Signals", "route", font = 15f) { sheet = Sheet.SIGNALS }
        if (session.project.scenes.size > 1) {
            button(switch.translate(-170f, 0f).copy(w = 160f), "Use in all scenes", font = 15f) {
                session.reuseScript(); studio.inform("Controls copied to all scenes. Signals stay local.")
            }
        }
    }
    val bounds = area.inset(24f, 0f)
    val list = bounds.copy(y = bounds.y + 105f, h = bounds.h - 174f)
    val width = (bounds.w - 138f) / 3
    val spacing = width + 38f
    fun heading(text: String, x: Float, color: Int) = s.text(text, x, list.y - 20f, 14f, color, Weight.MEDIUM, Align.CENTER)
    heading("Event", list.x + width / 2, inputColor)
    heading("Condition", list.x + width / 2 + spacing, guardColor)
    heading("Action", list.x + width / 2 + 2 * spacing, effectColor)
    val links = session.scene.script
    val routes = session.scene.signals
    val count = if (signals) routes.size else links.size
    if (count == 0) {
        icon(if (signals) "route" else "workflow", list.centered(38f).translate(0f, -35f), Theme.muted, 32f)
        val hint = if (signals) "Use New signal to connect objects and timers." else "Connect three nodes to create a rule."
        s.text(hint, list.cx, list.cy + 8f, 17f, Theme.text, Weight.MEDIUM, Align.CENTER)
        if (signals) s.text("For example, touch a switch to hide a wall.", list.cx, list.cy + 36f, 15f, Theme.muted, align = Align.CENTER)
    }
    val pitch = (list.h / 5).coerceIn(46f, 60f)
    scrollable(list, sheetScroll, count * pitch) { start ->
        for (i in 0 until count) {
            val event = Box(list.x + 2f, start + i * pitch + 4f, width, pitch - 9f)
            if (event.bottom <= list.y || event.y >= list.bottom) continue
            val condition = event.translate(spacing, 0f)
            val action = condition.translate(spacing, 0f)
            if (signals) {
                val link = routes[i]
                val issue = link.issue(session.scene, session.project.scenes)
                node(event, signalSource(link), inputColor)
                node(condition, link.condition.title, guardColor)
                if (issue != null) node(action, issue, Theme.danger) else node(action, signalAction(link), effectColor)
            } else {
                node(event, links[i].event.title, inputColor)
                node(condition, links[i].condition.title, guardColor)
                node(action, links[i].action.title, effectColor)
            }
            wire(event, condition, inputColor); wire(condition, action, guardColor)
            val type = if (signals) "signal" else "link"
            controls.hit(event.copy(w = action.right - event.x), "Edit $type ${i + 1}") {
                if (signals) { signal = SignalDraft(i, routes[i]); sheet = Sheet.SIGNAL_LINK }
                else { wiring.start(links[i]); sheet = Sheet.CONNECT }
            }
            tool(action.copy(x = action.right + 10f, w = 40f), "trash-2", "Remove $type ${i + 1}", size = 18f) {
                if (signals) session.signals(routes.filterIndexed { index, _ -> i != index })
                else session.script(links - links[i])
            }
        }
    }
    val bottom = Box(bounds.right - 167f, area.bottom - 58f, 167f, 41f)
    if (signals) {
        label("Runs in list order. Hidden objects still work as trigger zones.", bounds.x, bottom.cy, bounds.w - 114f, 14f, Theme.muted)
        s.text("$count / 128", bounds.right, bottom.cy, 14f, Theme.muted, align = Align.RIGHT)
    } else {
        label("Tap a link to edit. Specific conditions run before Always.", bounds.x, bottom.cy, bounds.w - 178f, 14f, Theme.muted)
        button(bottom, "Reset defaults", "rotate-cw", font = 14f) { session.script(platformer) }
    }
}

internal class NodeChoices(val names: List<String>, val active: Int?, val select: (Int) -> Unit)

/** Shared touch layout for controller rules and object signals. Only draw connected ports. */
internal fun Ui.nodeBoard(area: Box, rows: Int, event: NodeChoices, condition: NodeChoices, action: NodeChoices) {
    val width = (area.w - 144f) / 3
    val pitch = (area.h - 116f) / rows
    fun column(index: Int, label: String, color: Int, options: NodeChoices): Box? {
        val left = area.x + 24f + index * (width + 48f)
        s.text(label, left + width / 2, area.y + 78f, 15f, color, Weight.MEDIUM, Align.CENTER)
        var selected: Box? = null
        options.names.forEachIndexed { i, name ->
            val box = Box(left, area.y + 101f + i * pitch, width, pitch - 6f)
            node(box, name, color, i == options.active)
            if (i == options.active) selected = box
            controls.hit(box, name) { options.select(i) }
        }
        return selected
    }
    val source = column(0, "1   Event", inputColor, event)
    val guard = column(1, "2   Condition", guardColor, condition)
    val dest = column(2, "3   Action", effectColor, action)
    if (action.names.isEmpty()) s.text("Pick an event first", area.right - 24f - width / 2, area.cy, 15f, Theme.muted, align = Align.CENTER)
    if (source != null && guard != null) wire(source, guard, inputColor)
    if (guard != null && dest != null) wire(guard, dest, guardColor)
}

internal fun Workspace.nodes(ui: Ui) = with(ui) {
    val area = modal("Connect nodes", 868f, 486f) { sheet = Sheet.LOGIC }
    val save = Box(area.right - 195f, area.y + 12f, 126f, 41f)
    button(save, "Connect", "link-2", true, font = 15f) {
        val event = wiring.event
        val condition = wiring.condition
        val effect = wiring.effect
        if (event == null || condition == null || effect == null) {
            studio.inform("Choose an event, a condition and an action.")
        } else {
            val link = Link(event, condition, effect)
            val current = session.scene.script
            if (current.any { it != wiring.editing && it.event == event && it.condition == condition }) {
                studio.inform("This event and condition are already linked. Edit that link instead.")
            } else {
                session.script(if (wiring.editing == null) current + link else current.map { if (it == wiring.editing) link else it })
                sheet = Sheet.LOGIC
            }
        }
    }
    button(save.translate(-181f, 0f).copy(w = 168f), if (wiring.sensors) "Standard events" else "Sensor events", "refresh-cw", font = 14f) {
        wiring.sensors = !wiring.sensors; wiring.event = null; wiring.effect = null
    }
    val events = if (wiring.sensors) Trigger.entries.drop(6) else Trigger.entries.take(6)
    val allowed = wiring.event?.outputs.orEmpty()
    nodeBoard(area, 6,
        NodeChoices(events.map { it.title }, events.indexOf(wiring.event)) {
            val next = events[it]
            wiring.event = next
            if (wiring.effect !in next.outputs) wiring.effect = null
        },
        NodeChoices(Condition.entries.map { it.title }, wiring.condition?.ordinal) { wiring.condition = Condition.entries[it] },
        NodeChoices(allowed.map { it.title }, allowed.indexOf(wiring.effect)) { wiring.effect = allowed[it] })
}
