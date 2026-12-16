package dev.first2d.engine

import dev.first2d.engine.animation.Ease
import dev.first2d.engine.animation.Tweens
import dev.first2d.engine.animation.Tweens.Property
import dev.first2d.engine.scene.Transform
import kotlin.test.*

class TweensTest {
    private fun Tweens.linear(target: String, property: Property, from: Float, to: Float, loops: Int = 1, yoyo: Boolean = false, delay: Float = 0f) =
        start(target, property, from, to, 1f, Ease.LINEAR, loops, yoyo, delay)!!

    @Test fun everyCurveStartsAtZeroAndEndsAtOneInsideTheUnitRange() {
        for (ease in Ease.entries) {
            assertEquals(0f, ease.apply(0f), .0001f, ease.name); assertEquals(1f, ease.apply(1f), .0001f, ease.name)
            assertEquals(0f, ease.apply(-1f), "clamped below: ${ease.name}"); assertEquals(1f, ease.apply(2f), "clamped above: ${ease.name}")
            for (step in 1..19) assertTrue(ease.apply(step / 20f).isFinite(), ease.name)
        }
        assertEquals(.25f, Ease.IN_QUAD.apply(.5f), .0001f); assertEquals(.75f, Ease.OUT_QUAD.apply(.5f), .0001f)
        assertEquals(.5f, Ease.IN_OUT_QUAD.apply(.5f), .0001f); assertEquals(.125f, Ease.IN_CUBIC.apply(.5f), .0001f)
        assertEquals(.875f, Ease.OUT_CUBIC.apply(.5f), .0001f); assertEquals(.0625f, Ease.IN_OUT_CUBIC.apply(.25f), .0001f)
        assertTrue(Ease.IN_BACK.apply(.5f) < 0f, "anticipates before it moves")
        assertTrue(Ease.OUT_BACK.apply(.7f) > 1f, "overshoots the destination")
        assertTrue(Ease.OUT_ELASTIC.apply(.2f) > 1f, "first swing past the target")
        assertTrue(Ease.OUT_ELASTIC.apply(.3f) < 1f, "then back under it")
        assertEquals(1f, Ease.OUT_BOUNCE.apply(1f / 2.75f), .001f, "lands exactly on the first impact")
        assertTrue(Ease.OUT_BOUNCE.apply(.5f) < .8f, "rebounds after the impact")
        assertEquals(Ease.OUT_ELASTIC, Ease.fromKey("out-elastic")); assertEquals(Ease.IN_BACK, Ease.fromKey(" In-Back "))
        assertNull(Ease.fromKey("in_back")); assertNull(Ease.fromKey("wobble")); assertNull(Ease.fromKey(""))
        assertEquals(Property.OPACITY, Property.fromKey(" Opacity ")); assertNull(Property.fromKey("hue"))
    }

    @Test fun delaysHoldTheStartValueAndCompletionIsReportedOnce() {
        val tweens = Tweens()
        val late = tweens.linear("lamp", Property.Y, 0f, 10f, delay = 1f)
        assertEquals(1, late.handle); assertEquals(2f, late.total)
        tweens.advance(.5f)
        assertEquals(0f, late.value, "still waiting"); assertFalse(late.done); assertTrue(late.active)
        tweens.advance(.75f)
        assertEquals(2.5f, late.value, .001f, "a quarter of the way, linear")
        assertEquals(1.25f, late.elapsed, .001f)
        tweens.advance(10f)
        assertTrue(late.done); assertEquals(10f, late.value); assertEquals(2f, late.elapsed, "time stops at the end")
        assertEquals(listOf(late), tweens.completed()); assertEquals(0, tweens.size)
        tweens.advance(1f)
        assertTrue(tweens.completed().isEmpty(), "cleared on the following advance")
    }

    @Test fun loopsRepeatAndYoyoReturnsToTheStart() {
        val tweens = Tweens()
        val pingPong = tweens.linear("door", Property.X, 0f, 10f, loops = 2, yoyo = true)
        assertEquals(2f, pingPong.total)
        tweens.advance(.5f); assertEquals(5f, tweens.value("door", Property.X)!!, .001f)
        tweens.advance(.5f); assertEquals(10f, tweens.value("door", Property.X)!!, .001f, "turned around at the far end")
        tweens.advance(.5f); assertEquals(5f, tweens.value("door", Property.X)!!, .001f, "on the way back")
        assertFalse(pingPong.done)
        tweens.advance(.5f)
        assertTrue(pingPong.done); assertTrue(pingPong.value < .001f, "a yoyo loop ends where it began")
        assertEquals(listOf(pingPong), tweens.completed())
        assertNull(tweens.tween("door", Property.X)); assertNull(tweens.value("door", Property.X))

        val repeat = Tweens()
        val triple = repeat.linear("coin", Property.ROTATION, 0f, 360f, loops = 3)
        assertEquals(3f, triple.total)
        repeat.advance(2.5f)
        assertEquals(180f, triple.value, .01f, "two turns done, half-way through the third")
        assertFalse(triple.done)
        repeat.advance(1f)
        assertTrue(repeat.completed().contains(triple)); assertEquals(360f, triple.value)
    }

    @Test fun channelsReplaceEachOtherAndCancelIndividually() {
        val tweens = Tweens()
        val first = tweens.linear("door", Property.X, 0f, 10f)
        val other = tweens.linear("door", Property.Y, 0f, 10f)
        val elsewhere = tweens.linear("gate", Property.X, 0f, 10f)
        assertEquals(3, tweens.size)
        val replacement = tweens.linear("door", Property.X, 100f, 200f)
        assertEquals(3, tweens.size, "one tween per channel")
        assertSame(replacement, tweens.tween("door", Property.X)); assertEquals(100f, replacement.from)
        assertTrue(first.handle < replacement.handle, "handles keep increasing")
        assertFalse(tweens.cancel(first.handle), "the replaced tween is already gone")
        assertTrue(tweens.cancel(replacement.handle)); assertFalse(tweens.cancel(replacement.handle))
        assertEquals(listOf(other), tweens.cancelAll("door")); assertEquals(1, tweens.size)
        assertEquals(1, tweens.cancel("gate")); assertEquals(0, tweens.cancel("gate")); assertEquals(0, tweens.size)
        tweens.advance(.5f)
        assertTrue(tweens.completed().isEmpty(), "cancelled tweens never report completion")
        tweens.linear("late", Property.SCALE, 1f, 2f); assertEquals(1, tweens.size)
        tweens.clear(); assertEquals(0, tweens.size); assertTrue(tweens.cancelAll("late").isEmpty())
    }

    @Test fun applyComposesEveryChannelAndClampsScale() {
        val tweens = Tweens()
        val origin = Transform(10f, 20f, 30f, 40f, 5f)
        tweens.linear("box", Property.X, 10f, 90f)
        tweens.linear("box", Property.Y, 20f, 180f)
        tweens.linear("box", Property.ROTATION, 5f, 85f)
        tweens.linear("box", Property.SCALE, 1f, 2f)
        tweens.linear("box", Property.OPACITY, 1f, 0f)
        assertEquals(origin, Tweens.apply(tweens, "box", origin), "nothing has elapsed yet: the same instance")
        tweens.advance(.5f)
        assertEquals(Transform(50f, 100f, 45f, 60f, 45f), Tweens.apply(tweens, "box", origin))
        assertEquals(origin, Tweens.apply(tweens, "other", origin), "other targets are untouched")
        assertEquals(.5f, tweens.value("box", Property.OPACITY)!!, .001f)
        val wide = Tweens()
        wide.linear("wide", Property.SCALE, 1f, 100f)
        wide.advance(.99f)
        val scaled = Tweens.apply(wide, "wide", Transform(0f, 0f, 10f, 4f))
        assertEquals(200f, scaled.width, .001f, "scale is capped at twenty times"); assertEquals(80f, scaled.height, .001f)
        val tiny = Tweens()
        tiny.linear("dot", Property.SCALE, 1f, .001f)
        tiny.advance(1f)
        assertEquals(10f, Tweens.apply(tiny, "dot", Transform(0f, 0f, 10f, 10f)).width, .001f, "finished tweens no longer apply")
    }

    @Test fun invalidTweensAreRefusedAndThePoolIsBounded() {
        val tweens = Tweens()
        assertNull(tweens.start("", Property.X, 0f, 1f, 1f)); assertNull(tweens.start("  ", Property.X, 0f, 1f, 1f))
        assertNull(tweens.start("a", Property.X, Float.NaN, 1f, 1f)); assertNull(tweens.start("a", Property.X, 0f, Float.POSITIVE_INFINITY, 1f))
        assertNull(tweens.start("a", Property.X, 0f, 1f, 0f)); assertNull(tweens.start("a", Property.X, 0f, 1f, -1f))
        assertNull(tweens.start("a", Property.X, 0f, 1f, Float.NaN)); assertNull(tweens.start("a", Property.X, 0f, 1f, Tweens.MAX_DURATION + 1f))
        assertNull(tweens.start("a", Property.X, 0f, 1f, 1f, loops = 0)); assertNull(tweens.start("a", Property.X, 0f, 1f, 1f, loops = Tweens.MAX_LOOPS + 1))
        assertNull(tweens.start("a", Property.X, 0f, 1f, 1f, delay = -.5f)); assertNull(tweens.start("a", Property.X, 0f, 1f, 1f, delay = Float.NaN))
        assertEquals(0, tweens.size)
        assertFailsWith<IllegalArgumentException> { tweens.advance(-1f) }
        assertFailsWith<IllegalArgumentException> { tweens.advance(Float.NaN) }
        repeat(Tweens.MAX_ACTIVE) { assertNotNull(tweens.start("target$it", Property.X, 0f, 1f, 1f)) }
        assertEquals(Tweens.MAX_ACTIVE, tweens.size)
        assertNull(tweens.start("overflow", Property.X, 0f, 1f, 1f), "the pool is full")
        assertNull(tweens.start("target3", Property.Y, 0f, 1f, 1f), "a new channel needs a free slot")
        assertNotNull(tweens.start("target3", Property.X, 5f, 6f, 1f), "replacing a channel works at capacity")
        assertEquals(Tweens.MAX_ACTIVE, tweens.size, "the pool never grows past its bound")
        assertEquals(600f, Tweens.MAX_DURATION); assertEquals(64, Tweens.MAX_ACTIVE)
    }
}
