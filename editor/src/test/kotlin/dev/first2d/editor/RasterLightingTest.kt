package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.render.LightStamp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.test.*

/** The software twin of the platform's lighting pass, checked pixel by pixel against the composite it documents. */
class RasterLightingTest {
    private val room = 0xff243652.toInt()
    private val orange = 0xffff8000.toInt()
    private val all = Box(0f, 0f, 64f, 64f)

    private fun room(): Raster = Raster(64, 64).also { it.rect(all, room) }

    /** How far the centre of pixel [x], [y] lies from a light at the centre of the raster, as a share of [radius]. */
    private fun t(x: Int, y: Int, radius: Float) = hypot(x + .5f - 32f, y + .5f - 32f) / radius

    @Test fun ambientDarkensExactlyTheAreaToItsShare() {
        val s = room()
        s.lightOverlay(Box(8f, 8f, 32f, 32f), .5f, emptyList())
        for ((x, y) in listOf(8 to 8, 39 to 39, 8 to 39, 39 to 8, 24 to 23)) assertLit(room, .5f, null, 0f, s.argb(x, y), "($x, $y)")
        for ((x, y) in listOf(7 to 23, 40 to 23, 23 to 7, 23 to 40, 0 to 0, 63 to 63)) assertEquals(room, s.argb(x, y), "($x, $y) lies outside the area")
    }

    @Test fun aLightThinsTheDarknessAndLaysItsColourOverTheScene() {
        val s = room()
        val light = LightStamp(Point(32f, 32f), 20f, orange, .8f)
        s.lightOverlay(all, .5f, listOf(light))
        for (x in intArrayOf(32, 29, 24, 19, 14)) assertLit(room, .5f, light, t(x, 32, 20f), s.argb(x, 32), "row pixel $x")
        // Past the reach there is nothing but the darkness, exactly as with no light at all.
        for ((x, y) in listOf(11 to 32, 0 to 0, 63 to 63)) assertLit(room, .5f, null, 0f, s.argb(x, y), "($x, $y)")
        // It brightens steadily towards the centre, and the room turns from blue to warm where the colour takes over.
        for (x in 13 until 31) assertTrue(channel(s.argb(x + 1, 32), 16) > channel(s.argb(x, 32), 16), "red does not rise from $x to ${x + 1}")
        assertTrue(channel(s.argb(63, 63), 0) > channel(s.argb(63, 63), 16) + 15, "the room stays blue away from the light")
        assertTrue(channel(s.argb(32, 32), 16) > channel(s.argb(32, 32), 0) + 30, "and is warm at the light")
    }

    @Test fun aLightAlwaysLeavesMostOfTheSceneItsOwnColour() {
        val light = LightStamp(Point(32f, 32f), 20f, 0xffffe6b0.toInt(), 1f)
        fun centre(scene: Int) = Raster(64, 64).also { it.rect(all, scene) }.apply { lightOverlay(all, 0f, listOf(light)) }.argb(32, 32)
        val black = centre(0xff000000.toInt())
        val white = centre(0xffffffff.toInt())
        // Black shows only the light's colour at its tint strength; white keeps (1 - TINT) of itself beneath the same colour.
        assertLit(0xff000000.toInt(), 0f, light, t(32, 32, 20f), black, "black under the light")
        assertLit(0xffffffff.toInt(), 0f, light, t(32, 32, 20f), white, "white under the light")
        val kept = (255 * (1f - LightStamp.TINT)).roundToInt()
        for (shift in intArrayOf(16, 8, 0)) assertTrue(channel(white, shift) - channel(black, shift) >= kept - 2, "channel ${shift / 8} keeps less than $kept")
    }

    @Test fun shadowsKeepTheDarkness() {
        val s = room()
        val wedge = listOf(Point(44f, 24f), Point(60f, 28f), Point(60f, 36f), Point(44f, 40f))
        val light = LightStamp(Point(32f, 32f), 28f, orange, 1f, listOf(wedge))
        s.lightOverlay(all, .25f, listOf(light))
        // Inside the wedge, well within the reach, the room is as dark as if there were no light.
        assertLit(room, .25f, null, 0f, s.argb(52, 32), "in shadow")
        // Its mirror image on the far side of the light is lit.
        assertLit(room, .25f, light, t(12, 32, 28f), s.argb(12, 32), "lit")
        assertTrue(channel(s.argb(12, 32), 16) > channel(s.argb(52, 32), 16) + 20, "the lit side is not brighter than the shadow")
    }

    @Test fun theClipLimitsThePassInDevicePixels() {
        val s = room()
        s.save(); s.scale(2f)
        // The clip is given in logical units like the area: device x 32..64 only, with rounded corners.
        s.clip(Box(16f, 0f, 16f, 32f), 6f)
        s.lightOverlay(Box(0f, 0f, 32f, 32f), .5f, emptyList())
        s.restore()
        assertEquals(room, s.argb(31, 32), "left of the clip")
        assertLit(room, .5f, null, 0f, s.argb(32, 32), "first clipped column"); assertLit(room, .5f, null, 0f, s.argb(63, 32), "last clipped column")
        assertEquals(room, s.argb(32, 0), "rounded-off corner"); assertLit(room, .5f, null, 0f, s.argb(40, 1), "inside the top edge")
    }

    @Test fun theClipLimitsATintAsWell() {
        val s = room()
        s.save(); s.scale(2f)
        s.clip(Box(16f, 0f, 16f, 32f))
        val light = LightStamp(Point(16f, 16f), 8f, orange, 1f)
        s.lightOverlay(Box(0f, 0f, 32f, 32f), 1f, listOf(light))
        s.restore()
        assertEquals(room, s.argb(31, 32), "the light reaches here, but the pass is clipped away")
        fun t(x: Int, y: Int) = hypot((x + .5f) / 2f - 16f, (y + .5f) / 2f - 16f) / 8f
        for ((x, y) in listOf(32 to 32, 33 to 30, 40 to 32)) assertLit(room, 1f, light, t(x, y), s.argb(x, y), "($x, $y)")
        assertEquals(room, s.argb(60, 60), "beyond the reach")
    }
}
