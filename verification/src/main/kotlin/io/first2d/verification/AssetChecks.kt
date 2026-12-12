package io.first2d.verification

import io.first2d.assets.Kind
import io.first2d.assets.Library
import io.first2d.assets.Slicing
import io.first2d.project.Codec
import kotlin.math.abs
import java.io.File

fun assetChecks(sample: File) = suite("asset index / slicing") {
    val library = Library(sample.resolve("assets"))
    val assets = library.scan()
    check(assets.any { it.path == "Sprites/Player.png" && it.kind == Kind.IMAGE })
    check(assets.any { it.path == "Audio/Jump.wav" && it.kind == Kind.AUDIO })
    check(assets.any { it.path == "Scripts/Player.lua" && it.kind == Kind.SCRIPT })
    check(assets.all { it.size > 0 && it.digest.length == 64 })
    val project = Codec.decode(sample.resolve("project.json").readText())
    val references = library.references(project)
    check(references["Sprites/Player.png"]?.any { it.entity == "Player" && it.field == "sprite.image" } == true)
    check(library.missing(project).isEmpty()) { "Sample references missing assets: ${library.missing(project)}" }
    val unused = library.unused(project).map { it.path }
    check("Sprites/Blue Peaks.png" !in unused)
    // The index memoises on file stamps and refreshes after invalidation.
    check(library.scan() === assets)
    library.invalidate()
    check(library.scan().size == assets.size)
    val duplicates = library.duplicates()
    check(duplicates.values.all { group -> group.size > 1 })
    check(Kind.of("a.PNG") == Kind.IMAGE && Kind.of("x.unknown") == Kind.OTHER)

    val frames = Slicing.grid(240, 68, 4, 1)
    check(frames.size == 4 && frames[3].x == 180 && frames[3].w == 60 && frames[3].h == 68)
    val padded = Slicing.grid(100, 60, 3, 2, marginX = 2, marginY = 2, spacingX = 2, spacingY = 2)
    check(padded[0].x == 2 && padded[0].y == 2 && padded[2].x == 66 && padded[2].w == 30) { "Padding math wrong" }
    io.first2d.verification.rejects { Slicing.grid(30, 30, 40, 1) }

    // Automatic detection on a synthetic strip: three 10 px sprites separated by transparent gutters.
    val width = 34; val height = 10
    val cells = IntArray(width * height) { 0 }
    for (x in 0 until 10) for (y in 0 until height) cells[y * width + x] = 1
    for (x in 12 until 22) for (y in 0 until height) cells[y * width + x] = 1
    for (x in 24 until 34) for (y in 0 until height) cells[y * width + x] = 1
    val auto = Slicing.automatic(width, height, { x, y -> if (cells[y * width + x] == 0) 0 else 255 }, minSize = 4)
    check(auto.size == 3) { "Expected three detected frames, got ${auto.size}" }
    check(auto.map { it.x } == listOf(0, 12, 24) && auto.all { it.w == 10 && it.h == 10 }) {
        "Detected frames were ${auto.map { "${it.x},${it.y},${it.w}x${it.h}" }}"
    }
    // A sheet with an opaque full-bleed background has no gutters to detect.
    check(Slicing.automatic(width, height, { _, _ -> 255 }, minSize = 4).isEmpty())
    check(Slicing.automatic(4, 4, { _, _ -> 0 }).isEmpty()) { "Fully transparent sheet must not slice" }
}

/** Animation playback is driven by the fixed tick, so frame timing must be exact and event-safe. */
fun animationChecks(sample: File) = suite("animation timeline") {
    val project = io.first2d.project.Codec.decode(sample.resolve("project.json").readText())
    val entity = project.scenes[0].entities.first { it.sprite != null }
    // Slicing is pure geometry, so it is verified without GL natives; Sheets adds pixel decoding
    // on top and fails with a clear message when no GDX filesystem is installed.
    val strip = io.first2d.assets.Slicing.grid(64, 64, 2, 2)
    rejects { io.first2d.assets.Sheets.grid(File(sample, "assets/Sprites/Player.png"), 2, 2) }
    check(strip.size == 4) { "Grid slicing must yield four frames" }
    entity.animation = io.first2d.assets.Slicing.animator(
        listOf(io.first2d.assets.Slicing.clip("Run", io.first2d.assets.Slicing.names(strip, "run"), 10f)))
    val a = entity.animation!!
    check(a.current()?.name == "run_0")
    a.frame = 3
    check(a.current()?.name == "run_3") { "The renderer must draw the animated frame, not the first" }
    a.frame = 99
    check(a.current()?.name == "run_3") { "An out-of-range cursor must clamp to a real frame" }
    check(io.first2d.engine.Frame("f", 0, 0, 8, 8).fits(8, 8))
    check(!io.first2d.engine.Frame("f", 4, 0, 8, 8).fits(8, 8))
    check(!io.first2d.engine.Frame("f", 0, 0, 0, 0).fits(8, 8))

    // A session plays its own copy of the scene, so it can never mutate authoring data.
    val session = io.first2d.runtime.Session(project, 0)
    val live = session.world[entity.id]!!.animation!!
    check(live !== a) { "Playback must not share animator state with the document" }
    check(live.clip?.frames?.size == 4 && live.clip?.name == "Run")
    live.frame = 0; live.elapsed = 0f; live.playing = true
    repeat(25) { session.update(1f / 100) }
    check(live.frame == 2) { "Expected 2 frames after 250 ms at 10 fps, got ${live.frame}" }

    // Non-looping clips hold their last frame instead of wrapping.
    live.clip!!.loop = false
    repeat(60) { session.update(1f / 100) }
    check(live.frame == 3 && !live.playing) { "Non-looping clip should hold its last frame, was ${live.frame}" }
    live.clip!!.loop = true

    // Animation events fire once per frame entry and reach the world event bus.
    live.clip!!.frames[2].event = "step"
    var fired = 0
    session.world.events.listen { if (it.name == "animation" && it.value == "step") fired++ }
    live.frame = 1; live.elapsed = 0f; live.playing = true
    repeat(20) { session.update(1f / 100) }
    check(fired == 1) { "Animation event should fire once, fired $fired" }

    // Clips keep their own frames and speed, and playing one restarts the cursor.
    a.clips.add(io.first2d.assets.Slicing.clip("Idle", io.first2d.assets.Slicing.names(strip.take(1), "idle"), 4f))
    check(a.play("Idle", restart = true) && a.start == 1 && a.frame == 0)
    check(a.current()?.name == "idle_0")
    check(!a.play("missing"))
}

/** Keyframes must interpolate deterministically, retime safely and survive serialization. */
fun tweenChecks() = suite("keyframe timeline") {
    val tween = io.first2d.project.Tween
    val clip = io.first2d.assets.Slicing.clip("Bounce", io.first2d.assets.Slicing.grid(64, 64, 2, 2), 8f)
    check(tween.duration(clip) == .5f) { "Four frames at 8 fps is 0.5 s, got ${tween.duration(clip)}" }
    tween.key(clip, 1f, 0f, 40f)
    tween.key(clip, 0f, 0f, 0f)
    check(tween.duration(clip) == 1f) { "Keys extend the clip when they outlast its frames" }
    val mid = tween.sample(clip, .5f)
    check(abs(mid.y - 20f) < .01f) { "Linear mid-sample should be 20, got ${mid.y}" }
    check(tween.sample(clip, 0f).y == 0f && tween.sample(clip, 1f).y == 40f)

    // Easing curves stay inside the endpoints and are monotonic.
    for (easing in io.first2d.engine.Easing.entries) {
        val low = tween.ease(easing, 0f); val high = tween.ease(easing, 1f)
        check(abs(low) < 1e-4f && abs(high - 1f) < 1e-4f) { "$easing must keep both endpoints" }
        var previous = low
        for (i in 1..10) { val v = tween.ease(easing, i / 10f); check(v >= previous - 1e-5f) { "$easing must not go backwards" }; previous = v }
    }
    check(tween.sample(clip, .5f).scale == 1f) { "Scale defaults to one" }

    // Adding a key at the same time replaces it instead of stacking, and removal is exact.
    val replaced = tween.key(clip, 1f, 5f, 0f, 0f, 2f)
    check(clip.keys.size == 2 && clip.keys.last() === replaced)
    tween.remove(clip, replaced)
    check(clip.keys.size == 1)

    // Keys survive a project round trip, so retimed animation is not lost on save.
    val project = io.first2d.engine.Project().apply {
        scenes.clear(); scenes.add(io.first2d.engine.Scene().apply { name = "Main" })
    }
    val entity = io.first2d.engine.Entity().apply {
        animation = io.first2d.assets.Slicing.animator(listOf(clip))
    }
    tween.key(clip, 2.5f, 12f, -8f, 45f, 1.5f, io.first2d.engine.Easing.SMOOTH)
    project.scenes[0].entities.add(entity)
    val restored = io.first2d.project.Codec.copy(project).scenes[0].entities[0].animation!!
    check(restored.clips[0].keys.size == clip.keys.size) { "Keyframes must serialize" }
    val last = restored.clips[0].keys.last()
    check(abs(last.time - 2.5f) < 1e-4f && abs(last.rotation - 45f) < 1e-4f && last.ease == io.first2d.engine.Easing.SMOOTH)
}
