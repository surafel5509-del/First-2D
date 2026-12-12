package dev.first2d.engine.effects

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.Camera2D
import dev.first2d.engine.render.Surface
import kotlin.random.Random

enum class Emission(val title: String, val color: Int) {
    NONE("Off", 0), FIREFLIES("Fireflies", 0xcaff62), SPARKS("Sparks", 0xffb445),
    TRAIL("Trail", 0x44eaff), SNOW("Snow", 0xf1f5ff)
}

/** A small fixed pool per simulation. Drawing is read-only; pausing freezes both birth and movement. */
class Particles {
    class Speck {
        var x = 0f; var y = 0f; var vx = 0f; var vy = 0f
        var size = 0f; var life = 0f; var remaining = 0f; var rgb = 0
    }
    private val pool = Array(384) { Speck() }
    private var random = Random(12L)
    var count = 0
        private set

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
                p.x += p.vx * dt; p.y += p.vy * dt
                i++
            }
        }
    }

    fun emit(box: Box, kind: Emission, amount: Int, burst: Boolean = false) {
        if (kind == Emission.NONE) return
        repeat(minOf(amount, pool.size - count)) {
            val p = pool[count++]
            p.rgb = kind.color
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
