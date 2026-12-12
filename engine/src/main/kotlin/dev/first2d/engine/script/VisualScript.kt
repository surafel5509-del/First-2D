package dev.first2d.engine.script

enum class Effect(val title: String) {
    LEFT("Move left"), RIGHT("Move right"), JUMP("Jump"), COLLECT("Collect"),
    BOUNCE("Bounce"), NEXT("Next scene"), RESET("Reset scene"),
    RESPAWN("Respawn"), SAVE("Set checkpoint"), IGNORE("Do nothing")
}

enum class Trigger(val title: String, vararg allowed: Effect) {
    LEFT("Left held", Effect.LEFT, Effect.RIGHT, Effect.JUMP),
    RIGHT("Right held", Effect.RIGHT, Effect.LEFT, Effect.JUMP),
    JUMP("Jump pressed", Effect.JUMP, Effect.NEXT, Effect.RESET),
    PICKUP("Touch collectible", Effect.COLLECT, Effect.NEXT, Effect.RESET),
    EXIT("Touch exit", Effect.NEXT, Effect.RESET),
    LAND("Land on platform", Effect.BOUNCE, Effect.NEXT, Effect.RESET),
    HAZARD("Touch hazard", Effect.RESPAWN, Effect.BOUNCE, Effect.RESET, Effect.IGNORE),
    BEACON("Touch checkpoint", Effect.SAVE, Effect.NEXT, Effect.IGNORE),
    SPRING("Touch spring", Effect.BOUNCE, Effect.NEXT, Effect.IGNORE);

    val outputs = allowed.toList()
}

enum class Condition(val title: String) {
    ALWAYS("Always"), GROUND("On ground"), AIR("In air"), ALL("All collected"), MORE("Items remaining");

    fun matches(grounded: Boolean, allTaken: Boolean) = when (this) {
        ALWAYS -> true
        GROUND -> grounded
        AIR -> !grounded
        ALL -> allTaken
        MORE -> !allTaken
    }
}

/** A typed path through three nodes. Scripts are data; there is no evaluation of user-supplied code. */
data class Link(val event: Trigger, val condition: Condition, val action: Effect) {
    init { require(action in event.outputs) { "Incompatible node connection" } }
}

val platformer = listOf(
    Link(Trigger.LEFT, Condition.ALWAYS, Effect.LEFT),
    Link(Trigger.RIGHT, Condition.ALWAYS, Effect.RIGHT),
    Link(Trigger.JUMP, Condition.ALWAYS, Effect.JUMP),
    Link(Trigger.PICKUP, Condition.ALWAYS, Effect.COLLECT),
    Link(Trigger.EXIT, Condition.ALL, Effect.NEXT),
)

/** Compile once on scene entry. Specific conditions take precedence over the Always fallback. */
class VisualScript(links: List<Link>) {
    private val paths = links.sortedBy { it.condition == Condition.ALWAYS }.groupBy { it.event }
    fun resolve(trigger: Trigger, grounded: Boolean, allTaken: Boolean): Effect? =
        if (trigger in paths) paths[trigger]?.firstOrNull { it.condition.matches(grounded, allTaken) }?.action
        else when (trigger) {
            // Built-in sensor components work without writing a script. A custom path takes ownership.
            Trigger.HAZARD -> Effect.RESPAWN
            Trigger.BEACON -> Effect.SAVE
            Trigger.SPRING -> Effect.BOUNCE
            else -> null
        }
    val gatedExit = paths[Trigger.EXIT]?.any { it.condition == Condition.ALL } == true
}
