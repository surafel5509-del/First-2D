package io.first2d.verification

import io.first2d.engine.*

fun main(args: Array<String>) {
    // The Android workflow passes --ci: suites that only assert against the desktop JVM are skipped
    // there, because their subject is the build host rather than the engine.
    val ci = args.contains("--ci")
    if (!ci) exportChecks(sampleRoot())
    projectChecks()
    renderingChecks()
    documentChecks()
    extensionChecks()
    gameChecks()
    stagingContractChecks(sampleRoot())
    ciStageChecks(sampleRoot())
    androidResourceChecks(sampleRoot().parentFile.parentFile)
    androidStartupChecks(sampleRoot().parentFile.parentFile)
    particleProChecks()
    commandPaletteChecks()
    scriptIntelligenceChecks()
    effectsLibraryChecks()
    undoBudgetChecks()
    particlePreviewChecks()
    mixerChecks()
    scriptEditorChecks(sampleRoot())
    samplePlaythroughChecks(sampleRoot())
    saveChecks()
    prefabChecks()
    timerChecks()
    scriptApiSurfaceChecks()
    scriptEventChecks()
    textInputChecks()
    scriptSaveChecks()
    assetChecks(sampleRoot())
    animationChecks(sampleRoot())
    tweenChecks()
    systemChecks()
    visibilityChecks()
    audioChecks()
    statsChecks()
    benchmarkChecks(sampleRoot())
    suite("engine") {
        val clock = FixedClock()
        var elapsed = 0f
        val accumulate = GameSystem { elapsed += it }
        repeat(120) { clock.advance(1f / 120, accumulate) }
        check(clock.ticks == 60L && kotlin.math.abs(elapsed - 1f) < .0001f)
        check(clock.advance(1f, accumulate) == 5 && clock.dropped == 55L)
        clock.paused = true
        check(clock.advance(1f, accumulate) == 0)
        clock.singleStep(accumulate)
        check(clock.ticks == 66L)
        val scene = Scene()
        scene.add("a").transform.z = 2f
        scene.add("b")
        val world = World(scene)
        check(world.drawOrder.map { it.id } == listOf(2, 1) && world[1]?.name == "a")
        scene.add("duplicate").id = 1
        rejects { World(scene) }
        val signal = Signal<Int>()
        var count = 0
        lateinit var link: AutoCloseable
        link = signal.listen { count += it; link.close() }
        signal.listen { count += it }
        signal.emit(1)
        signal.emit(2)
        check(count == 4)
        val input = Controls()
        input.set("a", true); input.set("a", false)
        check(input.justPressed("a") && !input.held("a"))
        input.finishTick(); check(!input.justPressed("a"))
    }
}

/**
 * Runs one labelled suite. A failure is rethrown with the suite name attached, because the only
 * readable trace of a CI failure in this repository is a handful of error annotations: a bare
 * "IllegalStateException: 40" says nothing about which suite produced it.
 */
fun suite(label: String, body: () -> Unit) {
    try {
        body()
    } catch (ex: Throwable) {
        // A bare check() reports only "Check failed", which does not say which line failed, so the
        // offending source position is appended from the trace. This is what makes a CI annotation
        // actionable instead of merely red.
        val where = ex.stackTrace.firstOrNull { frame ->
            frame.className.startsWith("io.first2d.verification") && frame.fileName != null &&
                !frame.methodName.startsWith("suite")
        }?.let { " at ${it.fileName}:${it.lineNumber}" } ?: ""
        val message = (ex.message ?: ex.javaClass.simpleName) + where
        println("FAIL $label")
        println("FAILED SUITE: $label: $message")
        throw IllegalStateException("[$label] $message", ex)
    }
    println("PASS $label")
}

fun rejects(body: () -> Unit) {
    check(runCatching { body() }.isFailure) { "Invalid input was accepted" }
}
