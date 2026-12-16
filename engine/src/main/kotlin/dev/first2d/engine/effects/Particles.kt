package dev.first2d.engine.effects

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.Camera2D
import dev.first2d.engine.render.Surface
import kotlin.random.Random

enum class Emission(val title: String, val color: Int) {
    NONE("Off", 0), FIREFLIES("Fireflies", 0xcaff62), SPARKS("Sparks", 0xffb445),
    TRAIL("Trail", 0x44eaff), SNOW("Snow", 0xf1f5ff),
    FIRE("Fire", 0xff6a24), SMOKE("Smoke", 0x8b95a5),
    RAIN("Rain", 0x6ec5ff), EXPLOSION("Explosion", 0xffaa2b),
}

/** Fully customizable particle emitter descriptor for scripts and custom effects. */
data class ParticleConfig(
    val colorRgb: Int = 0xffaa2b,
    val minSize: Float = 2f,
    val maxSize: Float = 7f,
    val speedMin: Float = 20f,
    val speedMax: Float = 140f,
    val gravityY: Float = 0f,
    val lifeMin: Float = 0.4f,
    val lifeMax: Float = 1.2f,
    val spreadRad: Float = (kotlin.math.PI * 2.0).toFloat(),
    val baseAngleRad: Float = -kotlin.math.PI.toFloat() / 2f,
)

/** A small fixed pool per simulation. Drawing is read-only; pausing freezes both birth and movement. */
class Particles(maxParticles: Int = DEFAULT_POOL_SIZE) {
    class Speck {
        var x = 0f; var y = 0f; var vx = 0f; var vy = 0f; var gy = 0f
        var size = 0f; var life = 0f; var remaining = 0f; var rgb = 0
    }
    private val pool = Array(maxParticles.coerceIn(16, 4096)) { Speck() }
    private var random = Random(12L)
    var count = 0
        private set

    companion object { const val DEFAULT_POOL_SIZE = 384 }

    fun clear() { count = 0; random = Random(12L) }
    fun advance(dt: Float) {
        var i = 0
        while (i < count) {
            val p = pool[i]
            p.remaining -= dt
            if (p.remaining <= 0f) {
                count--
                pool[i] = pool[count]; pool[count] = p
            } else {
                p.vy += p.gy * dt
                p.x += p.vx * dt; p.y += p.vy * dt
                i++
            }
        }
    }

    fun emitCustom(box: Box, config: ParticleConfig, amount: Int) {
        repeat(minOf(amount.coerceAtLeast(0), pool.size - count)) {
            val p = pool[count++]
            p.rgb = config.colorRgb
            p.x = box.x + random.nextFloat() * box.w
            p.y = box.y + random.nextFloat() * box.h
            val angle = config.baseAngleRad + (random.nextFloat() - 0.5f) * config.spreadRad
            val speed = config.speedMin + random.nextFloat() * (config.speedMax - config.speedMin).coerceAtLeast(0f)
            p.vx = kotlin.math.cos(angle) * speed
            p.vy = kotlin.math.sin(angle) * speed
            p.gy = config.gravityY
            p.life = (config.lifeMin + random.nextFloat() * (config.lifeMax - config.lifeMin).coerceAtLeast(0f)).coerceAtLeast(0.05f)
            p.remaining = p.life
            p.size = config.minSize + random.nextFloat() * (config.maxSize - config.minSize).coerceAtLeast(0f)
        }
    }

    fun emit(box: Box, kind: Emission, amount: Int, burst: Boolean = false) {
        if (kind == Emission.NONE) return
        if (kind == Emission.FIRE) {
            emitCustom(box, ParticleConfig(0xff6a24, 3f, 8f, 35f, 105f, -50f, 0.35f, 0.85f, 0.9f, -1.57f), amount)
            return
        }
        if (kind == Emission.SMOKE) {
            emitCustom(box, ParticleConfig(0x8b95a5, 5f, 12f, 16f, 48f, -24f, 0.9f, 1.9f, 0.7f, -1.57f), amount)
            return
        }
        if (kind == Emission.RAIN) {
            emitCustom(box, ParticleConfig(0x6ec5ff, 1.8f, 3.2f, 260f, 340f, 180f, 0.45f, 0.95f, 0.1f, 1.45f), amount)
            return
        }
        if (kind == Emission.EXPLOSION) {
            emitCustom(box, ParticleConfig(0xffaa2b, 3f, 9f, 90f, 290f, 210f, 0.28f, 0.72f, 6.283f, 0f), amount)
            return
        }
        repeat(minOf(amount, pool.size - count)) {
            val p = pool[count++]
            p.rgb = kind.color
            p.gy = 0f
            p.x = box.x + random.nextFloat() * box.w
            p.y = box.y + random.nextFloat() * box.h
            p.vx = (random.nextFloat() - .5f) * if (burst) 240f else 42f
            p.vy = when {
                burst -> (random.nextFloat() - .65f) * 220f
                kind == Emission.SNOW -> 40f + random.nextFloat() * 36f
                kind == Emission.SPARKS -> -70f - random.nextFloat() * 44f
                kind == Emission.TRAIL -> 0f
                else -> -15f - random.nextFloat() * 29f
            }
            p.life = if (burst || kind == Emission.TRAIL) .45f else .6f + random.nextFloat() * 1.4f
            p.remaining = p.life
            p.size = 2f + random.nextFloat() * if (kind == Emission.TRAIL) 8f else 4f
        }
    }

    fun draw(s: Surface, camera: Camera2D) {
        val region = camera.visible
        for (i in 0 until count) {
            val p = pool[i]
            if (p.x !in region.x..region.right || p.y !in region.y..region.bottom) continue
            val fraction = p.remaining / p.life
            val size = p.size * (.5f + .5f * fraction)
            val rect = camera.screen(Box(p.x, p.y, size, size))
            val alpha = (255 * fraction).toInt().coerceIn(0, 255)
            s.rect(rect.inset(-rect.w), p.rgb or ((alpha / 6) shl 24), rect.w * 1.5f)
            s.rect(rect, p.rgb or (alpha shl 24))
        }
    }
}
