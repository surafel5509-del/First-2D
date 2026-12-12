package io.first2d.runtime.graphics

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Mesh
import com.badlogic.gdx.graphics.VertexAttribute
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.Disposable
import io.first2d.engine.*
import io.first2d.systems.Shadows

/**
 * 2D light map rendered into the framebuffer with additive blending, one geometry pass per
 * light. Each light uses a visibility polygon (exact ray casting against occluder corners), so
 * occluders cut true wedges out of the lit area rather than darkening it. The per-vertex alpha
 * falls off with distance, which gives a radial gradient for a few hundred vertices.
 *
 * The pass is deliberately independent of the sprite batch: it binds its own mesh and shader and
 * restores the OpenGL state it changed, so it can run between any two draws.
 */
class Lights : Disposable {
    private val points = FloatArray((MAX_EDGES * 2 + 2) * 2)
    private val vertices = FloatArray((MAX_EDGES * 2 + 2) * 5 * 3)
    private val edges = FloatArray(MAX_EDGES * 4)
    private val projection = Matrix4()
    private val mesh: Mesh = Mesh(false, MAX_VERTICES, 0,
        VertexAttribute.Position(), VertexAttribute.ColorPacked())

    var lights = 0
        private set
    var occluders = 0
        private set
    var triangles = 0
        private set

    private val vertexShader = """
        attribute vec4 a_position;
        attribute vec4 a_color;
        uniform mat4 u_projTrans;
        varying vec4 v_color;
        void main() { v_color = a_color; gl_Position = u_projTrans * a_position; }
    """

    private val fragmentShader = """
        #ifdef GL_ES
        precision mediump float;
        #endif
        varying vec4 v_color;
        void main() { gl_FragColor = v_color; }
    """

    private val program: ShaderProgram? = ShaderProgram(vertexShader, fragmentShader).takeIf {
        if (it.isCompiled) true else { it.dispose(); false }
    }

    /** True when a device could create the shader, so callers can report the fallback honestly. */
    val supported get() = program != null

    /**
     * Renders every enabled light. [occluders] are world-space x,y,w,h rectangles. Ambient light
     * is applied by the caller as a flat colour so a scene with no lights still looks correct.
     */
    fun render(world: World, view: View, occluders: List<FloatArray>) {
        lights = 0; triangles = 0
        val shader = program ?: return
        val list = world.drawOrder
        var any = false
        for (i in list.indices) if (list[i].enabled && list[i].light != null) { any = true; break }
        if (!any) return
        this.occluders = occluders.size
        val count = Shadows.rectEdges(occluders, edges)
        projection.setToOrtho2D(view.left, view.bottom, view.worldWidth, view.worldHeight)
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
        shader.bind()
        shader.setUniformMatrix("u_projTrans", projection)
        for (i in list.indices) {
            val e = list[i]
            val light = e.light ?: continue
            if (!e.enabled) continue
            if (emit(e, light, count)) lights++
        }
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    /**
     * Builds one light as a triangle fan from the light position to consecutive visibility
     * polygon points. Alpha drops to zero at the rim and follows the circle rather than the
     * polygon, so straight shadow edges do not show a hard lit band.
     */
    private fun emit(e: Entity, light: Light, edgeCount: Int): Boolean {
        val radius = light.radius
        val intensity = light.intensity.coerceIn(0f, 10f)
        if (radius <= 0f || intensity <= 0f) return false
        val cx = e.transform.x
        val cy = e.transform.y
        val n = if (light.shadows && edgeCount > 0) {
            Shadows.visibility(cx, cy, radius, edges, points, light.mask)
        } else {
            Shadows.visibility(cx, cy, radius, FloatArray(0), points, light.mask)
        }
        if (n < 3) return false
        val c = colorOf(light.color)
        val r = c[0] * intensity; val g = c[1] * intensity; val b = c[2] * intensity
        val v = vertices
        var at = 0
        var written = 0
        for (k in 0 until n) {
            val nx = points[((k + 1) % n) * 2]
            val ny = points[((k + 1) % n) * 2 + 1]
            if (written + 3 > MAX_VERTICES) break
            // Centre vertex, then the two polygon points, each with matching falloff alpha.
            v[at++] = cx; v[at++] = cy; v[at++] = r; v[at++] = g; v[at++] = b; v[at++] = intensity
            v[at++] = points[k * 2]; v[at++] = points[k * 2 + 1]
            v[at++] = r; v[at++] = g; v[at++] = b; v[at++] = falloff(cx, cy, points[k * 2], points[k * 2 + 1], radius) * intensity
            v[at++] = nx; v[at++] = ny
            v[at++] = r; v[at++] = g; v[at++] = b; v[at++] = falloff(cx, cy, nx, ny, radius) * intensity
            written += 3
        }
        if (written == 0) return false
        mesh.setVertices(v, 0, written * 5)
        mesh.render(program, GL20.GL_TRIANGLES, 0, written)
        triangles += written / 3
        return true
    }

    /** Smooth distance falloff, squared for a softer centre and a clean rim. */
    private fun falloff(cx: Float, cy: Float, x: Float, y: Float, radius: Float): Float {
        val dx = (x - cx) / radius; val dy = (y - cy) / radius
        val d = (dx * dx + dy * dy).coerceIn(0f, 1f)
        val k = 1f - d
        return k * k
    }

    private fun colorOf(hex: String): FloatArray {
        val clean = if (hex.length >= 8) hex else hex.padEnd(8, 'f')
        return floatArrayOf(
            clean.substring(0, 2).toInt(16) / 255f,
            clean.substring(2, 4).toInt(16) / 255f,
            clean.substring(4, 6).toInt(16) / 255f,
            clean.substring(6, 8).toInt(16) / 255f
        )
    }

    override fun dispose() { program?.dispose(); mesh.dispose() }

    companion object {
        const val MAX_VERTICES = 60_000
        const val MAX_EDGES = 4096
    }
}
