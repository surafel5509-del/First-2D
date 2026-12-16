package dev.first2d.editor

import dev.first2d.engine.render.LightStamp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.assertTrue

/** ARGB of one rendered pixel of the canvas; the frame is opaque. */
internal fun Raster.argb(x: Int, y: Int) = frame.getRGB(x, y)

internal fun channel(pixel: Int, shift: Int) = pixel shr shift and 255

/**
 * Within [QUANTIZATION] steps per channel of the composite `Surface.lightOverlay` documents for a pixel of [scene]
 * colour that [light] reaches by [t] of its radius under [ambient]: `scene * (1 - darkness) * (1 - tint) + tint * color`.
 */
internal fun assertLit(scene: Int, ambient: Float, light: LightStamp?, t: Float, actual: Int, label: String) {
    val reach = light?.reach(t) ?: 0f
    val tint = light?.tint(t) ?: 0f
    val gain = (1f - (1f - ambient) * (1f - reach)) * (1f - tint)
    for (shift in intArrayOf(16, 8, 0)) {
        val expected = (channel(scene, shift) * gain + (light?.let { channel(it.color, shift) } ?: 0) * tint).roundToInt()
        val drew = channel(actual, shift)
        assertTrue(abs(expected - drew) <= QUANTIZATION, "$label channel ${shift / 8}: expected $expected, drew $drew")
    }
}

/**
 * How far a channel may sit from that exact value. The overlay is carried by 8-bit layers, on the platform and in
 * its twin alike: the darkness thinned by each light, the light's colour laid over that, the result laid over the
 * scene. Each of the three steps rounds once. Enumerating every 8-bit darkness, reach and tint shows that no
 * channel of any scene brightness lands further than two steps from the exact value, and that one step is not enough.
 */
private const val QUANTIZATION = 2
