package com.first2d.editor.ui.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import com.first2d.core.model.AssetInfo
import com.first2d.core.model.GameObject
import com.first2d.core.model.Scene
import com.first2d.core.model.Vec2
import com.first2d.core.model.animator
import com.first2d.core.model.checkpoint
import com.first2d.core.model.collectible
import com.first2d.core.model.goal
import com.first2d.core.play.PlaySession
import com.first2d.core.play.PlayerInput
import com.first2d.editor.state.Tool
import com.first2d.renderer.AssetTextureProvider
import com.first2d.renderer.ScenePainter
import com.first2d.renderer.WorldView
import com.first2d.renderer.art.AssetImageCache
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Everything the viewport needs to paint one frame. The Compose screen builds a
 * new snapshot whenever scene state changes; the view itself never touches the
 * state holder, which keeps rendering logic testable and the Compose state
 * immutable from the view's perspective.
 */
data class ViewportSnapshot(
    val scene: Scene?,
    val assets: List<AssetInfo>,
    val selectionId: String?,
    val showGrid: Boolean,
    val gridSize: Int,
    val showColliders: Boolean,
    val tool: Tool,
    val playing: Boolean,
    /** Extra selected objects for multi-select outlines. */
    val extraSelectionIds: List<String> = emptyList(),
    /** Show the baked 2D lighting pass in the editor preview. */
    val showLighting: Boolean = false,
    /** Tile brush cell size (world units) for the drag preview. */
    val tileCellSize: Float = 64f,
    /** True when the brush erases instead of painting. */
    val tileErase: Boolean = false,
)

/** Gesture callbacks the viewport reports back to the editor state. */
interface ViewportCallbacks {
    fun onSelect(objectId: String?)
    /** Tap with the multi-select tool: add/remove one object. */
    fun onToggleSelect(objectId: String) = onSelect(objectId)
    /** Drags every selected object by a world delta. */
    fun onMoveSelection(dxWorld: Float, dyWorld: Float, start: Boolean, end: Boolean) =
        onMoveObject(selectedAnchorId, dxWorld, dyWorld, start, end)
    /** Tile brush finished a drag: paint the rectangle with [cellSize] cells. */
    fun onPaintTiles(bounds: com.first2d.core.model.Rect2, cellSize: Float, erase: Boolean) = Unit
    /** Anchor object for group drags (the object under the finger). */
    var selectedAnchorId: String
        get() = ""
        set(_) {}
    fun onMoveObject(objectId: String, dxWorld: Float, dyWorld: Float, start: Boolean, end: Boolean)
    fun onCameraChanged(camera: Vec2, zoom: Float)
    fun onTapEmpty(world: Vec2)
    fun onViewportResized(width: Float, height: Float)
    fun onPlayFrame(deltaSeconds: Float, input: PlayerInput)
    fun onPlayFinished()
    fun onZoomChanged(zoom: Float)
}

/**
 * The custom-rendered scene viewport.
 *
 * Why a `View` instead of a Compose Canvas: the editor needs pixel-perfect
 * multi-touch gestures (one finger drags objects, two fingers pinch-zoom around
 * the fingers), a redraw path that doesn't recompose the whole editor, and a
 * frame loop for Play mode that must not be tied to Compose. This is also the
 * surface a future OpenGL ES renderer will plug into.
 *
 * Rendering is delegated to [ScenePainter]; this class owns only camera input,
 * editing gestures and the play clock.
 */
@SuppressLint("ViewConstructor")
class SceneViewportView(
    context: Context,
    private val callbacks: ViewportCallbacks,
    private val locateAssetFile: (AssetInfo) -> File?,
) : View(context) {

    private val imageCache = AssetImageCache()

    /**
     * The painter is rebuilt when the project's asset list changes (import or
     * delete). Asset metadata changes are rare, so rebuilding is cheaper than
     * threading mutable maps through the render path.
     */
    private var painter = ScenePainter(AssetTextureProvider(emptyMap(), imageCache, locateAssetFile))

    var snapshot: ViewportSnapshot = ViewportSnapshot(null, emptyList(), null, true, 64, false, Tool.Select, false)
        set(value) {
            val assetsChanged = field.assets != value.assets
            field = value
            if (assetsChanged) {
                painter = ScenePainter(
                    AssetTextureProvider(value.assets.associateBy { it.id }, imageCache, locateAssetFile),
                )
            }
            invalidate()
        }

    /** The play session, when Play mode is active. Owned by [EditorState]. */
    var playSession: PlaySession? = null
        set(value) {
            field = value
            playDesignWidth = value?.let { 1920f } ?: playDesignWidth
            playDesignHeight = value?.let { 1080f } ?: playDesignHeight
            if (value != null) startPlayClock() else stopPlayClock()
            invalidate()
        }

    /** Design resolution the play session was created for (scaling reference). */
    private var playDesignWidth = 1920f
    private var playDesignHeight = 1080f

    /** Supplies the current input each play frame (D-pad state and jump edge). */
    var inputProvider: () -> PlayerInput = { PlayerInput.NONE }

    /** Temporary debug overlay from the play HUD. */
    var playDebug: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val view = WorldView(Vec2.ZERO, 0.5f, 1f, 1f)

    // Camera / gesture state.
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var draggingObjectId: String? = null
    private var draggedDistance = 0f
    private var isPinching = false
    private var pinchStartDistance = 0f
    private var pinchStartZoom = 1f
    private var pinchFocus = Vec2.ZERO
    private var panningCamera = false
    private var downWorld = Vec2.ZERO
    private var brushStart: Vec2? = null
    private var brushCurrent: Vec2? = null

    // Play clock.
    private var playClockRunning = false
    private var lastFrameNanos = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!playClockRunning) return
            val session = playSession
            if (session == null) {
                playClockRunning = false
                return
            }
            val dt = if (lastFrameNanos == 0L) 1f / 60f else (frameTimeNanos - lastFrameNanos) / 1_000_000_000f
            lastFrameNanos = frameTimeNanos
            callbacks.onPlayFrame(dt.coerceAtMost(0.05f), inputProvider())
            if (session.isFinished) callbacks.onPlayFinished()
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun startPlayClock() {
        if (playClockRunning) return
        playClockRunning = true
        lastFrameNanos = 0L
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopPlayClock() {
        playClockRunning = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
    }

    override fun onDetachedFromWindow() {
        stopPlayClock()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) callbacks.onViewportResized(w.toFloat(), h.toFloat())
    }

    // ------------------------------------------------------------------
    // Drawing
    // ------------------------------------------------------------------

    override fun onDraw(canvas: Canvas) {
        val snap = snapshot
        val session = playSession
        if (session != null) {
            drawPlay(canvas, session)
            return
        }
        val scene = snap.scene ?: run {
            canvas.drawColor(0xFF0E1116.toInt())
            return
        }
        view.viewportWidth = width.toFloat()
        view.viewportHeight = height.toFloat()
        view.camera = currentCamera
        view.zoom = currentZoom

        painter.drawBackground(canvas, view, scene)
        if (snap.showGrid) painter.drawGrid(canvas, view, snap.gridSize.toFloat())
        painter.drawWorldBounds(canvas, view, scene)

        for (obj in scene.objects.filter { it.visible }.sortedWith(compareBy({ it.layer }, { it.id }))) {
            painter.drawObject(
                canvas, view, obj,
                animationFrame = obj.animator()?.frameAt(editorClock) ?: 0,
            )
        }

        if (snap.showLighting) {
            painter.drawLighting(canvas, view, sceneLights(scene, editorClock))
        }

        if (snap.showColliders) {
            painter.drawColliders(canvas, view, scene.objects.map { it to it.transform.position })
        }

        snap.selectionId?.let { id -> scene.objectById(id)?.let { painter.drawSelection(canvas, view, it) } }
        for (id in snap.extraSelectionIds) {
            scene.objectById(id)?.let { painter.drawSelection(canvas, view, it) }
        }

        val bStart = brushStart
        val bCurrent = brushCurrent
        if (bStart != null && bCurrent != null) {
            drawTileBrushPreview(canvas, view, bStart, bCurrent, snap.tileCellSize, snap.tileErase)
        }
    }

    /** Cell grid preview for the tile brush, drawn under the finger drag. */
    private fun drawTileBrushPreview(
        canvas: Canvas,
        view: WorldView,
        start: Vec2,
        end: Vec2,
        cellSize: Float,
        erase: Boolean,
    ) {
        val cell = cellSize.coerceAtLeast(8f)
        val left = min(start.x, end.x)
        val top = min(start.y, end.y)
        val right = max(start.x, end.x)
        val bottom = max(start.y, end.y)
        val cellPx = view.worldLengthToScreen(cell).coerceAtLeast(3f)
        val tl = view.worldToScreen(Vec2(left, top))
        val br = view.worldToScreen(Vec2(right, bottom))
        val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = if (erase) android.graphics.Color.argb(70, 255, 110, 110)
            else android.graphics.Color.argb(70, 120, 200, 255)
        }
        val grid = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(150, 200, 230, 255)
            strokeWidth = 1f
        }
        canvas.drawRect(tl.x, tl.y, br.x, br.y, fill)
        var x = tl.x
        while (x <= br.x + 0.5f) {
            canvas.drawLine(x, tl.y, x, br.y, grid)
            x += cellPx
        }
        var y = tl.y
        while (y <= br.y + 0.5f) {
            canvas.drawLine(tl.x, y, br.x, y, grid)
            y += cellPx
        }
    }

    /** Seconds since an arbitrary epoch; drives the editor's animation preview. */
    private val editorClock: Float get() = ((System.nanoTime() / 1_000_000L) % 1_000_000L) / 1000f

    /**
     * A scene's light sources for the lighting pass. Goals and checkpoints act
     * as authored lamps; coins twinkle. Keeping this in one place means play
     * mode and the editor preview show the same lighting.
     */
    private fun sceneLights(scene: Scene, time: Float): List<com.first2d.renderer.Light> {
        val lights = ArrayList<com.first2d.renderer.Light>()
        for (obj in scene.objects) {
            if (!obj.visible) continue
            when {
                obj.goal() != null -> lights += com.first2d.renderer.Light(obj.transform.position, 430f, 1f)
                obj.checkpoint() != null -> lights += com.first2d.renderer.Light(obj.transform.position, 340f, 0.85f)
                obj.collectible() != null -> {
                    val pulse = 0.7f + 0.2f * kotlin.math.sin(time * 2.4f)
                    lights += com.first2d.renderer.Light(obj.transform.position, 150f, pulse)
                }
            }
        }
        return lights
    }

    private fun drawPlay(canvas: Canvas, session: PlaySession) {
        val world = session.world
        view.viewportWidth = width.toFloat()
        view.viewportHeight = height.toFloat()
        view.camera = world.camera
        // Cover the screen so the design-resolution camera clamp stays inside the
        // world bounds (a letterboxed fit would reveal area outside the level).
        view.zoom = max(width / playDesignWidth, height / playDesignHeight).coerceAtLeast(0.05f)
        painter.drawBackground(canvas, view, world.initialScene)

        for (rt in world.drawOrder()) {
            val obj = rt.definition
            // Parallax backgrounds shift slower than the camera.
            val sprite = obj.components.filterIsInstance<com.first2d.core.model.Component.SpriteRenderer>().firstOrNull()
            val parallax = sprite?.parallax ?: 1f
            val renderPos = rt.renderPosition()
            val position = if (parallax != 1f) {
                // Position relative to the camera scaled by parallax.
                Vec2(
                    view.camera.x + (renderPos.x - view.camera.x) * parallax,
                    view.camera.y + (renderPos.y - view.camera.y) * parallax,
                )
            } else {
                renderPos
            }
            painter.drawObject(
                canvas, view, obj,
                position = position,
                scale = rt.renderScale(),
                animationFrame = rt.animationFrame(),
            )
        }

        if (world.particles.isNotEmpty()) painter.drawParticles(canvas, view, world.particles)
        if (world.initialScene.camera.let { true }) {
            // Lighting is part of the game's look in play mode.
            painter.drawLighting(canvas, view, sceneLights(world.scene, world.elapsedSeconds), ambient = 0.42f)
        }

        if (playDebug) {
            painter.drawColliders(canvas, view, world.objects.map { it.definition to it.position })
        }
    }

    // Camera/zoom are owned by the screen (so the toolbar and inspector can
    // change them); the view only reads them.
    var currentCamera: Vec2 = Vec2.ZERO
    var currentZoom: Float = 0.5f

    fun syncCamera(camera: Vec2, zoom: Float) {
        currentCamera = camera
        currentZoom = zoom
        invalidate()
    }

    // ------------------------------------------------------------------
    // Touch handling
    // ------------------------------------------------------------------

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (playSession != null) return false // play uses the on-screen controls
        val scene = snapshot.scene ?: return false
        view.viewportWidth = width.toFloat()
        view.viewportHeight = height.toFloat()
        view.camera = currentCamera
        view.zoom = currentZoom

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastTouchX = event.x
                lastTouchY = event.y
                downWorld = view.screenToWorld(Vec2(event.x, event.y))
                draggedDistance = 0f
                panningCamera = false
                isPinching = false
                if (snapshot.tool == Tool.Tile) {
                    brushStart = downWorld
                    brushCurrent = downWorld
                    invalidate()
                } else if (snapshot.tool == Tool.Select || snapshot.tool == Tool.Multi) {
                    val hit = hitTest(scene, downWorld)
                    if (snapshot.tool == Tool.Multi) {
                        if (hit != null) callbacks.onToggleSelect(hit.id) else callbacks.onSelect(null)
                    } else {
                        if (hit != null && hit.id !in snapshot.extraSelectionIds && hit.id != snapshot.selectionId) {
                            callbacks.onSelect(hit.id)
                        }
                        if (hit != null && !hit.locked) {
                            draggingObjectId = hit.id
                            val group = snapshot.extraSelectionIds.isNotEmpty()
                            if (group) {
                                callbacks.onMoveSelection(0f, 0f, start = true, end = false)
                            } else {
                                callbacks.onMoveObject(hit.id, 0f, 0f, start = true, end = false)
                            }
                        } else if (hit == null) {
                            callbacks.onSelect(null)
                        }
                    }
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                isPinching = true
                draggingObjectId = null
                pinchStartDistance = pointerDistance(event)
                pinchStartZoom = currentZoom
                pinchFocus = Vec2(event.x, event.y)
                lastTouchX = event.x
                lastTouchY = event.y
            }

            MotionEvent.ACTION_MOVE -> {
                if (snapshot.tool == Tool.Tile && brushStart != null && !isPinching) {
                    brushCurrent = view.screenToWorld(Vec2(event.x, event.y))
                    invalidate()
                } else if (isPinching && event.pointerCount >= 2) {
                    val distance = pointerDistance(event)
                    if (pinchStartDistance > 1f) {
                        val factor = distance / pinchStartDistance
                        val nextZoom = (pinchStartZoom * factor).coerceIn(0.08f, 6f)
                        // Zoom around the current finger focus for a natural feel.
                        view.zoom = currentZoom
                        view.camera = currentCamera
                        view.zoomAround(Vec2(event.x, event.y), nextZoom / currentZoom)
                        currentZoom = view.zoom
                        currentCamera = view.camera
                        callbacks.onCameraChanged(currentCamera, currentZoom)
                    }
                    lastTouchX = event.x
                    lastTouchY = event.y
                } else if (draggingObjectId != null) {
                    val dxScreen = event.x - lastTouchX
                    val dyScreen = event.y - lastTouchY
                    draggedDistance += abs(dxScreen) + abs(dyScreen)
                    if (draggedDistance > 4f) {
                        val snapping = snapshot.showGrid
                        var dx = dxScreen / currentZoom
                        var dy = dyScreen / currentZoom
                        val obj = scene.objectById(draggingObjectId!!)
                        if (snapping && obj != null) {
                            // Snap the object's resulting position to the grid.
                            val target = Vec2(obj.transform.x + dx, obj.transform.y + dy)
                            val snapped = Vec2(
                                Math.round(target.x / snapshot.gridSize) * snapshot.gridSize.toFloat(),
                                Math.round(target.y / snapshot.gridSize) * snapshot.gridSize.toFloat(),
                            )
                            dx = snapped.x - obj.transform.x
                            dy = snapped.y - obj.transform.y
                        }
                        if (dx != 0f || dy != 0f) {
                            if (snapshot.extraSelectionIds.isNotEmpty()) {
                                callbacks.onMoveSelection(dx, dy, start = false, end = false)
                            } else {
                                callbacks.onMoveObject(draggingObjectId!!, dx, dy, start = false, end = false)
                            }
                        }
                        lastTouchX = event.x
                        lastTouchY = event.y
                    }
                } else {
                    val dxScreen = event.x - lastTouchX
                    val dyScreen = event.y - lastTouchY
                    draggedDistance += abs(dxScreen) + abs(dyScreen)
                    if (snapshot.tool == Tool.Pan || snapshot.tool == Tool.Select || draggedDistance > 4f) {
                        currentCamera = Vec2(
                            currentCamera.x - dxScreen / currentZoom,
                            currentCamera.y - dyScreen / currentZoom,
                        )
                        lastTouchX = event.x
                        lastTouchY = event.y
                        callbacks.onCameraChanged(currentCamera, currentZoom)
                        invalidate()
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                isPinching = event.pointerCount > 2
            }

            MotionEvent.ACTION_UP -> {
                if (snapshot.tool == Tool.Tile && brushStart != null) {
                    val start = brushStart!!
                    val end = view.screenToWorld(Vec2(event.x, event.y))
                    val rect = com.first2d.core.model.Rect2(
                        min(start.x, end.x), min(start.y, end.y),
                        abs(end.x - start.x).coerceAtLeast(8f), abs(end.y - start.y).coerceAtLeast(8f),
                    )
                    callbacks.onPaintTiles(rect, snapshot.tileCellSize, snapshot.tileErase)
                    brushStart = null
                    brushCurrent = null
                    invalidate()
                } else if (draggingObjectId != null) {
                    if (snapshot.extraSelectionIds.isNotEmpty()) {
                        callbacks.onMoveSelection(0f, 0f, start = false, end = true)
                    } else {
                        callbacks.onMoveObject(draggingObjectId!!, 0f, 0f, start = false, end = true)
                    }
                    draggingObjectId = null
                } else if (draggedDistance < 12f && snapshot.tool != Tool.Pan) {
                    val world = view.screenToWorld(Vec2(event.x, event.y))
                    if (snapshot.tool == Tool.Add) {
                        callbacks.onTapEmpty(world)
                    } else {
                        val hit = hitTest(scene, world)
                        callbacks.onSelect(hit?.id)
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                if (brushStart != null) {
                    brushStart = null
                    brushCurrent = null
                    invalidate()
                }
                if (draggingObjectId != null) {
                    if (snapshot.extraSelectionIds.isNotEmpty()) {
                        callbacks.onMoveSelection(0f, 0f, start = false, end = true)
                    } else {
                        callbacks.onMoveObject(draggingObjectId!!, 0f, 0f, start = false, end = true)
                    }
                    draggingObjectId = null
                }
            }
        }
        return true
    }

    private fun pointerDistance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        return hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0))
    }

    private fun hitTest(scene: Scene, world: Vec2): GameObject? = scene.objects
        .filter { it.visible && !it.locked }
        .sortedWith(compareByDescending<GameObject> { it.layer })
        .firstOrNull { it.transform.containsWorld(world, padding = 4f / currentZoom) }

    /** Centers the camera on a world point at a comfortable editing zoom. */
    fun focusOn(world: Vec2, zoom: Float? = null) {
        currentCamera = world
        if (zoom != null) currentZoom = zoom
        callbacks.onCameraChanged(currentCamera, currentZoom)
        invalidate()
    }

    /** A screenshot of the viewport, used by "set as project thumbnail" later. */
    fun snapshotBitmap(): android.graphics.Bitmap? {
        if (width <= 0 || height <= 0) return null
        val bitmap = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap))
        return bitmap
    }
}
