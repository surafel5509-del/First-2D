package dev.first2d.engine.render

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.scene.CameraSettings
import dev.first2d.engine.scene.STAGE
import kotlin.math.exp
import kotlin.math.sign
import kotlin.random.Random

/**
 * Simulation-side view controller: dead zone, look-ahead, easing, zoom and shake advance on the fixed
 * step, so recordings and replays stay deterministic. Rendering only reads [view].
 */
class CameraRig(val settings: CameraSettings, private val bounds: Box, private val follow: Boolean = true) {
    var view: Box = window(settings, bounds, follow, bounds.center)
        private set
    /** View before the last step, for render interpolation. */
    var previous: Box = view
        private set
    private var anchor = view.center
    private var focus = view.center
    private var lead = 0f
    private var level = settings.zoom
    private var zoomFrom = settings.zoom
    private var zoomTarget = settings.zoom
    private var zoomElapsed = 0f
    private var zoomDuration = 0f
    private var shakeStrength = 0f
    private var shakeRemaining = 0f
    private var shakeDuration = 0f
    private var shakeOffset = Point.ZERO
    private val noise = Random(0x5EED)

    /** Current magnification of the base window. */
    val zoom get() = level
    val shaking get() = shakeRemaining > 0f

    fun reset(target: Point) {
        level = settings.zoom; zoomFrom = level; zoomTarget = level; zoomElapsed = 0f; zoomDuration = 0f
        lead = 0f; shakeStrength = 0f; shakeRemaining = 0f; shakeOffset = Point.ZERO
        anchor = if (follow) target else bounds.center
        focus = anchor
        view = window(settings, bounds, follow, focus, level)
        previous = view
    }

    fun step(dt: Float, target: Point, facing: Int = 0) {
        previous = view
        val wanted = facing * settings.lookAhead
        lead += (wanted - lead) * approach(dt, LOOK_AHEAD_TAU)
        val dzW = minOf(settings.deadZoneWidth.toFloat(), STAGE.w / level - 96f).coerceAtLeast(0f)
        val dzH = minOf(settings.deadZoneHeight.toFloat(), STAGE.h / level - 54f).coerceAtLeast(0f)
        val dx = target.x + lead - anchor.x
        val dy = target.y - anchor.y
        if (!follow) anchor = bounds.center
        else {
            if (kotlin.math.abs(dx) > dzW / 2) anchor = Point(anchor.x + dx - sign(dx) * dzW / 2, anchor.y)
            if (kotlin.math.abs(dy) > dzH / 2) anchor = Point(anchor.x, anchor.y + dy - sign(dy) * dzH / 2)
        }
        val k = approach(dt, settings.smoothing * settings.smoothing * .8f)
        focus += (anchor - focus) * k
        if (zoomDuration > 0f) {
            zoomElapsed = minOf(zoomElapsed + dt, zoomDuration)
            val t = zoomElapsed / zoomDuration
            level = zoomFrom + (zoomTarget - zoomFrom) * (1f - exp(-6f * t))
            // Land exactly on the target at the nominal duration despite accumulated rounding.
            if (t >= 1f - 1e-4f) { level = zoomTarget; zoomDuration = 0f }
        }
        if (shakeRemaining > 0f) {
            shakeRemaining -= dt
            // Accumulated rounding must not stretch a shake past its nominal duration.
            if (shakeRemaining < 1e-4f) shakeRemaining = 0f
            val amplitude = shakeStrength * (shakeRemaining / shakeDuration)
            shakeOffset = Point((noise.nextFloat() * 2f - 1f) * amplitude, (noise.nextFloat() * 2f - 1f) * amplitude)
        } else shakeOffset = Point.ZERO
        view = window(settings, bounds, follow, focus + shakeOffset, level)
    }

    /** Offset the view by up to [strength] units for [seconds] of simulation time. */
    fun shake(strength: Float, seconds: Float) {
        if (!strength.isFinite() || !seconds.isFinite() || strength <= 0f || seconds <= 0f) return
        shakeStrength = minOf(strength, 240f)
        shakeDuration = minOf(seconds, 4f)
        shakeRemaining = shakeDuration
    }

    /** Ease the magnification towards [target] over [seconds]. Clamps to the authoring range. */
    fun zoomTo(target: Float, seconds: Float) {
        if (!target.isFinite() || !seconds.isFinite()) return
        zoomFrom = level
        zoomTarget = target.coerceIn(.5f, 3f)
        zoomElapsed = 0f
        zoomDuration = seconds.coerceIn(0f, 8f)
        if (zoomDuration == 0f) level = zoomTarget
    }

    private fun approach(dt: Float, tau: Float) = if (tau <= 0f) 1f else 1f - exp(-dt / tau)

    companion object {
        private const val LOOK_AHEAD_TAU = .2f

        /**
         * The window a scene shows for its [centre]. A fixed camera frames the whole world unless an
         * option (such as zoom) asks for a tighter view; a tracking camera reveals at most one stage.
         */
        fun window(settings: CameraSettings, bounds: Box, follow: Boolean, centre: Point, level: Float = settings.zoom): Box {
            // Exactly the original single window while no option and no runtime zoom is in play.
            if (level == 1f) {
                if (!follow && !settings.isEnabled) return bounds
                if (!settings.isEnabled) return STAGE.copy(
                    x = (centre.x - STAGE.cx).coerceIn(bounds.x, (bounds.right - STAGE.w).coerceAtLeast(bounds.x)),
                    y = (centre.y - STAGE.cy).coerceIn(bounds.y, (bounds.bottom - STAGE.h).coerceAtLeast(bounds.y)))
            }
            val w = (STAGE.w / level).coerceAtMost(bounds.w)
            val h = (STAGE.h / level).coerceAtMost(bounds.h)
            val x = if (w >= bounds.w) bounds.x else (centre.x - w / 2).coerceIn(bounds.x, bounds.right - w)
            val y = if (h >= bounds.h) bounds.y else (centre.y - h / 2).coerceIn(bounds.y, bounds.bottom - h)
            return Box(x, y, w, h)
        }

        /** First window a scene shows, for the editor's start-of-play gizmo. */
        fun initial(settings: CameraSettings, bounds: Box, follow: Boolean, target: Point): Box =
            window(settings, bounds, follow, if (follow) target else bounds.center)
    }
}

/** Whether any camera option departs from the original single-window behaviour. */
val CameraSettings.isEnabled get() = deadZoneWidth > 0 || deadZoneHeight > 0 || lookAhead > 0 || smoothing > 0f || zoom != 1f
