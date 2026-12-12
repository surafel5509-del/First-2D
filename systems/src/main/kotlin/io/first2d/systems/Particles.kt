package io.first2d.systems

import io.first2d.engine.Emitter
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Particle state lives outside the scene document: it is runtime state, deterministic per seed,
 * and pooled in flat arrays so emission never allocates during a frame.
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
    private val rateBudget = HashMap<Int, Float>()

    var emitted = 0
        private set

    private fun grow() {
        val next = capacity * 2
        x = x.copyOf(next); y = y.copyOf(next); vx = vx.copyOf(next); vy = vy.copyOf(next)
        life = life.copyOf(next); total = total.copyOf(next); angle = angle.copyOf(next)
        spin = spin.copyOf(next); size = size.copyOf(next); entity = entity.copyOf(next)
        capacity = next
    }

    fun count(id: Int): Int {
        var n = 0
        for (i in 0 until alive) if (entity[i] == id) n++
        return n
    }

    fun burst(id: Int, atX: Float, atY: Float, emitter: Emitter, amount: Int = emitter.burst) {
        repeat(amount.coerceIn(0, 4096)) {
            if (alive == capacity) grow()
            val spread = emitter.spread.coerceIn(0f, 360f)
            val direction = (random.nextFloat() * 360f - spread / 2f) * (Math.PI / 180.0).toFloat()
            val speed = emitter.speed * (0.65f + random.nextFloat() * 0.35f) * 0.6f
            val i = alive++
            x[i] = atX; y[i] = atY
            vx[i] = cos(direction) * speed
            vy[i] = sin(direction) * speed + emitter.speed
            total[i] = emitter.life * (0.75f + random.nextFloat() * 0.5f)
            life[i] = total[i]
            angle[i] = random.nextFloat() * 360f
            spin[i] = emitter.spin * (random.nextFloat() - 0.5f) * 2f
            size[i] = emitter.startSize
            entity[i] = id
            emitted++
        }
    }

    /** Continuous emission uses a per-emitter budget so the rate is independent of frame rate. */
    fun emit(id: Int, atX: Float, atY: Float, emitter: Emitter, dt: Float, active: Boolean = true) {
        if (!active || emitter.rate <= 0f) { rateBudget[id] = 0f; return }
        val budget = (rateBudget[id] ?: 0f) + emitter.rate * dt
        val whole = budget.toInt()
        rateBudget[id] = budget - whole
        if (whole > 0) burst(id, atX, atY, emitter, whole)
    }

    fun step(dt: Float, emitterOf: (Int) -> Emitter?) {
        var i = 0
        while (i < alive) {
            life[i] -= dt
            if (life[i] <= 0f) {
                val last = --alive
                if (i != last) move(last, i)
                continue
            }
            val spec = emitterOf(entity[i])
            val gravity = spec?.gravity ?: 0f
            vy[i] += gravity * dt
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt
            angle[i] += spin[i] * dt
            val t = 1f - life[i] / total[i]
            size[i] = (spec?.startSize ?: size[i]) + ((spec?.endSize ?: 0f) - (spec?.startSize ?: size[i])) * t
            i++
        }
    }

    private fun move(from: Int, to: Int) {
        x[to] = x[from]; y[to] = y[from]; vx[to] = vx[from]; vy[to] = vy[from]
        life[to] = life[from]; total[to] = total[from]; angle[to] = angle[from]; spin[to] = spin[from]
        size[to] = size[from]; entity[to] = entity[from]
    }

    /** 0..1 progress used for colour and opacity over lifetime. */
    fun progress(i: Int) = if (total[i] <= 0f) 1f else 1f - life[i] / total[i]

    fun clear() { alive = 0; rateBudget.clear(); emitted = 0 }
    val live get() = alive
    fun x(i: Int) = x[i]
    fun y(i: Int) = y[i]
    fun id(i: Int) = entity[i]
    fun sizeOf(i: Int) = size[i]
}
