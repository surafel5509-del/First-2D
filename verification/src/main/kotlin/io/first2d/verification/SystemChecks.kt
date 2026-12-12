package io.first2d.verification

import io.first2d.engine.*
import io.first2d.systems.Particles
import io.first2d.systems.Shadows
import kotlin.math.abs

fun systemChecks() {
    suite("particles") {
        val spec = Emitter().apply {
            burst = 20; rate = 30f; life = 1f; speed = 100f; spread = 360f; gravity = -100f
            startSize = 10f; endSize = 2f; spin = 90f
        }
        val particles = Particles(7)
        particles.burst(1, 0f, 0f, spec, 20)
        check(particles.live == 20 && particles.count(1) == 20)
        check(particles.emitted == 20)
        val before = particles.live
        particles.step(0.5f) { spec }
        check(particles.live == before) { "Particles died early" }
        check(particles.sizeOf(0) < 10f) { "Size did not interpolate" }
        // Lifetime is jittered ±25%, so step past the longest possible life.
        particles.step(0.9f) { spec }
        check(particles.live == 0) { "Expired particles were not reclaimed" }
        // Continuous emission accumulates fractional rates instead of dropping them.
        repeat(60) { particles.emit(2, 0f, 0f, spec, 1f / 60f) }
        check(particles.count(2) == 30 || abs(particles.count(2) - 30) <= 1) { "Rate emission was ${particles.count(2)}" }
        particles.emit(2, 0f, 0f, spec, 1f / 60f, active = false)
        val quiet = particles.count(2)
        particles.emit(2, 0f, 0f, spec, 1f / 60f, active = false)
        check(particles.count(2) == quiet) { "Inactive emitter still emitted" }
        particles.clear()
        check(particles.live == 0)
        // A burst larger than the initial pool grows the backing arrays.
        particles.burst(3, 0f, 0f, spec, 1200)
        check(particles.live == 1200 && particles.count(3) == 1200)
    }
    suite("shadow geometry") {
        val out = FloatArray(4096)
        val fan = Shadows.fan(0f, 0f, 100f, 24, out)
        check(fan == 26)
        check(abs(out[0]) < .001f && abs(out[2] - 100f) < .01f) { "Fan starts at the centre and closes on +X" }
        // One rectangle between a light and a wall: two edges face the light, so two quads.
        val edges = FloatArray(64)
        val count = Shadows.rectEdges(listOf(floatArrayOf(40f, -20f, 20f, 40f)), edges)
        check(count == 4)
        // A light level with the rectangle sees only its left face, so exactly one quad.
        val aligned = Shadows.project(0f, 0f, 200f, edges.copyOf(count * 4), out)
        check(aligned == 4) { "Lateral light should see one face, got $aligned" }
        // Above and to the left, both the left and bottom faces are visible.
        val above = Shadows.project(0f, 60f, 200f, edges.copyOf(count * 4), out)
        check(above == 8) { "Expected two shadow quads, got $above" }
        check(abs(out[0] - 40f) < .01f || abs(out[0] - 60f) < .01f)
        // Occluders beyond the light radius still cast to the radius limit, not to infinity.
        val far = FloatArray(64)
        Shadows.project(0f, 0f, 40f, floatArrayOf(40f, 20f, 40f, -20f), far)
        val reach = kotlin.math.hypot(far[4].toDouble(), far[5].toDouble())
        check(reach < 200.0) { "Shadow projected beyond its radius: $reach" }
        val behind = FloatArray(64)
        val none = Shadows.project(0f, 100f, 200f, floatArrayOf(-60f, 30f, -40f, 30f), behind)
        check(none == 0) { "Edge facing away from the light cast a shadow" }
        check(Shadows.reaches(0xffff, 1f) && !Shadows.reaches(0x0001, 3.2f))
    }
}

fun statsChecks() = suite("frame statistics") {
    val stats = io.first2d.runtime.Stats(window = 8)
    stats.setBudget(60)
    repeat(4) { stats.sample(1f / 120f, 5, 2, 10, 4, 3) }
    check(kotlin.math.abs(stats.fps - 120f) < .01f && stats.dropped == 0L)
    check(stats.peakSprites == 14 && stats.lastTextures == 3)
    stats.sample(0.05f, 3, 1, 2, 0, 1)
    check(stats.dropped == 1L) { "Slow frame was not counted as dropped" }
    check(stats.worstMs > 49f && stats.frameTimeMs == 50f)
    // The window is a ring: old fast frames must be replaced, so the average cannot stay at 120.
    repeat(8) { stats.sample(0.033f, 9, 4, 6, 2, 2) }
    check(stats.averageFps < 100f) { "Average FPS ignored the slow frames" }
    check(stats.peakEntities == 9)
    stats.reset()
    check(stats.dropped == 0L && stats.peakDraws == 0)
}
