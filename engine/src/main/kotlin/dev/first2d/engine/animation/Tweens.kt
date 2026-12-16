package dev.first2d.engine.animation

import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/** Parametric curves in [0, 1]. Overshooting curves leave the range on purpose; callers clamp what must stay bounded. */
enum class Ease(val title: String) {
    LINEAR("Linear"),
    IN_QUAD("In · quadratic"), OUT_QUAD("Out · quadratic"), IN_OUT_QUAD("In-out · quadratic"),
    IN_CUBIC("In · cubic"), OUT_CUBIC("Out · cubic"), IN_OUT_CUBIC("In-out · cubic"),
    IN_BACK("In · back"), OUT_BACK("Out · back"), OUT_ELASTIC("Out · elastic"), OUT_BOUNCE("Out · bounce");

    fun apply(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return when (this) {
            LINEAR -> x
            IN_QUAD -> x * x
            OUT_QUAD -> 1f - (1f - x) * (1f - x)
            IN_OUT_QUAD -> if (x < .5f) 2f * x * x else 1f - (-2f * x + 2f) * (-2f * x + 2f) / 2f
            IN_CUBIC -> x * x * x
            OUT_CUBIC -> 1f - (1f - x) * (1f - x) * (1f - x)
            IN_OUT_CUBIC -> if (x < .5f) 4f * x * x * x else 1f - (-2f * x + 2f) * (-2f * x + 2f) * (-2f * x + 2f) / 2f
            IN_BACK -> { val c3 = C1 + 1f; c3 * x * x * x - C1 * x * x }
            OUT_BACK -> { val c3 = C1 + 1f; 1f + c3 * (x - 1f) * (x - 1f) * (x - 1f) + C1 * (x - 1f) * (x - 1f) }
            OUT_ELASTIC -> if (x == 0f || x == 1f) x else {
                val period = 2f * Math.PI.toFloat() / 3f
                2f.pow(-10f * x) * sin((x * 10f - .75f) * period) + 1f
            }
            OUT_BOUNCE -> {
                val n = 7.5625f; val d = 2.75f
                when {
                    x < 1f / d -> n * x * x
                    x < 2f / d -> { val y = x - 1.5f / d; n * y * y + .75f }
                    x < 2.5f / d -> { val y = x - 2.25f / d; n * y * y + .9375f }
                    else -> { val y = x - 2.625f / d; n * y * y + .984375f }
                }
            }
        }
    }

    companion object {
        private const val C1 = 1.70158f
        fun fromKey(key: String): Ease? = entries.firstOrNull { it.name.lowercase().replace('_', '-') == key.trim().lowercase() }
    }
}

/**
 * Time-based animation of a single numeric channel. Tweens are data: the host samples [value] after
 * advancing, applies it to its own state and discards finished tweens. Deterministic for recordings.
 */
class Tween internal constructor(
    val handle: Int,
    val target: String,
    val property: Tweens.Property,
    val from: Float,
    val to: Float,
    val duration: Float,
    val ease: Ease,
    val loops: Int,
    val yoyo: Boolean,
    val delay: Float,
) {
    internal var elapsed = 0f
        private set
    var value = from
        private set
    /** Total time including delays and every loop, after which the tween reports [done]. */
    val total = delay + duration * loops
    val done get() = elapsed >= total
    val active get() = !done

    internal fun advance(dt: Float) {
        elapsed = (elapsed + dt).coerceAtMost(total)
        value = if (loops == 1 && !yoyo) ease.apply(((elapsed - delay) / duration).coerceIn(0f, 1f)).let { from + (to - from) * it }
        else {
            val cycle = floor(((elapsed - delay).coerceAtLeast(0f)) / duration).toInt().coerceIn(0, loops - 1)
            val local = ((elapsed - delay) - cycle * duration) / duration
            val forward = !yoyo || cycle % 2 == 0
            from + (to - from) * ease.apply(if (forward) local else 1f - local)
        }
    }

    internal fun sample() { elapsed = 0f; value = from }
}

/** Bounded pool of active tweens. The newest tween for a target and property wins when sampling. */
class Tweens {
    enum class Property(val title: String, val key: String) {
        X("Position X", "x"), Y("Position Y", "y"), ROTATION("Rotation", "rotation"),
        SCALE("Scale", "scale"), OPACITY("Opacity", "opacity");

        companion object {
            fun fromKey(key: String): Property? = entries.firstOrNull { it.key == key.trim().lowercase() }
        }
    }

    private val active = ArrayList<Tween>(16)
    private var serial = 0
    val size get() = active.size

    fun start(
        target: String, property: Property, from: Float, to: Float, duration: Float,
        ease: Ease = Ease.IN_OUT_QUAD, loops: Int = 1, yoyo: Boolean = false, delay: Float = 0f,
    ): Tween? {
        // One tween per channel: a new one replaces the old so channels never fight.
        val replaced = active.any { it.target == target && it.property == property }
        if (active.size >= MAX_ACTIVE && !replaced || !target.isNotBlank() || !from.isFinite() || !to.isFinite()) return null
        if (!duration.isFinite() || duration <= 0f || duration > MAX_DURATION || loops !in 1..MAX_LOOPS) return null
        if (!delay.isFinite() || delay < 0f || delay > MAX_DURATION) return null
        active.removeAll { it.target == target && it.property == property }
        val tween = Tween(++serial, target, property, from, to, duration, ease, loops, yoyo, delay)
        active += tween
        return tween
    }

    fun advance(dt: Float) {
        require(dt >= 0f && dt.isFinite())
        finished.clear()
        var i = 0
        while (i < active.size) {
            val tween = active[i]
            tween.advance(dt)
            if (tween.done) {
                active.removeAt(i)
                finished += tween
            } else i++
        }
    }

    private val finished = ArrayList<Tween>(8)

    /** Tweens that finished during the last [advance]; cleared on the following advance. */
    fun completed(): List<Tween> = finished.toList()

    /** Most recently started tween for the channel, or null. */
    fun tween(target: String, property: Property): Tween? = active.lastOrNull { it.target == target && it.property == property }

    fun value(target: String, property: Property): Float? = tween(target, property)?.value

    fun cancel(target: String): Int = cancelAll(target).size

    /** Removes every tween of [target] and returns them so hosts can drop their completion hooks. */
    fun cancelAll(target: String): List<Tween> {
        val removed = active.filter { it.target == target }
        active.removeAll { it.target == target }
        return removed
    }

    fun cancel(handle: Int): Boolean = active.removeAll { it.handle == handle }

    fun clear() { active.clear(); finished.clear() }

    companion object {
        const val MAX_ACTIVE = 64
        const val MAX_DURATION = 600f
        const val MAX_LOOPS = 10_000

        /** Transform after applying every active channel of [target]. [origin] is the untweened pose. */
        fun apply(tweens: Tweens, target: String, origin: dev.first2d.engine.scene.Transform): dev.first2d.engine.scene.Transform {
            var x: Float? = null; var y: Float? = null; var rotation: Float? = null; var scale: Float? = null
            for (tween in tweens.active) {
                if (tween.target != target) continue
                when (tween.property) {
                    Property.X -> x = tween.value
                    Property.Y -> y = tween.value
                    Property.ROTATION -> rotation = tween.value
                    Property.SCALE -> scale = tween.value.coerceIn(.05f, 20f)
                    Property.OPACITY -> Unit
                }
            }
            if (x == null && y == null && rotation == null && scale == null) return origin
            val s = scale ?: 1f
            return origin.copy(
                x = x ?: origin.x, y = y ?: origin.y, rotation = rotation ?: origin.rotation,
                width = (origin.width * s).coerceIn(1f, 4096f), height = (origin.height * s).coerceIn(1f, 4096f))
        }
    }
}
