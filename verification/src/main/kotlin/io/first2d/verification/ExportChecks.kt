package io.first2d.verification

import io.first2d.engine.AndroidSettings
import io.first2d.engine.Project
import io.first2d.project.*
import java.io.File

fun exportChecks(sample: File) = suite("export staging / build plan") {
    val store = ProjectStore(sample)
    val project = Codec.decode(sample.resolve("project.json").readText())
    val work = java.nio.file.Files.createTempDirectory("first2d-export").toFile()
    try {
        val data = Exporter.stage(project, store, work)
        val staged = Codec.decode(data.resolve("project.json").readText())
        check(staged.title == project.title)
        check(data.resolve("assets/Sprites/Player.png").isFile) { "Assets were not staged" }
        check(File(data, "assets").isDirectory && File(data, "assets/Sprites").isDirectory)
        val settings = Exporter.parse(work.resolve("game.properties").readText())
        check(settings.getProperty("packageId") == "io.first2d.cloudhop")
        check(settings.getProperty("orientation") == "sensorLandscape")
        // The Android module reads a manifest and res from the stage; both must exist.
        val manifest = work.resolve("AndroidManifest.xml")
        check(manifest.isFile) { "Staged manifest missing" }
        val xml = manifest.readText()
        check("android:screenOrientation=\"sensorLandscape\"" in xml)
        check("io.first2d.android.GameActivity" in xml && "LAUNCHER" in xml)
        check("uses-permission" !in xml) { "Default project declares no permissions" }
        check(work.resolve("res/values/strings.xml").readText().contains("Cloud Hop"))
        check(!work.resolve("game.properties").readText().contains("password", ignoreCase = true))

        // Debug planning needs no keystore and never prints a secret.
        val debug = Exporter.request(work, BuildKind.DEBUG, OutputKind.APK, emptyMap())
        check(debug.arguments().contains(":android:assembleGameDebug"))
        check("-Pfirst2dStage=${work.absolutePath}/build/first2d/stage" in debug.arguments())
        check(!debug.display().contains("<redacted>"))

        rejects { Exporter.request(work, BuildKind.RELEASE, OutputKind.AAB, emptyMap()) }
        val key = File(work, "release.jks").apply { writeBytes(ByteArray(16) { 1 }) }
        val env = mapOf(
            Exporter.ENV_STORE to key.absolutePath,
            Exporter.ENV_STORE_PASS to "sup3rSecret!",
            Exporter.ENV_ALIAS to "upload",
            Exporter.ENV_KEY_PASS to "anotherSecret!"
        )
        val release = Exporter.request(work, BuildKind.RELEASE, OutputKind.AAB, env)
        val shown = release.display()
        check("sup3rSecret!" !in shown && "anotherSecret!" !in shown) { "Credentials leaked: $shown" }
        check(release.arguments().any { it == ":android:bundleGameRelease" }) { "AAB must use the bundle task" }
        check(release.arguments().none { it == ":android:assembleGameRelease" })
        val apk = Exporter.request(work, BuildKind.RELEASE, OutputKind.APK, env)
        check(apk.arguments().any { it == ":android:assembleGameRelease" })

        // App names are user text: XML metacharacters must be escaped, not injected.
        val odd = Codec.copy(project)
        odd.android.appName = "Tom & Jerry <Beta>"
        val oddDir = File(work, "odd").apply { mkdirs() }
        Exporter.stage(odd, store, oddDir)
        val oddXml = oddDir.resolve("res/values/strings.xml").readText()
        check("Tom &amp; Jerry &lt;Beta&gt;" in oddXml) { "App name was not escaped: $oddXml" }
        check("<Beta>" !in oddXml)
        rejects { Exporter.stage(odd.apply { android.packageId = "Bad Package" }, store, File(work, "bad")) }
        // Missing or weak credentials are rejected rather than producing an unsigned release.
        rejects { Exporter.request(work, BuildKind.RELEASE, OutputKind.APK, env + (Exporter.ENV_KEY_PASS to "x")) }
        rejects {
            Exporter.request(work, BuildKind.RELEASE, OutputKind.APK,
                env + (Exporter.ENV_STORE to File(work, "absent.jks").absolutePath))
        }

        val out = File(work, "outputs").apply { mkdirs() }
        File(out, "app-debug.apk").writeText("x")
        check(Exporter.artifact(out, OutputKind.APK)?.name == "app-debug.apk")
        check(Exporter.artifact(out, OutputKind.AAB) == null)

        // The staged properties also drive a valid Android settings round trip.
        val android = AndroidSettings().apply {
            appName = settings.getProperty("appName"); packageId = settings.getProperty("packageId")
            versionCode = settings.getProperty("versionCode").toInt(); versionName = settings.getProperty("versionName")
            orientation = settings.getProperty("orientation")
        }
        project.android = android
        Validation.project(project)
        check(project.android.appName == "Cloud Hop")
    } finally { work.deleteRecursively() }
}

/** Small helper so tests assert the artifact request without parsing every flag. */
object BundleArguments {
    fun of(request: io.first2d.project.BuildRequest) = request.arguments().filter { it.contains("bundle") }.joinToString(" ")
}

/**
 * The Android module consumes an exact staged layout. These checks pin that layout and the two ways
 * an export can go wrong silently: a stage inside the project, and a game build with no stage.
 */
fun stagingContractChecks(sample: File) = suite("staging contract") {
    val store = ProjectStore(sample)
    val project = Codec.decode(sample.resolve("project.json").readText())
    val work = java.nio.file.Files.createTempDirectory("first2d-contract").toFile()
    try {
        val data = Exporter.stage(project, store, work)
        // Exactly the paths android/build.gradle.kts reads: data/project.json, game.properties,
        // AndroidManifest.xml and res/values/strings.xml.
        check(data.resolve("project.json").isFile) { "Stage has no project.json" }
        check(work.resolve("game.properties").isFile) { "Stage has no game.properties" }
        check(work.resolve("AndroidManifest.xml").isFile) { "Stage has no manifest" }
        check(work.resolve("res/values/strings.xml").isFile) { "Stage has no strings.xml" }
        // Every asset in the project must be present byte-for-byte; a dropped file is a broken build.
        val source = store.assets.walkTopDown().filter { it.isFile && !it.name.startsWith('.') }.toList()
        check(source.isNotEmpty())
        for (file in source) {
            val path = file.relativeTo(store.assets).invariantSeparatorsPath
            val copy = data.resolve("assets/$path")
            check(copy.isFile) { "Asset $path was not staged" }
            check(copy.readBytes().contentEquals(file.readBytes())) { "Asset $path changed while staging" }
        }
        // A stage inside the project would be copied into itself, so it is refused.
        // The sample is read-only in this suite; a staged project is what a user exports.
        val editable = java.nio.file.Files.createTempDirectory("first2d-owner").toFile()
        try {
            val owned = ProjectStore(editable)
            owned.save(project)
            owned.assets.mkdirs()
            File(owned.assets, "Scripts").mkdirs()
            atomicWrite(File(owned.assets, "Scripts/Main.lua"), "function update() end".toByteArray())
            rejects { Exporter.stage(project, owned, owned.root.resolve("export")) }
            check(!owned.root.resolve("export/data").exists()) { "A refused stage still wrote files" }
        } finally { editable.deleteRecursively() }

        // A second stage over the same directory must replace, not accumulate, the asset tree.
        atomicWrite(File(work, "data/assets/stray.lua"), "x".toByteArray())
        Exporter.stage(project, store, work)
        check(!File(work, "data/assets/stray.lua").exists()) { "Re-staging left a stale asset behind" }
    } finally { work.deleteRecursively() }
}

/**
 * The workflow stages whatever a developer committed. Both a `.f2d` archive and a project
 * directory must produce the identical layout, because either can be the build input.
 */
fun ciStageChecks(sample: File) = suite("ci staging") {
    val work = java.nio.file.Files.createTempDirectory("first2d-ci").toFile()
    try {
        // A project directory stages directly.
        val fromDir = work.resolve("from-dir")
        fromDir.mkdirs()
        val data = io.first2d.project.CiStage.stage(sample, fromDir)
        check(data.resolve("project.json").isFile) { "Directory staging produced no project.json" }
        check(fromDir.resolve("game.properties").isFile) { "Directory staging produced no game.properties" }
        val original = Codec.decode(sample.resolve("project.json").readText())
        val staged = Codec.decode(data.resolve("project.json").readText())
        check(staged.title == original.title && staged.scenes.size == original.scenes.size)
        val dirAssets = data.resolve("assets").walkTopDown().filter { it.isFile }.count()
        check(dirAssets > 0)

        // The same project as an archive produces the same content.
        val archive = work.resolve("CloudHop.f2d")
        Archive.pack(ProjectStore(sample), archive.outputStream())
        val fromArchive = work.resolve("from-archive")
        fromArchive.mkdirs()
        val unpacked = io.first2d.project.CiStage.stage(archive, fromArchive)
        check(unpacked.resolve("project.json").isFile) { "Archive staging produced no project.json" }
        check(Codec.decode(unpacked.resolve("project.json").readText()).title == original.title)
        check(unpacked.resolve("assets").walkTopDown().filter { it.isFile }.count() == dirAssets) {
            "Archive and directory staging differ in asset count"
        }
        // Nothing may escape the stage, and no build input may be missing. Asset paths inside the
        // stage are relative to assets/, which is what the runtime loads from.
        for (required in listOf("project.json", "assets", "assets/Scripts/Player.lua")) {
            check(unpacked.resolve(required).exists()) { "Archive stage is missing $required" }
        }
        // The sample directory itself must never gain a staged copy: it would be exported inside
        // itself on the next run. This is a regression that actually reached git once.
        check(!sample.resolve("export").exists()) { "A staged export was written into the sample" }

        // The command line reports failure rather than exiting zero on bad input.
        for (args in listOf(
            emptyArray<String>(),
            arrayOf("stage"),
            arrayOf("stage", work.resolve("missing.f2d").path, work.resolve("x").path),
            arrayOf("stage", sample.path)
        )) check(io.first2d.project.Ci.run(args) != 0) { "CI accepted ${args.toList()}" }
        check(io.first2d.project.Ci.run(arrayOf("stage", sample.path, work.resolve("cli").path)) == 0)
    } finally { work.deleteRecursively() }
}

/**
 * Android resource ownership. The first real APK build failed on a duplicate `app_name`, then would
 * have failed on a missing launcher icon: this pins the layout that makes AGP's merge work.
 */
fun androidResourceChecks(root: File) = suite("android resources") {
    val android = root.resolve("android")
    check(android.isDirectory) { "No android module at ${android.path}" }
    fun read(path: String): String {
        val file = android.resolve(path)
        check(file.isFile) { "Missing $path" }
        // XML comments explain the layout and often name the very strings checked below, so they
        // are removed before anything is asserted about the markup.
        return file.readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
    }
    // Launcher icons are required by both manifests; one density is enough to prove the tree exists.
    val icons = android.resolve("src/main/res").listFiles()?.filter { it.name.startsWith("mipmap") }?.toList().orEmpty()
    check(icons.isNotEmpty()) { "No mipmap directories for the launcher icon" }
    for (dir in icons) {
        check(File(dir, "ic_launcher.png").isFile) { "${dir.name} has no ic_launcher.png" }
    }
    // AGP requires a main manifest. It may only declare what both flavors share: an application
    // theme or activity there would be merged with the flavor's own and fail on a duplicate.
    check(File(android, "src/main/AndroidManifest.xml").isFile) { "No main manifest; AGP cannot build" }
    val main = read("src/main/AndroidManifest.xml")
    check("@style/" !in main) { "The main manifest must not name a theme; the flavors differ" }
    check("<activity" !in main) { "The main manifest must not declare an activity; the flavors differ" }
    check(File(android, "src/editor/AndroidManifest.xml").isFile) { "The editor flavor needs its manifest" }
    for (manifest in listOf("src/editor/AndroidManifest.xml", "src/game/AndroidManifest.xml")) {
        check("@mipmap/ic_launcher" in read(manifest)) { "$manifest does not use the launcher icon" }
    }
    // Every theme a manifest names must be defined, or the resource link step fails.
    val styles = read("src/main/res/values/styles.xml")
    for (manifest in listOf("src/editor/AndroidManifest.xml", "src/game/AndroidManifest.xml")) {
        val theme = Regex("@style/(\\w+)").find(read(manifest))?.groupValues?.get(1)
            ?: error("$manifest names no theme")
        check("name=\"$theme\"" in styles) { "Theme $theme is not defined in styles.xml" }
    }
    // app_name may exist in exactly one place per flavor: the editor's own res, and the stage's.
    check(!File(android, "src/game/res/values/strings.xml").exists()) {
        "The game flavor must not ship its own strings.xml; it duplicates the staged one"
    }
    // main provides icons and themes only; an app_name there would collide with both flavors.
    check(!File(android, "src/main/res/values/strings.xml").exists()) {
        "main must not define app_name: the editor and the stage each provide one"
    }
    // The editor's own values must be attached to the editor source set, never to main.
    val script = read("build.gradle.kts")
    val mainBlock = script.substringAfter("getByName(\"main\")").substringBefore("getByName(\"editor\")")
    check("src/editor/res" !in mainBlock) { "The editor's values leaked into main, and so into the game" }
    check(read("src/editor/res/values/strings.xml").contains("First2D Studio"))
    // The activity each manifest launches must exist in that flavor's sources.
    check("io.first2d.android.StudioActivity" in read("src/editor/AndroidManifest.xml"))
    check("io.first2d.android.GameActivity" in read("src/game/AndroidManifest.xml"))
    check(File(android, "src/game/kotlin/io/first2d/android/GameActivity.kt").isFile)
    check(File(android, "src/editor/kotlin/io/first2d/android/StudioActivity.kt").isFile)
    val gradle = read("build.gradle.kts")
    // Comments explain why these DSLs are gone, so the checks below read code only, not prose.
    val code = gradle.lines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
    // Gradle's Kotlin DSL is only compiled on a machine with AGP, so a typo costs a CI round trip.
    // These are structural checks on the script text, not a substitute for compiling it.
    check("\n        res.srcDirs(" !in code) { "res.srcDirs must be called on a source set, not the container" }
    check(!Regex("\\bkotlinOptions\\s*\\{").containsMatchIn(code)) { "Kotlin 2.3 removed the kotlinOptions DSL" }
    check("compilerOptions" in code) { "The Android module must set compilerOptions.jvmTarget" }
    // The module must require a stage for game builds rather than falling back to the sample.
    check("GradleException" in gradle && "first2dStage" in gradle) { "No stage requirement" }
    check("samples/CloudHop" !in gradle.substringAfter("getByName(\"game\")")) {
        "The game flavor must not reference the starter sample"
    }
}
