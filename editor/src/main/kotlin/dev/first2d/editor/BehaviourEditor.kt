package dev.first2d.editor

import dev.first2d.engine.behaviour.*
import dev.first2d.engine.core.Box
import dev.first2d.engine.physics.BodyType
import dev.first2d.engine.render.*
import dev.first2d.engine.scene.*
import dev.first2d.runtime.*
import kotlin.math.roundToInt
import kotlin.reflect.KClass

/** The behaviours an object can carry, in the order the editor offers them. */
internal enum class BehaviourKind(val type: KClass<out Behaviour>, val title: String, val icon: String,
                                  val lines: List<String>, val create: () -> Behaviour) {
    TEXT(Text::class, "Text", "pencil",
        listOf("Upright text drawn at the object's", "position, parents included.", "Size and offsets are in", "world units."),
        { Text() }),
    RIGID_BODY(RigidBody::class, "Rigid body", "box",
        listOf("Gravity, collisions, pushing and", "stacking, solved by the engine."),
        { RigidBody() }),
    LIGHT(Light::class, "Light", "sparkles",
        listOf("A point light that follows the", "object and lights its surroundings.", "Walls and platforms block light", "with shadows on: World → Physics."),
        { Light() }),
    PATROL(Patrol::class, "Patrol", "route",
        listOf("A constant-speed route through", "waypoints around the object.", "Waypoints are measured from", "the authored position."),
        { Patrol(listOf(PatrolWaypoint(120f, 0f))) }),
    CHASE(Chase::class, "Chase", "gamepad-2",
        listOf("Pursues the player while inside", "its radius.", "Finds a way around walls", "and platforms while pursuing."),
        { Chase() });

    fun owns(behaviour: Behaviour) = behaviour::class == type

    /** The two-line description every surface shows, then what matters for this object in particular. */
    fun notes(obj: GameObject): List<String> = lines.take(2) + when (this) {
        RIGID_BODY -> when {
            obj.role == Role.PLAYER -> listOf("The Player is driven by the", "controller, so this is ignored.")
            obj.chase != null || obj.moves -> listOf("Travel and Chase are ignored", "on a simulated object.")
            else -> listOf("Static bodies never move.", "Kinematic bodies only push.")
        }
        LIGHT -> lines.drop(2)
        CHASE -> if (obj.parentId != null) listOf("Only root objects pursue.", "Detach it in the Inspector.") else lines.drop(2)
        PATROL, TEXT -> lines.drop(2)
    }

    companion object {
        fun of(behaviour: Behaviour) = entries.firstOrNull { it.owns(behaviour) }
    }
}

internal fun Workspace.reparent(id: String?) {
    try { session.parent(id); sheet = null }
    catch (error: IllegalArgumentException) { studio.inform(error.message ?: "Cannot choose that parent.") }
}

/** Children follow their parent's position and rotation, so the object keeps its place on screen. */
internal fun Workspace.parentPicker(ui: Ui) = with(ui) {
    val obj = session.selected ?: return@with
    val scene = session.scene
    val current = scene.parentOf(obj)
    val candidates: List<GameObject?> = listOf(null) + scene.drawOrder().asReversed().filter { scene.canParent(obj, it) }
    val area = modal("Parent object", 430f, 448f) { sheet = null }
    label("Children follow their parent's position and rotation.", area.x + 24f, area.y + 70f, area.w - 48f, 14f, Theme.muted)
    val list = Box(area.x + 16f, area.y + 90f, area.w - 32f, area.bottom - area.y - 110f)
    scrollable(list, sheetScroll, candidates.size * 50f) { top ->
        candidates.forEachIndexed { index, candidate ->
            val row = Box(list.x, top + index * 50f, list.w - 6f, 46f)
            if (row.bottom > list.y && row.y < list.bottom) {
                val selected = candidate?.id == current?.id
                if (selected) {
                    s.rect(row, Theme.active, 8f)
                    icon("check", row.copy(x = row.right - 46f, w = 46f), Theme.accent)
                }
                s.text(candidate?.name ?: "None   ·   root object", row.x + 12f, row.cy, 15.5f, if (selected) Theme.accent else Theme.text)
                feedback(row)
                controls.hit(row, if (candidate == null) "No parent" else "Parent ${candidate.name}") { reparent(candidate?.id) }
            }
        }
    }
}

internal fun Workspace.addBehaviour(ui: Ui) = with(ui) {
    val obj = session.selected ?: return@with
    val area = modal("Add behaviour", 452f, 76f + BehaviourKind.entries.size * 58f) { sheet = null }
    BehaviourKind.entries.forEachIndexed { index, kind ->
        val attached = obj.behaviours.any(kind::owns)
        val row = Box(area.x + 16f, area.y + 62f + 58f * index, area.w - 32f, 54f)
        if (attached) {
            s.rect(row, Theme.active, 8f)
            icon("check", row.copy(x = row.right - 50f, w = 46f), Theme.accent)
        }
        icon(kind.icon, row.copy(x = row.x + 8f, w = 38f), if (attached) Theme.accent else Theme.muted, 20f)
        s.text(kind.title, row.x + 56f, row.cy - 9f, 15.5f, if (attached) Theme.accent else Theme.text, Weight.MEDIUM)
        label(kind.lines[0] + " " + kind.lines[1], row.x + 56f, row.cy + 10f, row.w - 120f, 13f, Theme.muted)
        feedback(row)
        controls.hit(row, if (attached) "${kind.title} is attached" else "Add ${kind.title}") {
            if (!attached) { behaviourDraft = kind.create(); behaviourReturn = Sheet.BEHAVIOUR; sheet = Sheet.BEHAVIOUR_EDIT }
        }
    }
}

/** Edits a working copy; Apply is one history transaction, so a half-edited behaviour is never saved. */
internal fun Workspace.behaviourEditor(ui: Ui) = with(ui) {
    val obj = session.selected ?: return@with
    val draft = behaviourDraft ?: return@with
    val kind = BehaviourKind.of(draft) ?: return@with
    val area = modal(kind.title, 764f, 440f) { sheet = null }
    val apply = Box(area.right - 172f, area.y + 12f, 108f, 42f)
    button(apply, "Apply", "check", true, font = 15f) {
        try { session.behaviours(obj.behaviours.filterNot(kind::owns) + draft); sheet = null }
        catch (error: IllegalArgumentException) { studio.inform(error.message ?: "Cannot attach this behaviour.") }
    }
    tool(apply.translate(-52f, 0f).copy(w = 44f), "rotate-cw", "Reset ${kind.title.lowercase()}") { behaviourDraft = kind.create() }
    if (obj.behaviours.any(kind::owns)) tool(apply.translate(-104f, 0f).copy(w = 44f), "trash-2", "Remove ${kind.title}") {
        removeBehaviour(kind); sheet = null
    }

    val left = area.x + 24f
    val info = 236f
    icon(kind.icon, Box(left, area.y + 70f, 48f, 48f), Theme.accent, 34f)
    label(obj.name, left + 60f, area.y + 86f, info - 60f, 17f, Theme.text, Weight.MEDIUM)
    label(obj.role.title, left + 60f, area.y + 108f, info - 60f, 14f, Theme.muted)
    kind.notes(obj).forEachIndexed { index, line -> label(line, left, area.y + 150f + index * 22f, info, 14f, Theme.muted) }

    val right = left + info + 16f
    val span = area.right - right - 24f
    val rowH = ((area.h - 82f) / 6f).coerceIn(40f, 50f)
    val field = Box(right, area.y + 66f, (span - 8f) / 2, rowH - 8f)
    val col = field.w + 8f
    fun row(i: Int) = field.translate(0f, i * rowH)
    fun other(i: Int) = field.translate(col, i * rowH)
    fun whole(i: Int) = field.copy(w = span).translate(0f, i * rowH)
    /** Builds the replacement behaviour, reporting the engine's own complaint when the data is invalid. */
    fun edit(set: () -> Behaviour) {
        try { behaviourDraft = set() }
        catch (error: IllegalArgumentException) { studio.inform(error.message ?: "That value is out of range.") }
    }
    when (draft) {
        is Text -> {
            val box = whole(0)
            s.rect(box, Theme.bg, 8f); s.rect(box, Theme.border, 8f, 1f)
            s.text("Content", box.x + 14f, box.cy, 14f, Theme.muted)
            s.text(s.fitted(draft.value, box.w - 130f, 15f, Weight.MEDIUM), box.right - 14f, box.cy, 15f, Theme.text, Weight.MEDIUM, Align.RIGHT)
            feedback(box)
            controls.hit(box, "Text content") {
                studio.host.input("Text content", draft.value) { text -> edit { draft.copy(value = text.trim()) } }
            }
            floatField(this, row(1), "Size", draft.size, 6f..200f, "6–200") { edit { draft.copy(size = it) } }
            colorField(this, other(1), "Colour", draft.color) { edit { draft.copy(color = it) } }
            segmented(this, whole(2), Weight.entries, draft.weight, { it.title }) { edit { draft.copy(weight = it) } }
            segmented(this, whole(3), Align.entries, draft.align, { it.title }) { edit { draft.copy(align = it) } }
            floatField(this, row(4), "Offset X", draft.dx, -4096f..4096f, "−4096–4096") { edit { draft.copy(dx = it) } }
            floatField(this, other(4), "Offset Y", draft.dy, -4096f..4096f, "−4096–4096") { edit { draft.copy(dy = it) } }
            floatField(this, row(5), "Max width", draft.width, 0f..4096f, "0 or 16–4096") {
                edit { draft.copy(width = if (it in 0f..16f) (if (it == 0f) 0f else 16f) else it) }
            }
        }
        is RigidBody -> {
            segmented(this, whole(0), BodyType.entries, draft.type, { it.title }) { edit { draft.copy(type = it) } }
            segmented(this, row(1), BodyShape.entries, draft.shape, { it.title }) { edit { draft.copy(shape = it) } }
            floatField(this, other(1), "Density", draft.density, .05f..50f, "0.05–50") { edit { draft.copy(density = it) } }
            floatField(this, row(2), "Bounce", draft.restitution, 0f..1f, "0–1") { edit { draft.copy(restitution = it) } }
            floatField(this, other(2), "Friction", draft.friction, 0f..2f, "0–2") { edit { draft.copy(friction = it) } }
            floatField(this, row(3), "Gravity ×", draft.gravityScale, -2f..2f, "−2–2") { edit { draft.copy(gravityScale = it) } }
            floatField(this, other(3), "Linear drag", draft.linearDamping, 0f..100f, "0–100") { edit { draft.copy(linearDamping = it) } }
            floatField(this, row(4), "Spin drag", draft.angularDamping, 0f..10f, "0–10") { edit { draft.copy(angularDamping = it) } }
            switchRow(this, other(4), "Fixed rotation", draft.fixedRotation) { edit { draft.copy(fixedRotation = it) } }
            switchRow(this, whole(5), "Sensor: reports touches without pushing", draft.sensor) { edit { draft.copy(sensor = it) } }
        }
        is Light -> {
            floatField(this, row(0), "Radius", draft.radius, 8f..4096f, "8–4096") { edit { draft.copy(radius = it) } }
            floatField(this, other(0), "Intensity", draft.intensity, 0f..1f, "0–1") { edit { draft.copy(intensity = it) } }
            floatField(this, row(1), "Flicker", draft.flicker, 0f..0.95f, "0–0.95") { edit { draft.copy(flicker = it) } }
            colorField(this, other(1), "Colour", draft.color) { edit { draft.copy(color = it) } }
            floatField(this, row(2), "Offset X", draft.dx, -4096f..4096f, "−4096–4096") { edit { draft.copy(dx = it) } }
            floatField(this, other(2), "Offset Y", draft.dy, -4096f..4096f, "−4096–4096") { edit { draft.copy(dy = it) } }
        }
        is Patrol -> {
            floatField(this, row(0), "Speed (u/s)", draft.speed, 10f..2000f, "10–2000") { edit { draft.copy(speed = it) } }
            segmented(this, field.copy(x = field.x + col, w = span - col), PatrolMode.entries, draft.mode, { it.title }) {
                edit { draft.copy(mode = it) }
            }
            val heading = whole(1).copy(h = 36f)
            s.text("Waypoints", heading.x, heading.cy, 15f, Theme.text, Weight.MEDIUM)
            label("measured from the authored position, in order", heading.x + 92f, heading.cy, heading.w - 242f, 13f, Theme.muted)
            if (draft.waypoints.size < Behaviour.MAX_WAYPOINTS) button(heading.copy(x = heading.right - 150f, w = 150f), "Add waypoint", "plus", font = 13f) {
                val last = draft.waypoints.last()
                edit { draft.copy(waypoints = draft.waypoints + PatrolWaypoint(last.dx + 96f, last.dy)) }
            }
            val list = Box(right, heading.bottom + 4f, span, area.bottom - heading.bottom - 20f)
            val gap = 6f
            val unit = (span - 40f - 3 * gap) / 3f
            scrollable(list, sheetScroll, draft.waypoints.size * 48f) { top ->
                draft.waypoints.forEachIndexed { index, waypoint ->
                    val y = top + index * 48f
                    if (y + 44f < list.y || y > list.bottom) return@forEachIndexed
                    fun slot(i: Int, suffix: String, label: String, value: Float, range: ClosedFloatingPointRange<Float>, hint: String,
                             set: (Float) -> PatrolWaypoint) {
                        val title = "Waypoint ${index + 1} $suffix"
                        floatField(this, Box(list.x + i * (unit + gap), y, unit, 40f), title, value, range, hint, label) { v ->
                            edit { draft.copy(waypoints = draft.waypoints.mapIndexed { j, w -> if (j == index) set(v) else w }) }
                        }
                    }
                    slot(0, "X", "X", waypoint.dx, -4096f..4096f, "−4096–4096") { waypoint.copy(dx = it) }
                    slot(1, "Y", "Y", waypoint.dy, -4096f..4096f, "−4096–4096") { waypoint.copy(dy = it) }
                    slot(2, "wait", "wait s", waypoint.wait, 0f..60f, "0–60") { waypoint.copy(wait = it) }
                    tool(Box(list.right - 40f, y, 40f, 40f), "trash-2", "Remove waypoint ${index + 1}", size = 16f) {
                        edit { draft.copy(waypoints = draft.waypoints.filterIndexed { j, _ -> j != index }) }
                    }
                }
            }
        }
        is Chase -> {
            floatField(this, row(0), "Range", draft.radius, 32f..4096f, "32–4096") { edit { draft.copy(radius = it) } }
            floatField(this, other(0), "Speed (u/s)", draft.speed, 10f..600f, "10–600") { edit { draft.copy(speed = it) } }
            floatField(this, row(1), "Repath (s)", draft.repath, .1f..3f, "0.1–3") { edit { draft.copy(repath = it) } }
        }
    }
}

private val PALETTE = listOf(0xffffffff.toInt(), 0xffffe0a0.toInt(), 0xffffb35c.toInt(), 0xff8dffb2.toInt(),
    0xff7dc8ff.toInt(), 0xffb49bff.toInt(), 0xffff83a6.toInt(), 0xffff5a5a.toInt())

internal val Weight.title get() = name.lowercase().replaceFirstChar { it.uppercase() }
internal val Align.title get() = name.lowercase().replaceFirstChar { it.uppercase() }

private fun shown(value: Float) = ((value * 100f).roundToInt() / 100f).toString()

internal fun Workspace.floatField(ui: Ui, box: Box, title: String, value: Float, range: ClosedFloatingPointRange<Float>,
                                  hint: String, label: String = title, set: (Float) -> Unit) = with(ui) {
    s.rect(box, Theme.bg, 8f)
    s.rect(box, Theme.border, 8f, 1f)
    label(label, box.x + 12f, box.cy, box.w - 90f, 14f, Theme.muted)
    s.text(shown(value), box.right - 12f, box.cy, 15f, Theme.text, Weight.MEDIUM, Align.RIGHT)
    feedback(box)
    controls.hit(box, title) {
        studio.host.input(title, shown(value), numeric = true) { text ->
            val n = text.trim().toFloatOrNull()
            if (n == null || !n.isFinite() || n !in range) studio.inform("$title must be $hint.")
            else set(n)
        }
    }
}

/** Steps through a fixed palette, so a colour is chosen with one tap and without a second dialog. */
internal fun Workspace.colorField(ui: Ui, box: Box, title: String, color: Int, set: (Int) -> Unit) = with(ui) {
    s.rect(box, Theme.bg, 8f)
    s.rect(box, Theme.border, 8f, 1f)
    s.rect(Box(box.x + 12f, box.cy - 9f, 18f, 18f), color, 9f)
    s.text(title, box.x + 40f, box.cy, 14f, Theme.muted)
    s.text("change", box.right - 12f, box.cy, 14f, Theme.text, Weight.MEDIUM, Align.RIGHT)
    feedback(box)
    controls.hit(box, title) { set(PALETTE[(PALETTE.indexOf(color) + 1).mod(PALETTE.size)]) }
}

internal fun Workspace.switchRow(ui: Ui, row: Box, title: String, value: Boolean, set: (Boolean) -> Unit) = with(ui) {
    s.text(title, row.x, row.cy, 14.5f, Theme.text)
    s.rect(Box(row.right - 46f, row.cy - 13f, 46f, 26f), if (value) Theme.accent else Theme.border, 14f)
    s.rect(Box(row.right - if (value) 23f else 43f, row.cy - 10f, 20f, 20f), if (value) Theme.dark else Theme.text, 12f)
    feedback(row)
    controls.hit(row, "$title: ${if (value) "on" else "off"}") { set(!value) }
}

internal fun <T> Workspace.segmented(ui: Ui, box: Box, options: List<T>, selected: T, text: (T) -> String, pick: (T) -> Unit) = with(ui) {
    val pitch = (box.w + 5f) / options.size
    options.forEachIndexed { index, option ->
        button(Box(box.x + index * pitch, box.y, pitch - 5f, box.h), text(option), primary = option == selected, font = 14f) { pick(option) }
    }
}
