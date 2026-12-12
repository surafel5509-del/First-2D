package dev.first2d.engine

import dev.first2d.engine.animation.*
import dev.first2d.engine.core.Box
import kotlin.test.*

class AnimationTest {
    private val image = Box(0f, 0f, 128f, 64f)
    @Test fun gridTimingAndFallback() {
        val animation = SpriteAnimation(4, 2, listOf(Clip(Motion.IDLE, listOf(1, 0), 2),
            Clip(Motion.RUN, listOf(4, 5, 6, 7), 10)), Motion.IDLE)
        assertEquals(Box(32f, 0f, 32f, 32f), animation.frame(image, 0.0))
        assertEquals(image.cell(4, 2, 0), animation.frame(image, .51, Motion.JUMP))
        assertEquals(image.cell(4, 2, 7), animation.frame(image, .35, Motion.RUN))
        assertEquals(image.cell(4, 2, 4), animation.frame(image, .41, Motion.RUN))
    }
    @Test fun rejectsOutOfBoundsOrEmptyClips() {
        assertFails { Clip(Motion.IDLE, emptyList()) }
        assertFails { Clip(Motion.RUN, listOf(0), 0) }
        assertFails { SpriteAnimation(4, 1, listOf(Clip(Motion.IDLE, listOf(4))), Motion.IDLE) }
    }
}
