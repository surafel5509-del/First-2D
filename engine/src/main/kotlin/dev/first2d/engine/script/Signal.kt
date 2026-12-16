package dev.first2d.engine.script

import dev.first2d.engine.core.Box
import dev.first2d.engine.physics.overlaps
import dev.first2d.engine.scene.*

/** Scene-local event routing, independent of the default platformer controls. References use IDs, not labels. */
enum class Event(val title: String, val contact: Boolean = false, val timed: Boolean = false) {
    START("Scene starts"), ENTER("Touch object", contact = true), LEAVE("Leave object", contact = true),
    AFTER("After delay", timed = true), EVERY("Repeat timer", timed = true)
}
enum class Command(val title: String, val targetsObject: Boolean = true) {
    SHOW("Show object"), HIDE("Hide object"), TOGGLE("Toggle object"), MESSAGE("Show message", false),
    LOAD("Go to scene", false)
}
val Role.switchable get() = this == Role.DECOR || this == Role.BLOCK || this == Role.HAZARD ||
    this == Role.BEACON || this == Role.SPRING || this == Role.GOAL

/** The value is an object ID, a destination scene ID or literal message text, according to command. */
data class Signal(
    val event: Event, val condition: Condition, val command: Command, val value: String,
    val source: String? = null, val millis: Int = 1000,
) {
    init {
        require(!event.contact || !source.isNullOrBlank()) { "Choose a trigger object." }
        require(value.isNotBlank()) { "Choose an action target." }
        require(command != Command.MESSAGE || value.length <= 48 && value.none(Char::isISOControl)) {
            "Use up to 48 printable characters."
        }
        require(millis in 100..600000) { "Use 100 to 600000 milliseconds." }
    }
    fun refersTo(id: String) = (event.contact && source == id) || (command.targetsObject && value == id)
}

/** Changing a role can invalidate a signal. Keep it editable and report the same problem in Play and Export. */
fun Signal.issue(scene: Scene, scenes: List<Scene>): String? = when {
    event.contact && scene.objects.none { it.id == source && it.role != Role.PLAYER } -> "Choose a trigger object."
    command.targetsObject && scene.objects.none { it.id == value && it.role.switchable } -> "Choose a switchable object."
    command == Command.LOAD && scenes.none { it.id == value } -> "Choose a destination scene."
    else -> null
}

fun Scene.signalError(scenes: List<Scene>): String? {
    signals.forEachIndexed { i, link ->
        link.issue(this, scenes)?.let { return "Logic → Signals #${i + 1}: $it" }
    }
    return null
}

/** Timers use simulation time. Edge state lives here, never in the authored scene. A load ends dispatch. */
internal class SignalGraph(scene: Scene) {
    private val objects = scene.objects.associateBy { it.id }
    private val links = scene.signals
    private val inside = BooleanArray(links.size)

    fun advance(t0: Double, t1: Double, player: Box, grounded: Boolean, all: Boolean, pose: (GameObject) -> Transform, fire: (Signal) -> Boolean) {
        for (i in links.indices) {
            val link = links[i]
            val due = when (link.event) {
                Event.START -> t0 == 0.0
                Event.ENTER, Event.LEAVE -> {
                    val obj = objects[link.source] ?: continue
                    // Position-based, even for hidden trigger zones. Include touching faces on walls and platforms.
                    val box = obj.sensor(pose(obj))
                    val touching = player.overlaps(if (obj.role == Role.BLOCK || obj.role == Role.SOLID) box.inset(-.02f) else box)
                    val edge = touching != inside[i]
                    inside[i] = touching
                    edge && touching == (link.event == Event.ENTER)
                }
                Event.AFTER -> t0 * 1000 < link.millis && t1 * 1000 >= link.millis
                Event.EVERY -> (t0 * 1000 / link.millis).toLong() != (t1 * 1000 / link.millis).toLong()
            }
            if (due && link.condition.matches(grounded, all) && fire(link)) return
        }
    }
}
