package io.first2d.systems

import io.first2d.engine.Emitter
import io.first2d.engine.Ramp
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Particle state lives outside the scene document: it is runtime state, deterministic per seed,
 * and pooled in flat arrays so emission never allocates during a frame.
 *
 * Every emitter field is honoured here rather than in the renderer, so a headless suite measures
 * exactly the behaviour a device shows. Per-particle randomness is drawn from one seeded source in
 * a fixed order, which keeps a replay of the same inputs identical.
 */
class Particles(seed: Long = 0x5eed) {
    private val random = Random(seed)
    private var capacity = 256
    private var alive = 0
    var x = FloatArray(capacity); var y = FloatArray(capacity)
    var vx = FloatArray(capacity); var vy = FloatArray(capacity)
    var life = FloatArray(capacity); var total = FloatArray(capacity)
    var angle = FloatArray(capacity); var spin = FloatArray(capacity)
    var size = FloatArray(capacity)
    var entity = IntArray(capacity)
    /** Constant random colour per particle, used by [Ramp.RANDOM]. */
    private var shade = FloatArray(capacity)
    private val rateBudget = HashMap<Int, Float>()
    private val aliveCount = HashMap<Int, Int>()
    /** Seconds this pool has run, used by the pulse modulation. */
    private var clock = 0f

    var emitted = 0
        private set

    private fun grow() {
        val next = capacity * 2
        x = x.copyOf(next); y = y.copyOf(next); vx = vx.copyOf(next); vy = vy.copyOf(next)
        life = life.copyOf(next); total = total.copyOf(next); angle = angle.copyOf(next)
        spin = spin.copyOf(next); size = size.copyOf(next); entity = entity.copyOf(next)
        shade = shade.copyOf(next)
        capacity = next
    }

    fun count(id: Int): Int = aliveCount[id] ?: 0

    /** One particle. Returns false when the emitter is at its cap or the pool is full of it. */
    private fun spawn(id: Int, atX: Float, atY: Float, emitter: Emitter, launch: Float = 1f): Boolean {
        if ((aliveCount[id] ?: 0) >= emitter.maxParticles.coerceIn(1, 4096)) return false
        if (alive == capacity) {
            // Growing is unbounded in principle; the per-emitter cap is what actually stops that.
            if (capacity >= MAX_CAPACITY) return false
            grow()
        }
        val spread = emitter.spread.coerceIn(0f, 360f)
        // A 360-degree spread must not be biased by the half-spread offset.
        val jitter = if (spread >= 360f) random.nextFloat() * 360f else random.nextFloat() * spread - spread / 2f
        val direction = Math.toRadians((emitter.angle + jitter).toDouble()).toFloat()
        val speed = emitter.speed * (1f + (random.nextFloat() * 2f - 1f) * emitter.speedSpread.coerceIn(0f, 2f))
        val radius = emitter.radius.coerceAtLeast(0f)
        val offset = if (radius > 0f) random.nextFloat() * radius else 0f
        val offsetAngle = random.nextFloat() * (Math.PI * 2).toFloat()
        val i = alive++
        x[i] = atX + cos(offsetAngle) * offset
        y[i] = atY + sin(offsetAngle) * offset
        vx[i] = cos(direction) * speed * launch
        vy[i] = sin(direction) * speed * launch
        val spreadLife = emitter.lifeSpread.coerceIn(0f, 1f)
        total[i] = (emitter.life * (1f - spreadLife + random.nextFloat() * spreadLife * 2f)).coerceAtLeast(.01f)
        life[i] = total[i]
        angle[i] = random.nextFloat() * 360f
        spin[i] = emitter.spin * (1f + (random.nextFloat() * 2f - 1f) * emitter.spinSpread.coerceIn(0f, 2f))
        size[i] = (emitter.startSize * (1f + (random.nextFloat() * 2f - 1f) * emitter.sizeSpread.coerceIn(0f, 1f)))
            .coerceAtLeast(0f)
        entity[i] = id
        shade[i] = random.nextFloat()
        aliveCount[id] = (aliveCount[id] ?: 0) + 1
        emitted++
        return true
    }

    fun burst(id: Int, atX: Float, atY: Float, emitter: Emitter, amount: Int = emitter.burst) {
        repeat(amount.coerceIn(0, 4096)) {
            if (!spawn(id, atX, atY, emitter)) return
        }
    }

    /**
     * Continuous emission uses a per-emitter budget so the rate is independent of frame rate.
     * A paused emitter keeps its budget neutral, so resuming does not dump a backlog.
     */
    fun emit(id: Int, atX: Float, atY: Float, emitter: Emitter, dt: Float, active: Boolean = true) {
        if (!active || !emitter.playing || emitter.rate <= 0f) { rateBudget[id] = 0f; return }
        val launch = pulseFactor(emitter)
        if (launch <= 0f) { rateBudget[id] = 0f; return }
        val budget = (rateBudget[id] ?: 0f) + emitter.rate * launch * dt
        val whole = budget.toInt().coerceAtMost(4096)
        rateBudget[id] = budget - budget.toInt()
        var placed = 0
        while (placed < whole) {
            if (!spawn(id, atX, atY, emitter, launch)) break
            placed++
        }
    }

    /**
     * Speed multiplier from the emitter's pulse. A sine over elapsed time, mapped to
     * `1 - pulse .. 1`, so 0 pulse is exactly the old constant behaviour.
     */
    private fun pulseFactor(emitter: Emitter): Float {
        val amount = emitter.pulse.coerceIn(0f, 1f)
        if (amount <= 0f) return 1f
        val phase = clock * emitter.pulseRate.coerceIn(.01f, 60f) * (Math.PI * 2).toFloat()
        return 1f - amount * (0.5f + 0.5f * sin(phase.toDouble()).toFloat())
    }

    /**
     * Fills an emitter with the particles it would already have, so an ambient effect starts
     * mid-life instead of fading up from nothing when a scene loads.
     */
    fun prewarm(id: Int, atX: Float, atY: Float, emitter: Emitter) {
        val seconds = emitter.prewarm.coerceIn(0f, 30f)
        if (seconds <= 0f || !emitter.playing) return
        val count = (emitter.rate * seconds).toInt().coerceIn(0, emitter.maxParticles)
        if (count == 0) return
        var placed = 0
        while (placed < count) {
            if (!spawn(id, atX, atY, emitter)) break
            placed++
        }
        // Age them so their lifetimes are spread across the warm-up window, not stacked at birth.
        for (i in 0 until alive) {
            if (entity[i] == id) life[i] = (life[i] - random.nextFloat() * seconds).coerceAtLeast(.01f)
        }
    }

    fun step(dt: Float, emitterOf: (Int) -> Emitter?) {
        clock += dt
        var i = 0
        while (i < alive) {
            life[i] -= dt
            if (life[i] <= 0f) {
                aliveCount[entity[i]] = ((aliveCount[entity[i]] ?: 1) - 1).coerceAtLeast(0)
                val last = --alive
                if (i != last) move(last, i)
                continue
            }
            val spec = emitterOf(entity[i])
            val gravity = (spec?.gravity ?: 0f)
            vy[i] += gravity * dt
            vx[i] += (spec?.wind ?: 0f) * dt
            val damping = (spec?.damping ?: 0f).coerceIn(0f, 32f)
            if (damping > 0f) {
                // Exponential decay is stable at any frame rate, unlike v -= v*d*dt.
                val keep = exp(-damping * dt)
                vx[i] *= keep; vy[i] *= keep
            }
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt
            angle[i] += spin[i] * dt
            val t = 1f - life[i] / total[i]
            val start = spec?.startSize ?: size[i]
            val end = spec?.endSize ?: 0f
            size[i] = start + (end - start) * t
            i++
        }
    }

    private fun move(from: Int, to: Int) {
        x[to] = x[from]; y[to] = y[from]; vx[to] = vx[from]; vy[to] = vy[from]
        life[to] = life[from]; total[to] = total[from]; angle[to] = angle[from]; spin[to] = spin[from]
        size[to] = size[from]; entity[to] = entity[from]; shade[to] = shade[from]
    }

    /** 0..1 progress used for colour and opacity over lifetime. */
    fun progress(i: Int) = if (total[i] <= 0f) 1f else (1f - life[i] / total[i]).coerceIn(0f, 1f)

    /**
     * 0..1 position along the emitter's colour ramp, which is not always its progress: FLASH and
     * FADE_IN reshape it, and RANDOM gives each particle a constant colour.
     */
    fun rampAt(i: Int, ramp: Ramp): Float {
        val t = progress(i)
        return when (ramp) {
            Ramp.INSIDE_OUT -> t
            Ramp.OUTSIDE_IN -> 1f - t
            Ramp.FLASH -> if (t < .5f) t * 2f else (1f - t) * 2f
            Ramp.FADE_IN -> if (t < .5f) t * 2f else 1f
            Ramp.RANDOM -> shade[i]
        }
    }

    /** Speed of one particle, used by suites to prove damping and wind do what they claim. */
    fun speed(i: Int): Float = sqrt(vx[i] * vx[i] + vy[i] * vy[i])

    fun clear() { alive = 0; rateBudget.clear(); aliveCount.clear(); clock = 0f; emitted = 0 }
    val live get() = alive
    fun x(i: Int) = x[i]
    fun y(i: Int) = y[i]
    fun id(i: Int) = entity[i]
    fun sizeOf(i: Int) = size[i]
    fun angleOf(i: Int) = angle[i]

    companion object {
        /** Absolute ceiling on the flat arrays, independent of what an emitter asks for. */
        const val MAX_CAPACITY = 16384
    }
}
