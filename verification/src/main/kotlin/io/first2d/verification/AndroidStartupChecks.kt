package io.first2d.verification

import java.io.File

/**
 * Guards the failure that made every installed build close on launch.
 *
 * libGDX's Android backend resolves `Gdx.files.classpath` through the platform class loader, which
 * cannot open an entry inside an APK. The engine nevertheless loaded its built-in fonts, the white
 * pixel, the missing-texture marker and the Studio's icons that way, so `create()` threw
 * `GdxRuntimeException: File not found: first2d/ui.fnt (Classpath)` before the first frame drew and
 * Android killed the app. These checks make the two halves of the fix permanent: APK-readable code
 * must not read its own resources through the classpath, and the Android build must actually pack
 * those resources as assets so the replacement lookup can find them.
 */
fun androidStartupChecks(root: File) = suite("android startup resources") {
    val runtime = root.resolve("runtime/src/main")
    val editor = root.resolve("editor/src/main")
    for (module in listOf(runtime, editor)) check(module.isDirectory) { "Missing sources at ${module.path}" }

    // Source that runs on a device: everything under runtime/ and editor/ main sources plus the
    // Android module, which is device-only by definition. Verification and tooling may still use
    // the classpath, because they never run on a phone.
    val deviceSource = (listOf(runtime, editor, root.resolve("android/src")).flatMap { dir ->
        dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }).sortedBy { it.path }
    check(deviceSource.size > 40) { "Only ${deviceSource.size} Kotlin files found; the walk is wrong" }

    val allowed = setOf("runtime/src/main/kotlin/io/first2d/runtime/graphics/Builtin.kt")
    val offenders = deviceSource.filter { file ->
        val relative = file.relativeTo(root).invariantSeparatorsPath
        relative !in allowed && file.readText().contains("classpath(")
    }
    check(offenders.isEmpty()) {
        "APK code reads its own resources through Gdx.files.classpath, which cannot work on a " +
            "device: ${offenders.joinToString { it.relativeTo(root).invariantSeparatorsPath }}"
    }

    // Builtin is the single place that decides, so it must try the asset manager first.
    val builtin = root.resolve("runtime/src/main/kotlin/io/first2d/runtime/graphics/Builtin.kt").readText()
    val internal = builtin.indexOf("internal(name)")
    val classpath = builtin.indexOf("classpath(name)")
    check(internal >= 0 && classpath > internal) {
        "Builtin must ask for the internal asset before falling back to the classpath"
    }

    // Every resource the engine asks for by path must exist in a source resource tree, or the
    // lookup degrades on every platform instead of only where assets are missing.
    val requested = deviceSource.flatMap { file ->
        Regex("""Builtin\.(?:handle|read)\("([^"]+)"""")
            .findAll(file.readText()).map { it.groupValues[1] }.toList()
    }.toSortedSet()
    check(requested.isNotEmpty()) { "No built-in resource is requested by name" }
    for (path in requested) {
        // A literal such as "$name.fnt" is a template, not a filename; the source is the check.
        if ('$' in path) continue
        val found = listOf("first2d/", "studio/").any { root ->
            val bare = path.removePrefix(root)
            listOf(runtime, editor).any { module ->
                module.resolve("resources/$root$bare").isFile
            }
        }
        check(found) { "Builtin resource $path is requested but not in any resources tree" }
    }

    // The Android build must mount both resource trees, because the APK has no classpath at all.
    val gradle = root.resolve("android/build.gradle.kts").readText()
    val mainBlock = gradle.substringAfter("getByName(\"main\")").substringBefore("getByName(\"editor\")")
    for (tree in listOf("runtime/src/main/resources", "editor/src/main/resources")) {
        check("assets.srcDir(rootProject.file(\"$tree\"))" in mainBlock) {
            "The Android main source set must mount $tree as assets; without it the lookups fail"
        }
    }
    // Mounting in main is what gives both flavors the files; a flavor that re-adds them would
    // ship two copies and reintroduce the divergence this fix removes. Comments in the block
    // explain the layout, so only statements are inspected.
    for (flavor in listOf("editor", "game")) {
        val block = gradle.substringAfter("getByName(\"$flavor\")").substringBefore("    }\n")
        val code = block.lines().filterNot { it.trimStart().startsWith("//") }
        check(code.none { "assets.srcDir" in it && "resources" in it }) {
            "The $flavor flavor must not re-mount engine resources; main already does"
        }
    }

    // Android drops the input processor when the activity leaves the foreground. Both adapters
    // must install it again on resume, or a game that was merely switched away from comes back
    // unable to read a single touch, which looks exactly like a frozen app.
    val game = root.resolve("runtime/src/main/kotlin/io/first2d/runtime/GameApplication.kt").readText()
    val studio = root.resolve("editor/src/main/kotlin/io/first2d/editor/Studio.kt").readText()
    for ((name, source, install) in listOf(
        Triple("GameApplication", game, "Gdx.input.inputProcessor = player"),
        Triple("Studio", studio, "updateInput()"),
    )) {
        val resume = source.substringAfter("override fun resume()").substringBefore("\n    override fun")
        check(install in resume) { "$name.resume() must reinstall the input processor" }
    }

    // The resources must be committed, not merely present: CI checks out the repository.
    for (name in listOf("runtime/src/main/resources/first2d/ui.fnt",
        "runtime/src/main/resources/first2d/ui.png",
        "runtime/src/main/resources/first2d/bold.fnt",
        "runtime/src/main/resources/first2d/pixel.png",
        "runtime/src/main/resources/first2d/missing.png",
        "editor/src/main/resources/studio/icons.txt",
        "editor/src/main/resources/studio/icons.png")) {
        check(root.resolve(name).isFile) { "Missing $name" }
    }
}
