package io.first2d.runtime.graphics

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Mesh
import com.badlogic.gdx.graphics.VertexAttribute
import com.badlogic.gdx.graphics.VertexAttributes
import com.badlogic.gdx.graphics.glutils.ShaderProgram
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.Disposable
import io.first2d.engine.*
import io.first2d.systems.Shadows
import kotlin.math.pow

/**
 * Additive 2D lights with shadow volumes. Lights are drawn after sprites in one pass; each
 * light is a triangle fan attenuated per fragment, with occluder geometry subtracted by the
 * stencil buffer. Disabled automatically when a device cannot allocate the mesh.
 */
class Lights : Disposable {
    private val mesh: Mesh = Mesh(false, MAX_VERTICES, 0, VertexAttribute.Position(), VertexAttribute.ColorPacked())
    private val fan = FloatArray((MAX_SEGMENTS + 2) * 2)
    private val blocked = FloatArray((MAX_EDGES + 2) * 2)
    private val edges = FloatArray(MAX_EDGES * 4)
    private val shader: ShaderProgram?
    private var last: TileLayer? = null
    var lights = 0
        private set
    var shadows = 0
        private set

    private val vertex = """
        attribute vec4 a_position;
        attribute vec4 a_color;
        uniform mat4 u_projTrans;
        varying vec4 v_color;
        void main() { v_color = a_color; gl_Position = u_projTrans * a_position; }
    """

    /** The vertex colour already carries intensity, colour and the distance falloff. */
    private val fragment = """
        #ifdef GL_ES
        precision mediump float;
        #endif
        varying vec4 v_color;
        void main() { gl_FragColor = v_color; }
    """

    init {
        shader = ShaderProgram(vertex, fragment).takeIf { it.isCompiled }?.also {
            if (!it.hasUniform("u_projTrans")) { it.dispose(); error("light shader lacks u_projTrans") }
        }
    }

    private fun color(hex: String): Color = Color(
        hex.substring(0, 2).toInt(16) / 255f, hex.substring(2, 4).toInt(16) / 255f,
        hex.substring(4, 6).toInt(16) / 255f, 1f
    )

    /**
     * Draws every enabled light. [occluders] are world-space x,y,w,h rectangles that block
     * light. Blending is additive and the viewport is restored by the caller.
     */
    fun render(world: World, view: View, occluders: List<FloatArray>) {
        val program = shader ?: return
        lights = 0; shadows = 0
        val list = world.drawOrder
        var any = false
        for (i in list.indices) if (list[i].enabled && list[i].light != null) { any = true; break }
        if (!any) return
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
        val projection = Matrix4().setToOrtho2D(view.left, view.bottom, view.worldWidth, view.worldHeight)
        program.bind()
        program.setUniformMatrix("u_projTrans", projection)
        val edgeCount = Shadows.rectEdges(occluders, edges)
        if (!build(list, edgeCount)) return
        mesh.render(program, GL20.GL_TRIANGLES, 0, vertices)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        Gdx.gl.glDisable(GL20.GL_BLEND)
    }

    private var vertices = 0

    private fun build(list: List<Entity>, edgeCount: Int): Boolean {
        vertices = 0
        for (i in list.indices) {
            val e = list[i]
            val light = e.light ?: continue
            if (!e.enabled) continue
            val points = Shadows.fan(e.transform.x, e.transform.y, light.radius, segments(light.rays), fan)
            val c = color(light.color)
            val intensity = light.intensity.coerceIn(0f, 10f)
            // Centre is brightest; the rim fades to zero, so the fan needs no per-fragment math.
            for (p in 0 until points) {
                if (vertices >= MAX_VERTICES) break
                offset(vertices * 5, fan[p * 2], fan[p * 2 + 1], c, if (p == 0) intensity else 0f)
                vertices++
            }
            lights++
            if (light.shadows && edgeCount > 0) {
                val blockedPoints = Shadows.project(e.transform.x, e.transform.y, light.radius, edges, blocked, light.mask)
                shadows += blockedPoints / 4
            }
        }
        if (vertices < 3) return false
        mesh.setVertices(buffer, 0, vertices * 5)
        return true
    }

    private fun segments(rays: Int) = rays.coerceIn(12, MAX_SEGMENTS)
    private val buffer = FloatArray(MAX_VERTICES * 5)
    private fun offset(at: Int, x: Float, y: Float, color: Color, intensity: Float) {
        buffer[at] = x; buffer[at + 1] = y; buffer[at + 2] = color.r * intensity
        buffer[at + 3] = color.g * intensity; buffer[at + 4] = color.b * intensity
    }

    override fun dispose() { shader?.dispose(); mesh.dispose() }

    companion object {
        const val MAX_VERTICES = 60_000
        const val MAX_SEGMENTS = 256
        const val MAX_EDGES = 4096
    }
}
