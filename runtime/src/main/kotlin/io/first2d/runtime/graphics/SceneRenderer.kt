package io.first2d.runtime.graphics

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.badlogic.gdx.math.Matrix4
import com.badlogic.gdx.utils.Disposable
import io.first2d.engine.*
import io.first2d.project.Tween
import kotlin.math.abs

/** One scene pass. The caller may draw other panels before or after, but must end its batch first. */
class SceneRenderer(private val resources: Resources) : Disposable {
    /** Light and particle passes own their geometry but share the resource cache with sprites. */
    private val lights = Lights()
    private val particles = ParticleRenderer(resources)
    private val occluders = ArrayList<FloatArray>()
    private val batch = SpriteBatch(2048)
    private val projection = Matrix4()
    private val part = TextureRegion()
    private var target: FrameBuffer? = null
    private val output = TextureRegion()
    var draws = 0
        private set
    var sprites = 0
        private set
    var culled = 0
        private set
    var tiles: Int = 0
        private set
    private var animatedLayer: TileLayer? = null
    private var animatedSince = 0L

    /**
     * Draws a scene: sprites and tiles, then particles, then the light map. Occluders are the
     * solid tile layers and blocking bodies in view, so lighting follows real collision data.
     */
    fun render(world: World, view: View, pool: io.first2d.systems.Particles? = null) {
        resources.pump()
        val before = batch.totalRenderCalls
        sprites = 0; culled = 0; tiles = 0
        val post = resources.shader(world.scene.postShader)
        if (post != null) bindTarget(view) else Gdx.gl.glViewport(view.x, view.y, view.width, view.height)
        projection.setToOrtho2D(view.left, view.bottom, view.worldWidth, view.worldHeight)
        batch.projectionMatrix = projection
        batch.begin()
        batch.color = resources.color(world.scene.background)
        batch.draw(resources.white, view.left, view.bottom, view.worldWidth, view.worldHeight)
        val list = world.drawOrder
        for (i in list.indices) {
            val e = list[i]
            if (!e.enabled) continue
            e.tiles?.let { drawTiles(e, it, view); continue }
            val sprite = e.sprite
            if (sprite != null) drawSprite(e, sprite, view)
        }
        batch.end()
        if (pool != null && pool.live > 0) particles.render(pool, world, view)
        if (world.scene.entities.any { it.enabled && it.light != null }) {
            collect(world, view)
            lights.render(world, view, occluders)
        }
        if (post != null) {
            target!!.end(view.x, view.y, view.width, view.height)
            batch.shader = post
            batch.begin()
            batch.setColor(1f, 1f, 1f, 1f)
            batch.draw(output, view.left, view.bottom, view.worldWidth, view.worldHeight)
            batch.end()
            batch.shader = null
        }
        draws = batch.totalRenderCalls - before
        Gdx.gl.glViewport(0, 0, Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
    }

    private fun bindTarget(view: View) {
        if (target?.width != view.width || target?.height != view.height) {
            target?.dispose()
            target = FrameBuffer(Pixmap.Format.RGBA8888, view.width, view.height, false)
            output.setRegion(target!!.colorBufferTexture)
            output.flip(false, true)
        }
        target!!.begin()
    }

    /**
     * Tiles come from one sheet: a square grid of [TileLayer.size] cells. Only rows and
     * columns inside the view are submitted, so a large map costs the visible area only.
     */
    private fun drawTiles(e: Entity, layer: TileLayer, view: View) {
        val sheet = resources.image(layer.image)
        if (sheet === resources.white) return
        val size = layer.size
        val sheetColumns = (sheet.regionWidth / size).coerceAtLeast(1)
        val rows = (sheet.regionHeight / size).coerceAtLeast(1)
        val count = (sheetColumns * rows).coerceAtMost(1_000_000)
        val ox = e.transform.x
        val oy = e.transform.y
        val firstCol = kotlin.math.floor((view.left - ox) / size).toInt().coerceAtLeast(0)
        val lastCol = kotlin.math.ceil((view.right - ox) / size).toInt().coerceAtMost(layer.columns - 1)
        val firstRow = kotlin.math.floor((view.bottom - oy) / size).toInt().coerceAtLeast(0)
        val lastRow = kotlin.math.ceil((view.top - oy) / size).toInt().coerceAtMost(layer.rows - 1)
        if (firstCol > lastCol || firstRow > lastRow) { culled++; return }
        val animate = layer.animated > 0 && layer.count > 1
        // Animation phase comes from accumulated time so it is independent of frame pacing.
        if (animate) {
            val previous = animatedLayer
            if (previous !== layer) { animatedLayer = layer; animatedSince = com.badlogic.gdx.utils.TimeUtils.nanoTime() }
        } else animatedLayer = null
        val frame = if (animate) (((com.badlogic.gdx.utils.TimeUtils.nanoTime() - animatedSince) / 1e9f * layer.fps).toInt() % layer.count) else 0
        batch.color = resources.color("ffffffff")
        for (row in firstRow..lastRow) {
            for (col in firstCol..lastCol) {
                var id = layer.cells[row * layer.columns + col]
                if (id == 0) continue
                if (animate && id >= layer.animated) id = layer.animated + (id - layer.animated + frame) % layer.count
                val index = (id - 1) % count
                part.setRegion(sheet, (index % sheetColumns) * size, (index / sheetColumns) * size, size, size)
                batch.draw(part, ox + col * size, oy + row * size, size.toFloat(), size.toFloat())
                tiles++
            }
        }
    }

    private fun drawSprite(e: Entity, sprite: Sprite, view: View) {
        val t = e.transform
        val cx = t.x + view.centerX * (1f - sprite.parallax)
        val cy = t.y + view.centerY * (1f - sprite.parallax)
        val w = sprite.width
        val h = sprite.height
        // Keyframed clips add local offsets on top of the base transform without touching it.
        val key = e.animation?.let { animator ->
            val clip = animator.clip ?: return@let null
            if (clip.keys.isEmpty()) null else Tween.sample(clip, animator.elapsed)
        }
        val scaleX = t.scaleX * (key?.scale ?: 1f)
        val scaleY = t.scaleY * (key?.scale ?: 1f)
        val rotation = t.rotation + (key?.rotation ?: 0f)
        if (!view.visible(cx, cy, (abs(w * scaleX) + abs(h * scaleY)) * .5f)) {
            culled++
            return
        }
        val image = resources.image(sprite.image, sprite.region)
        // The runtime cursor advances frame indices; draw exactly the frame the animator selected.
        val frame = e.animation?.current()
        val region = if (frame != null && frame.fits(image.regionWidth, image.regionHeight)) {
            part.setRegion(image, frame.x, frame.y, frame.w, frame.h)
            part
        } else image
        val shader = resources.shader(if (sprite.normal.isNotEmpty()) Resources.NORMAL else sprite.shader)
        if (shader != null) {
            batch.shader = shader
            if (sprite.normal.isNotEmpty()) {
                resources.image(sprite.normal).texture.bind(1)
                Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0)
                shader.setUniformi("u_normal", 1)
            }
        }
        when (sprite.blend) {
            Blend.ADD -> batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE)
            Blend.MULTIPLY -> batch.setBlendFunction(GL20.GL_DST_COLOR, GL20.GL_ONE_MINUS_SRC_ALPHA)
            Blend.ALPHA -> Unit
        }
        batch.color = resources.color(sprite.tint)
        batch.draw(region, cx - w * .5f + (key?.x ?: 0f), cy - h * .5f + (key?.y ?: 0f),
            w * .5f, h * .5f, w, h, scaleX, scaleY, rotation)
        if (sprite.blend != Blend.ALPHA) batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        if (shader != null) batch.shader = null
        sprites++
    }

    /**
     * Solid tile runs and sensor-free bodies inside the view become shadow casters. Runs are
     * merged per row so a 60-tile floor is one rectangle, not sixty.
     */
    private fun collect(world: World, view: View) {
        occluders.clear()
        for (e in world.scene.entities) {
            if (!e.enabled) continue
            val tiles = e.tiles
            if (tiles != null && tiles.solid) {
                val size = tiles.size
                for (row in 0 until tiles.rows) {
                    var start = -1
                    for (col in 0..tiles.columns) {
                        val solid = col < tiles.columns && tiles.cells[row * tiles.columns + col] != 0
                        if (solid && start < 0) start = col
                        if (!solid && start >= 0) {
                            val x = e.transform.x + start * size
                            val y = e.transform.y + row * size
                            occluders.add(floatArrayOf(x, y, ((col - start) * size).toFloat(), size.toFloat()))
                            start = -1
                        }
                    }
                }
                continue
            }
            val body = e.body ?: continue
            if (body.sensor) continue
            val t = e.transform
            val w = body.width * abs(t.scaleX); val h = body.height * abs(t.scaleY)
            if (!view.visible(t.x, t.y, kotlin.math.max(w, h) * .71f)) continue
            occluders.add(floatArrayOf(t.x - w / 2, t.y - h / 2, w, h))
        }
    }

    override fun dispose() { target?.dispose(); batch.dispose(); lights.dispose(); particles.dispose() }
}
