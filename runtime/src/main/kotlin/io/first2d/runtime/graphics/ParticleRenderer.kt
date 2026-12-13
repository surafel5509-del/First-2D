package io.first2d.runtime.graphics

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.Disposable
import io.first2d.engine.Entity
import io.first2d.systems.Particles

/**
 * Draws the runtime particle pool. Particles live outside the scene document, so this pass takes
 * the pool and resolves the emitter spec from the entity each particle belongs to. Colour and
 * size are interpolated per particle; nothing is allocated while drawing.
 */
class ParticleRenderer(private val resources: Resources) : Disposable {
    private val batch = SpriteBatch(1024)
    private val projection = Matrix4()
    private val region = TextureRegion()
    private val tint = Color()
    private val first = Color()
    private val last = Color()
    var drawn = 0
        private set

    fun render(particles: Particles, world: io.first2d.engine.World, view: View) {
        drawn = 0
        val live = particles.live
        if (live == 0) return
        projection.setToOrtho2D(view.left, view.bottom, view.worldWidth, view.worldHeight)
        batch.projectionMatrix = projection
        Gdx.gl.glEnable(GL20.GL_BLEND)
        batch.begin()
        var bound: String? = null
        for (i in 0 until live) {
            val e = world[particles.id(i)] ?: continue
            val spec = e.emitter ?: continue
            // The emitter's ramp reshapes colour and opacity; size interpolation stays linear.
            val progress = particles.rampAt(i, spec.ramp)
            val size = particles.sizeOf(i)
            if (size <= 0f) continue
            // Particles from one emitter share a texture; only rebind when it changes.
            val texture = if (bound == spec.texture) region else resources.image(spec.texture).also { bound = spec.texture }
            blend(spec.from, spec.to, progress)
            batch.setColor(tint)
            val half = size * .5f
            // Draw about the centre so spin rotates the particle instead of orbiting it.
            batch.draw(texture, particles.x(i) - half, particles.y(i) - half,
                half, half, size, size, 1f, 1f, particles.angleOf(i))
            drawn++
        }
        batch.end()
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    /**
     * Colour ramps from the emitter's from-colour to its to-colour over the particle's life.
     * Alpha is interpolated separately because `lerp` already multiplies all four channels.
     */
    private fun blend(from: String, to: String, progress: Float) {
        val t = progress.coerceIn(0f, 1f)
        first.set(resources.color(from))
        last.set(resources.color(to))
        val alpha = first.a + (last.a - first.a) * t
        tint.set(first).lerp(last, t)
        tint.a = alpha
    }

    override fun dispose() = batch.dispose()
}
