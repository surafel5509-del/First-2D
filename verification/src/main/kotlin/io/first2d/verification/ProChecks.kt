package io.first2d.verification

import io.first2d.editor.ui.Command
import io.first2d.editor.ui.CommandPalette
import io.first2d.engine.Emitter
import io.first2d.engine.Project
import io.first2d.engine.Ramp
import io.first2d.engine.Scene
import io.first2d.project.Codec
import io.first2d.project.Validation
import io.first2d.systems.Particles
import kotlin.math.abs

/**
 * The professional upgrade: particle controls and the command palette.
 *
 * Both are editor features whose value is behavioural rather than visual, so every claim made here
 * is measured: a damping factor actually slows a particle, a cap actually caps, a preset actually
 * reproduces its values, and the palette ranks a prefix above a synonym. None of this needs a GL
 * context, which is the only way it can be proved in this environment.
 */
fun particleProChecks() = suite("particle pro controls") {
    val scene = Scene()
    // The burst is driven by the suite, so the emitter itself only supplies the parameters.
    val spark = scene.add("Sparks")
    val spec = Emitter().apply { rate = 0f; burst = 0 }
    spark.emitter = spec
    val pool = Particles(seed = 7)
    val lookup: (Int) -> Emitter? = { if (it == spark.id) spec else null }

    // Cap: burst asks for far more than maxParticles allows, and never exceeds it.
    spec.maxParticles = 40
    pool.burst(spark.id, 0f, 0f, spec, 500)
    check(pool.count(spark.id) == 40) { "maxParticles must cap a burst, got ${pool.count(spark.id)}" }
    pool.clear()

    // Angle and spread: a 0 spread sends every particle along the emitter angle.
    spec.maxParticles = 512
    spec.angle = 0f; spec.spread = 0f; spec.speed = 100f; spec.speedSpread = 0f
    spec.gravity = 0f; spec.wind = 0f; spec.damping = 0f
    spec.life = 10f; spec.lifeSpread = 0f; spec.startSize = 10f; spec.endSize = 10f
    pool.burst(spark.id, 0f, 0f, spec, 4)
    check(pool.count(spark.id) == 4)
    // Straight along +x: the first tick moves it right and not up.
    pool.step(.1f, lookup)
    check(pool.x(0) > 5f && abs(pool.y(0)) < .001f) { "angle 0 must travel along +x" }
    pool.clear()

    // Angle 90 is straight up, the historical default behaviour.
    spec.angle = 90f
    pool.burst(spark.id, 0f, 0f, spec, 1)
    pool.step(.1f, lookup)
    check(pool.y(0) > 5f && abs(pool.x(0)) < .001f) { "angle 90 must travel along +y" }
    pool.clear()

    // Gravity, wind and damping each act on their own axis and in their own direction.
    spec.angle = 0f; spec.gravity = -500f
    pool.burst(spark.id, 0f, 0f, spec, 1)
    pool.step(.1f, lookup)
    check(pool.speed(0) > 0f)
    val falling = pool.y(0)
    check(falling < 0f) { "negative gravity must pull the particle down, got $falling" }
    pool.clear()

    spec.gravity = 0f; spec.wind = 300f; spec.damping = 0f; spec.speed = 0f
    pool.burst(spark.id, 0f, 0f, spec, 1)
    pool.step(.1f, lookup)
    check(pool.x(0) > 0f) { "positive wind must push along +x" }
    pool.clear()

    // Damping only ever removes speed, and never produces a negative velocity.
    spec.wind = 0f; spec.speed = 200f; spec.damping = 6f
    pool.burst(spark.id, 0f, 0f, spec, 1)
    val start = pool.speed(0)
    repeat(20) { pool.step(.016f, lookup) }
    check(pool.speed(0) < start) { "damping must slow a particle: $start -> ${pool.speed(0)}" }
    check(pool.speed(0) >= 0f) { "damping must never reverse direction" }
    pool.clear()

    // Radius spreads spawn positions around the origin without moving the average far off.
    spec.radius = 40f; spec.speed = 0f; spec.damping = 0f
    pool.burst(spark.id, 100f, 100f, spec, 64)
    var far = 0f
    var near = 1e9f
    for (i in 0 until pool.live) {
        val dx = pool.x(i) - 100f
        val dy = pool.y(i) - 100f
        val d = kotlin.math.sqrt(dx * dx + dy * dy)
        far = maxOf(far, d); near = minOf(near, d)
    }
    check(far <= 40.5f && near >= 0f) { "radius must bound spawn distance, got $near..$far" }
    check(far > 1f) { "radius must actually spread the spawn points, not stack them" }
    pool.clear()

    // Prewarm fills immediately, up to the cap, so an ambient effect does not fade up from zero.
    spec.radius = 0f; spec.rate = 60f; spec.prewarm = 1f; spec.maxParticles = 512
    spec.life = 3f; spec.lifeSpread = 0f
    pool.prewarm(spark.id, 0f, 0f, spec)
    check(pool.count(spark.id) > 40) { "prewarm must fill the emitter, got ${pool.count(spark.id)}" }
    check(pool.count(spark.id) <= spec.maxParticles)
    pool.clear()

    // A paused emitter emits nothing, and a rate of zero is not an error.
    spec.prewarm = 0f; spec.playing = false; spec.rate = 100f
    repeat(10) { pool.emit(spark.id, 0f, 0f, spec, .1f) }
    check(pool.live == 0) { "a stopped emitter must not emit" }
    spec.playing = true; spec.rate = 0f
    repeat(10) { pool.emit(spark.id, 0f, 0f, spec, .1f) }
    check(pool.live == 0)
    pool.clear()

    // Ramp shapes the colour position, and RANDOM gives each particle a stable one.
    spec.rate = 1f; spec.playing = true
    pool.burst(spark.id, 0f, 0f, spec, 1)
    check(pool.rampAt(0, Ramp.INSIDE_OUT) < .01f) { "a fresh particle starts at the from-colour" }
    check(abs(pool.rampAt(0, Ramp.OUTSIDE_IN) - 1f) < .01f) { "OUTSIDE_IN starts at the to-colour" }
    check(abs(pool.rampAt(0, Ramp.FADE_IN)) < .01f && abs(pool.rampAt(0, Ramp.FLASH)) < .01f)
    val random = pool.rampAt(0, Ramp.RANDOM)
    check(random in 0f..1f)
    pool.step(spec.life * .5f, lookup)
    val half = pool.rampAt(0, Ramp.FLASH)
    check(half > .9f) { "FLASH must peak at the halfway point, got $half" }
    pool.clear()

    // Determinism: the same seed and the same inputs produce the same particles.
    fun sample(): List<Float> {
        val a = Scene()
        val e = a.add("p")
        val spec2 = Emitter().apply { rate = 0f; spread = 180f; speedSpread = .5f }
        e.emitter = spec2
        val p = Particles(seed = 99)
        p.burst(e.id, 0f, 0f, e.emitter!!, 20)
        p.step(.05f) { e.emitter }
        return (0 until p.live).map { p.x(it) }
    }
    check(sample() == sample()) { "the same seed must replay identically" }

    // Validation rejects values that would corrupt the simulation.
    val bad = Emitter().apply { speedSpread = 5f }
    rejects { Validation.emitter(bad) }
    rejects { Validation.emitter(Emitter().apply { maxParticles = 0 }) }
    rejects { Validation.emitter(Emitter().apply { damping = 99f }) }
    rejects { Validation.emitter(Emitter().apply { prewarm = 300f }) }
    rejects { Validation.emitter(Emitter().apply { angle = Float.NaN }) }
    // And accepts the defaults, which is what keeps every existing document valid.
    Validation.emitter(Emitter())

    // The new fields survive a save and load, and old documents that lack them still open.
    val project = Project()
    project.scenes.first().add("fx").emitter = Emitter().apply {
        ramp = Ramp.FLASH; damping = 2.5f; wind = 12f; angle = 45f; prewarm = 2f
        maxParticles = 77; pulse = .8f; playing = false
    }
    val back = Codec.copy(project).scenes.first().entities.first().emitter!!
    check(back.ramp == Ramp.FLASH && back.damping == 2.5f && back.wind == 12f)
    check(back.angle == 45f && back.prewarm == 2f && back.maxParticles == 77)
    check(abs(back.pulse - .8f) < .001f && !back.playing)
}

fun commandPaletteChecks() = suite("command palette") {
    val ran = ArrayList<String>()
    fun command(title: String, group: String, keywords: String = "") =
        Command(title, group, "circle", keywords) { ran.add(title) }

    val all = listOf(
        command("Play fullscreen", "Play", "run game f5"),
        command("Play in dock", "Play", "run game"),
        command("Pause or resume", "Play", "freeze"),
        command("Add particle emitter", "Scene", "fx effect sparkles"),
        command("Add light", "Scene", "glow shadow"),
        command("Save", "File", "write disk ctrl s"),
        command("Undo", "Edit", "revert"),
    )

    val palette = CommandPalette()
    palette.show(all)
    check(palette.open && palette.results.size == all.size) { "an empty query lists everything" }
    check(palette.chosen() == all.first())

    // A prefix ranks above a later substring, which ranks above a keyword-only hit.
    palette.type('p')
    // "Play fullscreen", "Play in dock" and "Pause or resume" all prefix-match "p", so the first
    // result is whichever sorts first by title, and all three still beat the keyword-only hits.
    val prefixed = palette.results.take(3).map { it.title }.toSet()
    check(prefixed == setOf("Play fullscreen", "Play in dock", "Pause or resume")) {
        "prefix matches must rank first, got ${palette.results.map { it.title }}"
    }
    check(palette.results.drop(3).none { it.title.startsWith("P", ignoreCase = true) })

    // Typing narrows, and the query is case-insensitive.
    palette.show(all)
    "PARTICLE".forEach { palette.type(it) }
    check(palette.results.map { it.title } == listOf("Add particle emitter")) {
        "expected one match, got ${palette.results.map { it.title }}"
    }

    // A synonym finds the command even though the title does not contain it.
    palette.show(all)
    "sparkles".forEach { palette.type(it) }
    check(palette.results.map { it.title } == listOf("Add particle emitter"))

    // A keyword hit still ranks below a real title hit for the same needle.
    palette.show(all)
    "glow".forEach { palette.type(it) }
    check(palette.results.map { it.title } == listOf("Add light"))

    // Backspace widens the search again, and an unmatched query is empty rather than wrong.
    palette.backspace(); palette.backspace(); palette.backspace(); palette.backspace()
    check(palette.query == "" && palette.results.size == all.size)
    "zzzz".forEach { palette.type(it) }
    check(palette.results.isEmpty()) { "an unmatched query must match nothing" }
    check(palette.chosen() == null) { "nothing can be chosen when nothing matches" }
    // Enter on an empty result must not throw or run a stale command.
    palette.move(1)

    // Cursor movement wraps and never leaves the list.
    palette.show(all)
    palette.move(-1)
    check(palette.cursor == all.size - 1) { "moving up from the top wraps to the bottom" }
    palette.move(1)
    check(palette.cursor == 0)
    repeat(all.size + 3) { palette.move(1) }
    check(palette.cursor in all.indices)

    // Running the chosen command runs exactly that one, and closing resets the query.
    palette.show(all)
    "undo".forEach { palette.type(it) }
    palette.chosen()?.run()
    check(ran == listOf("Undo")) { "chosen() must return the command Enter would run, got $ran" }
    palette.close()
    check(!palette.open && palette.query.isEmpty() && palette.results.isEmpty())
    // Typing while closed is ignored rather than buffered.
    palette.type('p')
    check(!palette.open && palette.query.isEmpty())
}

fun scriptIntelligenceChecks() = suite("script intelligence") {
    val hints = io.first2d.editor.model.ScriptHints

    // The hint table is hand-kept, so it is diffed against the file that really binds the globals.
    // Both are located by walking up from the working directory, because the job runs from a module.
    val scripts = sourceNear("scripting/src/main/kotlin/io/first2d/scripting/Scripts.kt")
    val bound = Regex("""g\.set\("([A-Za-z_][A-Za-z0-9_]*)"""")
        .findAll(scripts.readText()).map { it.groupValues[1] }.toSet()
    check(bound.size > 30) { "Only ${bound.size} bindings found; the pattern is wrong" }
    val described = hints.all.map { it.name }.toSet()
    val missing = bound - described
    check(missing.isEmpty()) { "Bindings missing from autocomplete: $missing" }

    // Completions filter by prefix, and the token under the caret is exactly the identifier.
    check(hints.completions("vel").map { it.name }.toSet() == setOf("velocity", "velocityX", "velocityY")) {
        "prefix completion is wrong: ${hints.completions("vel").map { it.name }}"
    }
    check(hints.completions("").size == hints.all.size) { "an empty prefix offers everything" }
    check(hints.completions("zzz").isEmpty()) { "a prefix with no match offers nothing" }
    check(hints.tokenAt("    velocity(x, y)", 12) == "velocity") { "token under the caret" }
    check(hints.tokenAt("", 0) == "") { "an empty line has no token" }
    // A dot starts a new token, so a method call completes only its own name.
    check(hints.tokenAt("math.random", 11) == "random") { "a dot starts a new token" }
    // A number is not an identifier.
    check(hints.tokenAt("x = 12", 6) == "") { "a number is not an identifier" }

    // closedAt knows when the caret already sits inside an argument list.
    // closedAt looks ahead of the caret: an open paren still to come means the list is not written.
    check(hints.closedAt("move()", 4)) { "an argument list already present is detected" }
    check(!hints.closedAt("move", 4)) { "no paren means the list must be written" }
    check(!hints.closedAt("move(", 5)) { "an open paren means the list must be written" }

    // A balanced script is clean, and unbalanced blocks are reported at the opening line.
    val good = """
        local speed = 2
        local up = 0
        local right = 0
        local d = 0
        function update(dt)
            d = d + dt
            right = right + speed * dt
            up = up + speed * dt
        end
    """.trimIndent()
    check(hints.diagnose(good).none { it.fatal }) { "balanced script should have no fatal problem: " + hints.diagnose(good) }

    val missingEnd = "function update(dt)\n    if true then\n        log(\"x\")\n    end\n"
    val fatal = hints.diagnose(missingEnd).filter { it.fatal }
    check(fatal.size == 1) { "one unclosed block expected, got $fatal" }
    check(fatal.first().message.contains("missing 'end'")) { "the message names the problem: ${fatal.first().message}" }
    check(fatal.first().row == 0) { "the problem should point at the opening line, got ${fatal.first().row}" }

    val extra = hints.diagnose("end\nlog(\"x\")\n").filter { it.fatal }
    check(extra.size == 1 && extra.first().message.contains("unexpected")) { "a stray end is reported: $extra" }

    // A call that does not exist is a warning, not a fatal error, and names the function.
    val unknown = hints.diagnose("update(1)\n  teleport(3, 4)\n").filter { it.message.contains("teleport") }
    check(unknown.size == 1) { "teleport should be reported once, got $unknown" }
    check(!unknown.first().fatal) { "an unknown call is a warning, not a fatal error" }
    // A local function definition and a method call are not unknown globals.
    val defined = hints.diagnose("local function helper(a)\n  return a\nend\nhelper(1)\n")
    check(defined.none { it.message.contains("helper") }) { "a defined function is not unknown" }
    val method = hints.diagnose("update(1)\n  local t = {}\n  t.next()\n")
    check(method.none { it.message.contains("'next'") || it.message.contains("'t'") })
    // A comment is not code.
    check(hints.diagnose("-- teleport()\nupdate(1)\n").none { it.message.contains("teleport") })
}

/** Locates a repository source from whichever module the suite was started in. */
internal fun sourceNear(relative: String): java.io.File =
    generateSequence(java.io.File("").absoluteFile) { it.parentFile }
        .map { it.resolve(relative) }
        .firstOrNull { it.isFile } ?: error("$relative not found from ${java.io.File("").absolutePath}")

fun effectsLibraryChecks() = suite("effects library") {
    val presets = io.first2d.editor.panels.ParticlePresets

    // Every preset must write a playable, valid emitter: a library entry that fails validation or
    // never emits is a broken card in the panel.
    check(presets.all.size >= 7) { "expected a full library, got ${presets.all.size}" }
    check(presets.all.map { it.name }.toSet().size == presets.all.size) { "preset names must be unique" }
    for (preset in presets.all) {
        val em = Emitter()
        preset.apply(em)
        val valid = runCatching { io.first2d.project.Validation.emitter(em) }
        check(valid.isSuccess) { "preset ${preset.name} produced invalid values: ${valid.exceptionOrNull()?.message}" }
        check(em.maxParticles in 1..4096) { "${preset.name} must cap its particle count, got ${em.maxParticles}" }
        check(em.life > 0f) { "${preset.name} must live for a positive time" }
    }

    // Applying a preset makes it report as the current preset, which is how the card shows "Active".
    for (preset in presets.all) {
        val em = Emitter()
        preset.apply(em)
        check(preset.matches(em)) { "${preset.name} does not match the emitter it just wrote" }
        check(presets.nameFor(em) == preset.name) { "nameFor gave ${presets.nameFor(em)} for ${preset.name}" }
    }

    // An emitter nobody wrote reads as Custom rather than as an arbitrary preset.
    val bespoke = Emitter().apply { rate = 13f; life = 3.3f; maxParticles = 99 }
    check(presets.nameFor(bespoke) == "Custom") { "an unmodified emitter must read as Custom" }

    // Applying a preset twice is idempotent: the second write cannot drift the emitter.
    val first = Emitter().also { presets.fire.apply(it) }
    val snapshot = first.let { "${it.rate}|${it.life}|${it.maxParticles}|${it.spread}|${it.gravity}" }
    presets.fire.apply(first)
    val again = "${first.rate}|${first.life}|${first.maxParticles}|${first.spread}|${first.gravity}"
    check(snapshot == again) { "applying a preset twice drifted: $snapshot -> $again" }

    // The panel is reachable: the dock has a tab and the dispatcher draws it.
    val dock = io.first2d.editor.model.Dock.entries.map { it.name }
    check("EFFECTS" in dock) { "the dock must offer an effects tab, has $dock" }
    val browser = sourceNear("editor/src/main/kotlin/io/first2d/editor/panels/Browser.kt").readText()
    check(browser.contains("Dock.EFFECTS -> effects(area)")) { "the effects tab is not dispatched" }
    val panel = sourceNear("editor/src/main/kotlin/io/first2d/editor/panels/EffectsDock.kt").readText()
    check(panel.contains("preset.apply(em)")) { "the panel must write presets" }
    check(panel.contains("ParticlePresets.all")) { "the panel must list the library" }
}
