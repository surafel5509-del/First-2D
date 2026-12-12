package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.runtime.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class SurfaceTest {
    @Test fun splashDrawsAtLandscapeSizes() {
        for ((width, height) in listOf(640 to 320, 800 to 360, 1280 to 720)) {
            val surface = Raster(width, height)
            surface.splash(Box(0f, 0f, width.toFloat(), height.toFloat()))
            assertEquals(Theme.bg, surface.frame.getRGB(0, 0))
            assertNotEquals(Theme.bg, surface.frame.getRGB(width / 2, height / 2 - 29))
        }
    }
}
