package dev.first2d.engine

import dev.first2d.engine.scene.*
import kotlin.test.*

class LightingTest {
    @Test fun pointLightParametersAreFiniteAndBounded() {
        assertEquals(240f, PointLight(0f, 1f).radius)
        assertFails { PointLight(Float.NaN, 0f) }
        assertFails { PointLight(0f, 0f, radius = 2f) }
        assertFails { PointLight(0f, 0f, intensity = 2f) }
        assertFails { Scene(ambientLight = -0.1f) }
        assertFails { Scene(ambientLight = Float.NaN) }
        assertFails { Scene(lights = List(257) { PointLight(it.toFloat(), 0f) }) }
    }
}
