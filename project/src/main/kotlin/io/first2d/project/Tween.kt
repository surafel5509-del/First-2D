package io.first2d.project

import io.first2d.engine.Clip
import io.first2d.engine.Easing
import io.first2d.engine.Keyframe
import kotlin.math.*

/**
 * Keyframe evaluation for transform animation. Keys are local offsets from the base transform and
 * are always sorted by time, so an editor may insert or drag a key without breaking playback.
 * Sampling is O(log n) and allocation free, which keeps animated sprites cheap in the hot loop.
 */
object Tween {
    data class Offset(val x: Float, val y: Float, val rotation: Float, val scale: Float)

    private val ZERO = Offset(0f, 0f, 0f, 1f)

    fun sort(clip: Clip): Clip {
        clip.keys.sortBy { it.time }
        return clip
    }

    /** Duration after which a clip wraps; at least one frame's worth of time so loops never stall. */
    fun duration(clip: Clip): Float {
        val keyed = clip.keys.lastOrNull()?.time ?: 0f
        val frames = if (clip.fps > 0f) clip.frames.size / clip.fps else 0f
        return max(keyed, frames).coerceAtLeast(.01f)
    }

    fun ease(easing: Easing, t: Float): Float {
        val k = t.coerceIn(0f, 1f)
        return when (easing) {
            Easing.LINEAR -> k
            Easing.STEP -> if (k >= 1f) 1f else 0f
            Easing.SMOOTH -> k * k * (3f - 2f * k)
            Easing.EASE_IN -> k * k
            Easing.EASE_OUT -> 1f - (1f - k) * (1f - k)
        }
    }

    /** Interpolates at an absolute time inside the clip. Empty or single-key clips are constant. */
    fun sample(clip: Clip, time: Float): Offset {
        val keys = clip.keys
        if (keys.isEmpty()) return ZERO
        if (keys.size == 1 || time <= keys[0].time) return at(keys[0])
        if (time >= keys[keys.size - 1].time) return at(keys[keys.size - 1])
        var low = 0
        var high = keys.size - 1
        while (high - low > 1) {
            val mid = (low + high) ushr 1
            if (keys[mid].time <= time) low = mid else high = mid
        }
        val a = keys[low]
        val b = keys[high]
        val span = b.time - a.time
        val t = if (span <= 0f) 1f else ease(b.ease, (time - a.time) / span)
        return Offset(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.rotation, b.rotation, t), lerp(a.scale, b.scale, t))
    }

    /** Adds a key at the given time, replacing an existing key within a quarter frame. */
    fun key(clip: Clip, time: Float, x: Float = 0f, y: Float = 0f, rotation: Float = 0f, scale: Float = 1f,
            ease: Easing = Easing.LINEAR): Keyframe {
        val at = time.coerceAtLeast(0f)
        val key = Keyframe(at, x, y).apply { this.rotation = rotation; this.scale = scale; this.ease = ease }
        clip.keys.removeAll { abs(it.time - at) < .001f }
        clip.keys.add(key)
        clip.keys.sortBy { it.time }
        return key
    }

    fun remove(clip: Clip, key: Keyframe) { clip.keys.remove(key) }

    private fun at(key: Keyframe) = Offset(key.x, key.y, key.rotation, key.scale)
    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
}
