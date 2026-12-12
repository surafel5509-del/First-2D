package io.first2d.verification

import io.first2d.assets.Kind
import io.first2d.assets.Library
import io.first2d.assets.Slicing
import io.first2d.project.Codec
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
