package io.first2d.verification

import io.first2d.engine.*
import io.first2d.project.Codec
import io.first2d.project.Tween
import io.first2d.runtime.Stats
import io.first2d.systems.Particles
import io.first2d.systems.Shadows
import java.io.File

/**
 * Measured budgets, not guesses. Every number here is printed from a real run of the same code the
 * game executes, so a regression shows up as a failed threshold rather than a slower game.
 * Thresholds are deliberately loose (several times the observed cost) so a slow CI machine does
 * not fail, while a change that makes a hot path allocate or go quadratic still trips.
 */
fun benchmarkChecks(sample: File) = suite("performance budgets") {
    fun measure(repeat: Int, block: () -> Unit): Double {
        repeat(2) { block() } // warm up JIT and caches
        val start = System.nanoTime()
        repeat(repeat) { block() }
        return (System.nanoTime() - start).toDouble() / repeat
    }

    // Simulation: 200 dynamic bodies and a tile floor, one fixed tick.
    val project = Codec.decode(sample.resolve("project.json").readText())
    val scene = Scene().apply {
        name = "Bench"
        val floor = add("Floor").apply {
            body = RigidBody(motion = Motion.STATIC).apply { width = 4000f; height = 64f }
        }
        floor.transform.y = -400f
        for (i in 0 until 200) {
            add("Box$i").apply {
                body = RigidBody(motion = Motion.DYNAMIC).apply { width = 24f; height = 24f }
                transform.x = (i % 20) * 40f - 400f
                transform.y = 100f + (i / 20) * 40f
            }
        }
        entities.first { it.name == "Box0" }.script = ""
    }
    val session = io.first2d.runtime.Session(Project().apply {
        scenes.clear(); scenes.add(scene); start = 0
    }, 0)
    // A world without scripted entities uses the fallback mover, which is the cheap path.
    repeat(30) { session.update(1f / 60) }
    val tick = measure(120) { session.update(1f / 60) }
    println("    simulation tick (200 bodies): %.3f ms".format(tick / 1e6))
    check(tick / 1e6 < 12.0) { "A 200-body tick must stay far under a 60 Hz frame, was %.2f ms".format(tick / 1e6) }

    // Animation sampling must be independent of clip length: binary search, no allocation.
    val clip = io.first2d.assets.Slicing.clip("Long", io.first2d.assets.Slicing.grid(64, 64, 2, 2), 12f)
    for (i in 0 until 400) Tween.key(clip, i * .05f, i.toFloat(), 0f)
    var sink = 0f
    val sampleCost = measure(20_000) { sink += Tween.sample(clip, 7.25f).x }
    println("    keyframe sample (400 keys): %.1f ns".format(sampleCost))
    check(sampleCost < 2000.0) { "Sampling 400 keys took %.0f ns".format(sampleCost) }
    check(sink > 0f)

    // Particle pool: a steady stream must be additive, not quadratic.
    val pool = Particles()
    val emitter = Emitter().apply { rate = 60f; life = 1f; burst = 4 }
    val particleCost = measure(300) {
        repeat(4) {
            pool.emit(1, 0f, 0f, emitter, 1f / 60f)
            pool.step(1f / 60) { emitter }
        }
    }
    println("    particle step (steady pool): %.1f us, live=%d".format(particleCost / 1000, pool.live))
    check(pool.live in 1..512)
    check(particleCost < 2_000_000.0) { "Particle stepping took %.0f us".format(particleCost / 1000) }

    // Lighting: visibility against 200 merged occluder rectangles.
    val rects = List(200) { i -> floatArrayOf((i % 20) * 64f, (i / 20) * -64f, 60f, 60f) }
    val edges = FloatArray(200 * 4 * 4)
    val segments = Shadows.rectEdges(rects, edges)
    val points = FloatArray(4096)
    val lightCost = measure(2_000) { Shadows.visibility(0f, 0f, 300f, edges, points) }
    println("    visibility (200 occluders): %.1f us".format(lightCost / 1000))
    check(segments == 800)
    check(lightCost < 4_000_000.0) { "Visibility for 200 occluders took %.0f us".format(lightCost / 1000) }

    // Editor-free serialization: a large document must round trip in linear time.
    val heavy = Codec.decode(sample.resolve("project.json").readText())
    val base = heavy.scenes[0]
    repeat(6) { copy ->
        val clone = Codec.read(Scene::class.java, Codec.encode(base))
        clone.name = "Copy$copy"
        heavy.scenes.add(clone)
    }
    val save = measure(10) { Codec.encode(heavy) }
    val load = measure(10) { Codec.decode(Codec.encode(heavy)) }
    println("    document load/save (%d entities): %.2f / %.2f ms".format(heavy.scenes.sumOf { it.entities.size }, load / 1e6, save / 1e6))
    check(load / 1e6 < 250.0 && save / 1e6 < 150.0) { "Document IO is too slow: load %.1f ms".format(load / 1e6) }

    // Frame statistics must not allocate per sample (they run every frame).
    val stats = Stats()
    val statsCost = measure(100_000) { stats.sample(1f / 60, 100, 4, 90, 200, 12) }
    println("    stats sample: %.1f ns".format(statsCost))
    check(statsCost < 5000.0) { "Stats sampling took %.0f ns".format(statsCost) }
}
