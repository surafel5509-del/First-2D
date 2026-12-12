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

/** Exact visibility: occluders must cut wedges out of the lit polygon, not just dim it. */
fun visibilityChecks() = suite("light visibility") {
    val out = FloatArray(4096)
    // No occluders still yields a full ring.
    val ring = io.first2d.systems.Shadows.visibility(0f, 0f, 100f, FloatArray(0), out)
    check(ring >= 32) { "A free light needs a full ring, got $ring" }
    var far = 0f
    for (i in 0 until ring) far = maxOf(far, kotlin.math.hypot(out[i * 2], out[i * 2 + 1]))
    check(abs(far - 100f) < .5f) { "Ring radius must be the light radius, got $far" }

    // A blocking wall to the right: rays that hit it stop short, the rest reach the radius.
    val wall = floatArrayOf(50f, -40f, 50f, 40f)
    val n = io.first2d.systems.Shadows.visibility(0f, 0f, 100f, wall, out)
    check(n >= 3)
    var hit = 0
    var clear = 0
    for (i in 0 until n) {
        val x = out[i * 2]; val y = out[i * 2 + 1]
        val d = kotlin.math.hypot(x, y)
        check(d <= 100.5f) { "No polygon point may exceed the radius" }
        if (d < 99f) { hit++; check(abs(x - 50f) < .2f) { "A shortened ray must land on the wall, got $x" } } else clear++
    }
    check(hit > 0 && clear > 0) { "Wall should shorten some rays and leave others free ($hit/$clear)" }

    // A fully enclosed light is bounded by the wall in every direction it can see.
    val box = floatArrayOf(-30f, -30f, 30f, -30f, 30f, -30f, 30f, 30f, 30f, 30f, -30f, 30f, -30f, 30f, -30f, -30f)
    val closed = io.first2d.systems.Shadows.visibility(0f, 0f, 100f, box, out)
    val corner = kotlin.math.hypot(30f, 30f)
    for (i in 0 until closed) {
        val x = out[i * 2]; val y = out[i * 2 + 1]
        val d = kotlin.math.hypot(x, y)
        check(d <= corner + .05f) { "Inside a box no ray may leave it, got $d" }
        // Every point must sit on the box boundary, not in the wall or short of it.
        check(abs(abs(x) - 30f) < .05f || abs(abs(y) - 30f) < .05f) { "Point $x,$y is not on the box" }
    }

    // Fan geometry stays bounded and is centred on the light.
    val fan = FloatArray((64 + 2) * 2)
    val f = io.first2d.systems.Shadows.fan(10f, 20f, 50f, 32, fan)
    check(f == 34 && fan[0] == 10f && fan[1] == 20f) { "Fan must start at the light centre" }
    // Occluder collection merges tile runs per row and ignores sensors.
    val layer = io.first2d.engine.TileLayer(columns = 8, rows = 2, size = 32).apply { solid = true }
    for (col in 2..5) layer.cells[1 * 8 + col] = 3
    val rects = ArrayList<FloatArray>()
    io.first2d.systems.Occluders.tiles(layer, 100f, 50f, rects)
    check(rects.size == 1) { "Four solid tiles in a row must merge into one rectangle, got ${rects.size}" }
    check(rects[0].contentEquals(floatArrayOf(164f, 82f, 128f, 32f))) { "Merged run is misplaced: ${rects[0].toList()}" }
    rects.clear()
    check(!io.first2d.systems.Occluders.body(io.first2d.engine.Entity().apply {
        body = io.first2d.engine.RigidBody().apply { sensor = true }
    }, rects))
    check(io.first2d.systems.Occluders.body(io.first2d.engine.Entity().apply {
        transform.y = 10f
        transform.scaleX = 2f
        body = io.first2d.engine.RigidBody().apply { width = 20f; height = 10f }
    }, rects))
    check(rects[0].contentEquals(floatArrayOf(-20f, 5f, 40f, 10f))) { "Body occluder must honour scale: ${rects[0].toList()}" }

    // rectEdges reports segments; two rectangles are eight, and the buffer stays flat-sized.
    // Four floats per segment, so two rectangles need 8 * 4 floats of room.
    val edges = FloatArray(32)
    val e = io.first2d.systems.Shadows.rectEdges(listOf(floatArrayOf(0f, 0f, 32f, 32f), floatArrayOf(40f, 0f, 8f, 8f)), edges)
    check(e == 8) { "Two rectangles must produce eight segments, got $e" }
    check(edges[0] == 0f && edges[2] == 32f && edges[1] == 0f) { "First segment must be the bottom edge" }
}

/**
 * The editor previews emitters with the same pool the game uses, so the preview must not drift from
 * the runtime: same burst count, same lifetime, same steady state, and a clear() that really empties.
 */
fun particlePreviewChecks() = suite("particle preview") {
    fun emitter() = Emitter().apply {
        burst = 8; rate = 20f; life = .5f; speed = 60f; spread = 90f; gravity = -40f
        startSize = 12f; endSize = 3f
    }
    // A burst emits exactly what it was asked for and none of it outlives its lifetime.
    val pool = io.first2d.systems.Particles(7)
    pool.burst(1, 0f, 0f, emitter())
    check(pool.live == 8) { "Burst emitted ${pool.live}, expected 8" }
    repeat(20) { pool.step(.05f) { null } }
    check(pool.live == 0) { "Particles outlived their life: ${pool.live} still alive" }

    // Steady emission converges instead of growing without bound: rate * life is the ceiling.
    val steady = io.first2d.systems.Particles(11)
    val spec = emitter().apply { burst = 0; rate = 40f; life = 1f }
    repeat(240) { steady.step(.05f) { id -> if (id == 2) spec else null }.also { steady.emit(2, 0f, 0f, spec, .05f) } }
    check(steady.live in 30..90) { "Steady state was ${steady.live}, expected about 40" }
    check(steady.live <= 4096) { "The pool grew unbounded: ${steady.live}" }

    // Removing the emitter from the scene clears the preview rather than leaving orphan particles.
    steady.clear()
    check(steady.live == 0) { "clear() left ${steady.live} particles" }
    repeat(10) { steady.step(.05f) { null } }
    check(steady.live == 0) { "A cleared pool emitted on its own" }

    // A disabled emitter emits nothing, which is what the editor checks before calling emit.
    val off = io.first2d.systems.Particles(3)
    repeat(20) { off.emit(9, 0f, 0f, spec, .05f, active = false) }
    check(off.live == 0) { "A disabled emitter produced ${off.live} particles" }

    // A zero-rate emitter is silent; a huge burst is clamped rather than allowed to allocate wildly.
    val silent = io.first2d.systems.Particles(5)
    silent.emit(4, 0f, 0f, emitter().apply { burst = 0; rate = 0f }, 1f)
    check(silent.live == 0) { "Rate zero emitted ${silent.live}" }
    val clamped = io.first2d.systems.Particles(1)
    clamped.burst(6, 0f, 0f, emitter().apply { burst = 99_999 })
    check(clamped.live == 4096) { "An outsized burst produced ${clamped.live}, expected the 4096 cap" }
}
