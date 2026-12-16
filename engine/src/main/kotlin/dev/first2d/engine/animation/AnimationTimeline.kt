package dev.first2d.engine.animation

import kotlin.math.pow

/** Easing functions for property keyframe interpolation. */
enum class Easing(val title: String) {
    LINEAR("Linear"),
    STEP("Step"),
    EASE_IN("Ease In"),
    EASE_OUT("Ease Out"),
    EASE_IN_OUT("Ease In-Out");

    fun apply(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return when (this) {
            LINEAR -> x
            STEP -> if (x >= 1f) 1f else 0f
            EASE_IN -> x * x
            EASE_OUT -> 1f - (1f - x) * (1f - x)
            EASE_IN_OUT -> if (x < 0.5f) 2f * x * x else 1f - (-2f * x + 2f).pow(2) / 2f
        }
    }
}

data class Keyframe(val time: Float, val value: Float, val easing: Easing = Easing.LINEAR) {
    init { require(time >= 0f && time.isFinite() && value.isFinite()) }
}

/** Animated scalar property track (e.g. "x", "y", "rotation", "scaleX", "opacity"). */
data class PropertyTrack(val property: String, val keyframes: List<Keyframe>) {
    private val sorted = keyframes.sortedBy { it.time }

    fun sample(time: Float): Float {
        if (sorted.isEmpty()) return 0f
        if (time <= sorted.first().time || sorted.size == 1) return sorted.first().value
        if (time >= sorted.last().time) return sorted.last().value
        for (i in 0 until sorted.lastIndex) {
            val a = sorted[i]
            val b = sorted[i + 1]
            if (time in a.time..b.time) {
                val span = (b.time - a.time).coerceAtLeast(1e-5f)
                val eased = a.easing.apply((time - a.time) / span)
                return a.value + (b.value - a.value) * eased
            }
        }
        return sorted.last().value
    }
}

data class AnimationEvent(val time: Float, val name: String, val payload: String = "")

/** Timeline clip combining property tracks, looping, duration, and named events. */
data class TimelineClip(
    val name: String,
    val duration: Float,
    val loop: Boolean = true,
    val tracks: List<PropertyTrack> = emptyList(),
    val events: List<AnimationEvent> = emptyList(),
) {
    init { require(name.isNotBlank() && duration > 0f && duration.isFinite()) }

    fun sample(time: Float): Map<String, Float> {
        val t = if (loop) ((time % duration) + duration) % duration else time.coerceIn(0f, duration)
        return tracks.associate { it.property to it.sample(t) }
    }

    fun eventsBetween(prevTime: Float, nextTime: Float): List<AnimationEvent> {
        if (events.isEmpty() || nextTime <= prevTime) return emptyList()
        return if (!loop) {
            events.filter { it.time > prevTime && it.time <= nextTime }
        } else {
            val p = ((prevTime % duration) + duration) % duration
            val n = ((nextTime % duration) + duration) % duration
            if (n >= p) events.filter { it.time > p && it.time <= n }
            else events.filter { it.time > p || it.time <= n }
        }
    }
}

data class StateTransition(
    val from: String,
    val to: String,
    val blendDuration: Float = 0.15f,
    val condition: (params: Map<String, Float>, flags: Map<String, Boolean>) -> Boolean,
)

/**
 * Full animation state machine with parameter/flag-driven transitions, linear cross-fade blending
 * across property tracks, and deterministic event dispatch.
 */
class AnimationStateMachine(
    val clips: Map<String, TimelineClip>,
    initialState: String,
    private val transitions: List<StateTransition> = emptyList(),
    private val onEvent: (AnimationEvent) -> Unit = {},
) {
    var currentState: String = initialState
        private set
    private var previousState: String? = null
    private var currentTime = 0f
    private var previousTime = 0f
    private var blendElapsed = 0f
    private var blendDuration = 0f

    val params = mutableMapOf<String, Float>()
    val flags = mutableMapOf<String, Boolean>()

    init { require(initialState in clips) { "Initial animation state '$initialState' missing." } }

    fun setState(next: String, blendSeconds: Float = 0.12f) {
        if (next == currentState || next !in clips) return
        previousState = currentState
        previousTime = currentTime
        currentState = next
        currentTime = 0f
        blendElapsed = 0f
        blendDuration = blendSeconds.coerceAtLeast(0f)
    }

    fun step(dt: Float): Map<String, Float> {
        require(dt >= 0f && dt.isFinite())
        for (tr in transitions) {
            if (tr.from == currentState && tr.condition(params, flags)) {
                setState(tr.to, tr.blendDuration)
                break
            }
        }
        val clip = clips.getValue(currentState)
        val prevT = currentTime
        currentTime += dt
        clip.eventsBetween(prevT, currentTime).forEach(onEvent)

        val curSample = clip.sample(currentTime)
        val pState = previousState ?: return curSample
        if (blendDuration <= 0f || blendElapsed >= blendDuration) {
            previousState = null
            return curSample
        }
        blendElapsed += dt
        previousTime += dt
        val w = (blendElapsed / blendDuration).coerceIn(0f, 1f)
        val prevSample = clips.getValue(pState).sample(previousTime)
        val out = LinkedHashMap<String, Float>(curSample.size + prevSample.size)
        for (k in (prevSample.keys + curSample.keys)) {
            val a = prevSample[k] ?: curSample[k] ?: 0f
            val b = curSample[k] ?: prevSample[k] ?: 0f
            out[k] = a + (b - a) * w
        }
        return out
    }
}
