package dev.first2d.platform

import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowInsets
import dev.first2d.runtime.CanvasScreen

internal class CanvasView(context: Context, private val screen: CanvasScreen) : View(context), Choreographer.FrameCallback {
    private var waitingForFrame = false
    private val surface = AndroidSurface(context)
    private val accessibility = CanvasAccessibility(this, screen)
    private val density get() = resources.displayMetrics.density

    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector) = applyZoom(detector, 1f)
        override fun onScale(detector: ScaleGestureDetector) = applyZoom(detector, detector.scaleFactor)
        private fun applyZoom(d: ScaleGestureDetector, factor: Float) =
            screen.zoom((d.focusX - paddingLeft) / density, (d.focusY - paddingTop) / density, factor)
    })

    init {
        isFocusableInTouchMode = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        requestFocus()
    }

    override fun getAccessibilityNodeProvider() = accessibility

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (Build.VERSION.SDK_INT >= 28) {
            val cutout = insets.displayCutout
            setPadding(cutout?.safeInsetLeft ?: 0, cutout?.safeInsetTop ?: 0,
                cutout?.safeInsetRight ?: 0, cutout?.safeInsetBottom ?: 0)
        }
        return insets
    }

    override fun onDraw(canvas: Canvas) {
        canvas.save()
        canvas.translate(paddingLeft.toFloat(), paddingTop.toFloat())
        canvas.scale(density, density)
        surface.canvas = canvas
        screen.render(surface, (width - paddingLeft - paddingRight) / density,
            (height - paddingTop - paddingBottom) / density)
        canvas.restore()
        if (screen.running && !waitingForFrame) {
            waitingForFrame = true
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        waitingForFrame = false
        if (!screen.running) return
        screen.frame(frameTimeNanos)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(this)
        waitingForFrame = false
        super.onDetachedFromWindow()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> "left"
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> "right"
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> "up"
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> "down"
            KeyEvent.KEYCODE_SPACE -> "jump"
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> "fire"
            KeyEvent.KEYCODE_P -> "pause"
            KeyEvent.KEYCODE_R -> "restart"
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.repeatCount == 0 && screen.key(key, event.action == KeyEvent.ACTION_DOWN)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        pinch.onTouchEvent(event)
        if (pinch.isInProgress) return true
        fun send(index: Int, eventHandler: (Int, Float, Float) -> Unit) = eventHandler(event.getPointerId(index),
            (event.getX(index) - paddingLeft) / density, (event.getY(index) - paddingTop) / density)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> send(event.actionIndex, screen::down)
            MotionEvent.ACTION_MOVE -> for (i in 0 until event.pointerCount) send(i, screen::move)
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> send(event.actionIndex, screen::up)
            MotionEvent.ACTION_CANCEL -> screen.cancel()
        }
        return true
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val x = (event.x - paddingLeft) / density
        val y = (event.y - paddingTop) / density
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_MOVE -> screen.hover(x, y)
            MotionEvent.ACTION_HOVER_EXIT -> screen.hover(-1f, -1f)
            MotionEvent.ACTION_SCROLL -> screen.wheel(x, y, -event.getAxisValue(MotionEvent.AXIS_VSCROLL) * 45f)
            else -> return super.onGenericMotionEvent(event)
        }
        return true
    }
}
