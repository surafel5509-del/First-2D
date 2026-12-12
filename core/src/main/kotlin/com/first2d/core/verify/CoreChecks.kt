package com.first2d.core.verify

import com.first2d.core.data.InMemoryProjectStorage
import com.first2d.core.data.ProjectFormat
import com.first2d.core.data.ProjectRepository
import com.first2d.core.demo.DemoGames
import com.first2d.core.export.GameBundle
import com.first2d.core.export.GameExporter
import com.first2d.core.editor.ObjectTemplate
import com.first2d.core.editor.SceneEditor
import com.first2d.core.editor.SceneEdit
import com.first2d.core.json.Json
import com.first2d.core.json.JsonParseException
import com.first2d.core.json.asArr
import com.first2d.core.json.asDouble
import com.first2d.core.json.asObj
import com.first2d.core.json.arr
import com.first2d.core.json.boolOr
import com.first2d.core.json.obj
import com.first2d.core.json.intOr
import com.first2d.core.json.str
import com.first2d.core.json.strOr
import com.first2d.core.model.Component
import com.first2d.core.model.F2Color
import com.first2d.core.model.Ids
import com.first2d.core.model.Rect2
import com.first2d.core.model.Transform2D
import com.first2d.core.model.Vec2
import com.first2d.core.model.collectible
import com.first2d.core.model.platformer
import com.first2d.core.play.GameWorld
import com.first2d.core.play.PlaySession
import com.first2d.core.play.PlayerInput
import kotlin.system.exitProcess

/**
 * First2D core self-checks.
 *
 * Run with `./gradlew :core:verifyCore` (or `gradle :core:verifyCore` in this
 * sandbox). These are deliberately plain assertions rather than a test
 * framework so the engine can be verified with nothing but the JDK, and they
 * cover the parts that are unsafe to eyeball: JSON round-trips, scene edits,
 * physics resolution, the play loop and the project repository.
 */
private var passed = 0
private val failures = mutableListOf<String>()

private fun check(name: String, condition: Boolean) {
    if (condition) {
        passed++
    } else {
        failures += name
        println("  FAIL  $name")
    }
}

private fun <T> checkEquals(name: String, expected: T, actual: T) {
    if (expected == actual) {
        passed++
    } else {
        failures += name
        println("  FAIL  $name — expected <$expected> but was <$actual>")
    }
}

private fun section(title: String) = println("\n[$title]")

private fun assertNear(name: String, expected: Float, actual: Float, tolerance: Float = 0.5f) {
    if (kotlin.math.abs(expected - actual) <= tolerance) {
        passed++
    } else {
        failures += name
        println("  FAIL  $name — expected $expected ± $tolerance but was $actual")
    }
}

fun main() {
    jsonChecks()
    geometryChecks()
    sceneEditChecks()
    projectFormatChecks()
    repositoryChecks()
    worldChecks()
    sessionChecks()
    templateChecks()
    exportChecks()
    demoPlaythroughChecks()

    println()
    if (failures.isEmpty()) {
        println("First2D core: $passed checks passed")
    } else {
        println("First2D core: ${failures.size} FAILED, $passed passed")
        failures.forEach { println("  - $it") }
        exitProcess(1)
    }
}

private fun jsonChecks() {
    section("JSON")
    val doc = Json.obj(
        "name" to Json.of("Meadow \"one\""),
        "width" to Json.of(2560),
        "ratio" to Json.of(1.5),
        "visible" to Json.of(true),
        "missing" to Json.Null,
        "list" to Json.arrOfStrings(listOf("a", "b")),
        "nested" to Json.obj("x" to Json.of(1)),
    )
    val text = Json.stringify(doc)
    val parsed = Json.parse(text).asObj()
    checkEquals("string keeps quotes", "Meadow \"one\"", parsed.strOr("name", ""))
    checkEquals("int round trip", 2560, parsed.intOr("width", 0))
    checkEquals("float round trip", 1.5, parsed["ratio"]!!.asDouble())
    checkEquals("bool round trip", true, parsed.boolOr("visible", false))
    checkEquals("null stays null", Json.Null, parsed["missing"])
    checkEquals("string array", listOf("a", "b"), parsed.arr("list")!!.items.map { (it as Json.Str).value })
    checkEquals("nested object", 1, parsed.obj("nested")!!.intOr("x", 0))

    val withUnicode = Json.stringify(Json.obj("t" to Json.of("line\nbreak \u0001 émoji 🎮")))
    checkEquals("unicode round trip", "line\nbreak \u0001 émoji 🎮", Json.parse(withUnicode).asObj().strOr("t", ""))

    checkEquals("arrays of numbers inline", "[1, 2, 3]", Json.stringify(Json.arr(Json.of(1), Json.of(2), Json.of(3))))
    checkEquals("empty obj", "{}", Json.stringify(Json.obj()))
    checkEquals("empty arr", "[]", Json.stringify(Json.arr()))

    var rejected = false
    try {
        Json.parse("{\"a\": 1,}")
    } catch (_: JsonParseException) {
        rejected = true
    }
    check("trailing comma rejected", rejected)

    rejected = false
    try {
        Json.parse("{\"a\": 01}")
    } catch (_: JsonParseException) {
        rejected = true
    }
    check("leading zero rejected", rejected)

    rejected = false
    try {
        Json.parse("[1, 2")
    } catch (_: JsonParseException) {
        rejected = true
    }
    check("unterminated array rejected", rejected)

    checkEquals("deep pretty print stable", text, Json.stringify(Json.parse(text)))
}

private fun geometryChecks() {
    section("Math")
    assertNear("rotate 90°, vector up", 0f, Vec2(1f, 0f).rotated(90f).x, 0.001f)
    assertNear("rotate 90°, y", 1f, Vec2(1f, 0f).rotated(90f).y, 0.001f)
    assertNear("length", 5f, Vec2(3f, 4f).length, 0.001f)
    checkEquals("zero normalizes", Vec2.ZERO, Vec2.ZERO.normalized())
    checkEquals("rect intersects", true, Rect2(0f, 0f, 10f, 10f).intersects(Rect2(5f, 5f, 10f, 10f)))
    checkEquals("rect misses", false, Rect2(0f, 0f, 10f, 10f).intersects(Rect2(11f, 0f, 4f, 4f)))
    checkEquals("rect contains center", true, Rect2(0f, 0f, 10f, 10f).contains(Vec2(5f, 5f)))
    checkEquals("color parse", 0xFF3B82F6L, F2Color.parse("#3B82F6")!!.argb)
    checkEquals("color invalid", null, F2Color.parse("#XYZ"))
    assertEqualsTransform()
}

private fun assertEqualsTransform() {
    val t = Transform2D(x = 100f, y = 200f, width = 40f, height = 20f)
    check("contains includes edges", t.containsWorld(Vec2(80f, 190f)))
    check("contains excludes outside", !t.containsWorld(Vec2(79f, 190f)))
    checkEquals("rotated contains", true, Transform2D(0f, 0f, rotation = 90f, width = 100f, height = 10f).containsWorld(Vec2(0f, 40f)))
}

private fun sceneEditChecks() {
    section("Scene editing")
    val scene = DemoGames.blankScene("Test level")
    val editor = SceneEditor(scene)
    val player = scene.player()!!
    check("world has a player", player.platformer() != null)
    check("hit test finds player", editor.hitTest(player.transform.position)?.id == player.id)

    val moved = editor.apply(SceneEdit.MoveObject(player.id, 40f, -10f)).scene
    checkEquals("move applied", player.transform.x + 40f, moved.objectById(player.id)!!.transform.x)

    val addedPair = editor.addAt(ObjectTemplate.Coin, Vec2(900f, 500f))
    checkEquals("template snapped to grid", 0f, addedPair.first.transform.x % 64f)
    checkEquals("template added", scene.objects.size + 1, addedPair.second.scene.objects.size)

    val dup = editor.apply(SceneEdit.DuplicateObject(player.id))
    val dupObj = dup.scene.objects.last()
    check("duplicate has fresh id", dupObj.id != player.id)
    checkEquals("duplicate placed near original", player.transform.x + 64f, dupObj.transform.x)
    check("duplicate of the player is not a second player", dupObj.platformer() == null)
    check("only one player: add second platformer refused", run {
        val result = SceneEditor(dup.scene)
            .apply(SceneEdit.AddComponent(dupObj.id, Component.PlatformerController()))
        result.message?.contains("already the player") == true && !result.changed
    })

    val deleted = editor.apply(SceneEdit.DeleteObject(player.id)).scene
    check("delete removes object", deleted.objectById(player.id) == null)

    val locked = editor.apply(SceneEdit.SetLocked(player.id, true)).scene
    val lockedEditor = SceneEditor(locked)
    check("locked object cannot be moved",
        lockedEditor.apply(SceneEdit.MoveObject(player.id, 60f, 0f)).changed.not())

    val resized = editor.apply(SceneEdit.ResizeScene(120, 80)).scene
    checkEquals("scene size clamped to sane minimum", 320, resized.width)

    val withSprite = editor.apply(
        SceneEdit.AddComponent(player.id, Component.SpriteRenderer(color = "#FFFFFF")),
    )
    check("adding duplicate component is ignored", !withSprite.changed)
}

private fun projectFormatChecks() {
    section("Project format")
    val project = DemoGames.starterProject("Format test", now = 1_700_000_000_000)
    val encoded = ProjectFormat.encodeProject(project)
    val header = ProjectFormat.decodeProjectHeader(encoded)
    checkEquals("project id round trip", project.id, header.id)
    checkEquals("scene order", project.scenes.map { it.id }, header.sceneIds)
    checkEquals("build settings", project.build, header.build)
    checkEquals("settings", project.settings, header.settings)
    checkEquals("assets", project.assets.size, header.assets.size)

    val sceneText = ProjectFormat.encodeScene(project.scenes[0])
    val decoded = ProjectFormat.decodeScene(sceneText)
    checkEquals("scene id", project.scenes[0].id, decoded.id)
    checkEquals("scene object count", project.scenes[0].objects.size, decoded.objects.size)
    checkEquals("scene name", project.scenes[0].name, decoded.name)
    val originalComponents = project.scenes[0].objects.flatMap { it.components }
    val decodedComponents = decoded.objects.flatMap { it.components }
    checkEquals("components preserved", originalComponents.size, decodedComponents.size)
    check("component payload equal", originalComponents.all { c -> decodedComponents.any { it == c } })
    checkEquals("next scene link preserved", project.scenes[0].nextSceneId, decoded.nextSceneId)

    var rejectedNewer = false
    try {
        ProjectFormat.decodeProjectHeader(encoded.replace("\"formatVersion\": 1", "\"formatVersion\": 9"))
    } catch (e: RuntimeException) {
        rejectedNewer = e.message?.contains("newer First2D") == true
    }
    check("newer format is rejected clearly", rejectedNewer)

    var rejectedForeign = false
    try {
        ProjectFormat.decodeProjectHeader("{\"format\":\"other\"}")
    } catch (_: RuntimeException) {
        rejectedForeign = true
    }
    check("foreign json rejected", rejectedForeign)

    // Forgiveness: a minimal hand-written scene must still load with defaults.
    val minimal = """
        {"format":"first2d.scene","formatVersion":1,"id":"scn_x","objects":[
          {"id":"obj_1","name":"Box","transform":{"x":10,"y":20}}
        ]}
    """.trimIndent()
    val loaded = ProjectFormat.decodeScene(minimal)
    checkEquals("minimal scene loads", 1, loaded.objects.size)
    checkEquals("minimal object default size", 128f, loaded.objects[0].transform.width)
}

private fun repositoryChecks() {
    section("Repository")
    val storage = InMemoryProjectStorage()
    val repo = ProjectRepository(storage)
    val project = DemoGames.starterProject("Repo test")
    repo.saveProject(project)
    check("project listed", repo.listProjects().size == 1)
    val summary = repo.listProjects().first()
    checkEquals("summary scene count", 2, summary.sceneCount)
    checkEquals("summary name", project.name, summary.name)

    val loaded = repo.loadProject(project.id)
    checkEquals("loaded scenes", 2, loaded.scenes.size)
    checkEquals("loaded start scene", project.startSceneId, loaded.startSceneId)
    checkEquals("loaded objects in scene 1", project.scenes[0].objects.size, loaded.scenes[0].objects.size)

    // Edit a scene and save only that scene: project header stays intact.
    val edited = loaded.scenes[0].let { scene ->
        SceneEditor(scene).apply(SceneEdit.RenameScene("Renamed level")).scene
    }
    repo.saveScene(loaded, edited)
    val reloaded = repo.loadProject(project.id)
    checkEquals("scene edit persisted", "Renamed level", reloaded.scenes[0].name)

    repo.renameProject(project.id, "Better name")
    checkEquals("rename persisted", "Better name", repo.loadProject(project.id).name)

    val duplicate = repo.duplicateProject(project.id)
    check("duplicate has new id", duplicate.id != project.id)
    checkEquals("duplicate listed", 2, repo.listProjects().size)
    checkEquals("duplicate keeps scenes", 2, repo.loadProject(duplicate.id).scenes.size)

    repo.deleteProject(duplicate.id)
    checkEquals("delete removes project", 1, repo.listProjects().size)
    check("missing project throws", run {
        try {
            repo.loadProject("prj_missing")
            false
        } catch (_: RuntimeException) {
            true
        }
    })
}

private fun worldChecks() {
    section("Physics")
    val project = DemoGames.starterProject()
    val scene = project.scenes[0]
    val world = GameWorld(project, scene, viewportWidth = 1920f, viewportHeight = 1080f)
    val player = world.player!!
    val startY = player.position.y

    // Fall to the ground.
    repeat(90) { world.step(1f / 60f, PlayerInput.NONE) }
    check("player lands on ground", player.grounded)
    check("player fell toward ground", player.position.y > startY)
    assertNear("player rests on platform", 952f - 66f, player.position.y, 6f)

    // Run right for a second. The low platforms are above head height, so the
    // ground run is clear; the player should travel most of 420 px/s minus the
    // acceleration ramp-up.
    val startX = player.position.x
    repeat(60) { world.step(1f / 60f, PlayerInput(horizontal = 1f)) }
    check("player moves right", player.position.x > startX + 300f)
    check("player stays grounded while running", player.grounded)

    // Jump from open sky (away from the platforms that would cap the arc).
    val openWorld = GameWorld(project, project.scenes[0], 1920f, 1080f)
    repeat(90) { openWorld.step(1f / 60f, PlayerInput.NONE) }
    val jumper = openWorld.player!!
    val beforeJumpY = jumper.position.y
    openWorld.step(1f / 60f, PlayerInput(jumpPressed = true, jumpHeld = true))
    repeat(6) { openWorld.step(1f / 60f, PlayerInput(jumpHeld = true)) }
    check("player rises when jumping", jumper.position.y < beforeJumpY - 30f)
    repeat(120) { openWorld.step(1f / 60f, PlayerInput.NONE) }
    check("player returns to ground", jumper.grounded)

    // Walls block horizontal movement.
    val wallProject = project
    val wallScene = scene.copy(
        id = Ids.scene(),
        objects = scene.objects.map { obj ->
            if (obj.id == player.id) obj.withTransform { it.movedTo(Vec2(300f, 880f)) } else obj
        } + com.first2d.core.model.GameObject.solid(
            name = "Wall", x = 600f, y = 800f, width = 80f, height = 400f,
        ),
    )
    val wallWorld = GameWorld(wallProject, wallScene, 1920f, 1080f)
    repeat(30) { wallWorld.step(1f / 60f, PlayerInput.NONE) }
    repeat(180) { wallWorld.step(1f / 60f, PlayerInput(horizontal = 1f)) }
    check("wall stops the player", wallWorld.player!!.position.x < 600f - 40f - 44f + 10f)

    // Coins: walking over one collects it and adds score.
    val coinScene = scene.copy(
        id = Ids.scene(),
        objects = scene.objects.map { obj ->
            if (obj.id == player.id) {
                obj.withTransform { it.movedTo(Vec2(300f, 886f)) }
            } else if (obj.components.any { it is Component.Collectible }) {
                obj.withTransform { it.movedTo(Vec2(500f, 886f)) }
            } else {
                obj
            }
        },
    )
    val coinWorld = GameWorld(project, coinScene, 1920f, 1080f)
    repeat(20) { coinWorld.step(1f / 60f, PlayerInput.NONE) }
    repeat(60) { coinWorld.step(1f / 60f, PlayerInput(horizontal = 1f)) }
    check("coin collected by walking", coinWorld.score > 0)
    checkEquals("coin count increments", coinWorld.score, coinWorld.coinsCollected)

    // Restart-restore: a fresh world starts with all coins again.
    val fresh = GameWorld(project, coinScene, 1920f, 1080f)
    checkEquals("new world has full coins", coinWorld.totalCoins, fresh.totalCoins)
    checkEquals("new world starts at zero score", 0, fresh.score)
    checkEquals("player starts uncollected state", false, fresh.player!!.collected)
}

private fun sessionChecks() {
    section("Play session")
    val project = DemoGames.starterProject()
    val session = PlaySession(project, project.scenes[0], 1920f, 1080f)
    checkEquals("starts running", PlaySession.State.RUNNING, session.state)
    repeat(30) { session.update(1f / 60f, PlayerInput.NONE) }
    check("sim advances", session.elapsedSeconds > 0.4f)
    session.pause()
    val elapsedWhilePaused = session.elapsedSeconds
    repeat(30) { session.update(1f / 60f, PlayerInput.NONE) }
    checkEquals("pause freezes simulation", elapsedWhilePaused, session.elapsedSeconds)
    session.resume()
    repeat(10) { session.update(1f / 60f, PlayerInput.NONE) }
    check("resume continues", session.elapsedSeconds > elapsedWhilePaused)

    // Teleport the player to the goal and confirm the scene transition runs.
    val goal = session.world.objects.firstOrNull { it.definition.components.any { c -> c is Component.Goal } }!!
    val player = session.world.player!!
    player.position = goal.position
    repeat(5) { session.update(1f / 60f, PlayerInput.NONE) }
    checkEquals("scene transitioned", 2, session.visitedScenes.size)
    checkEquals("new scene loaded", project.scenes[1].id, session.world.initialScene.id)
    checkEquals("run finished at final goal", false, session.isFinished)

    session.restart()
    checkEquals("restart returns to start scene", project.scenes[0].id, session.world.initialScene.id)
    checkEquals("restart resets score", 0, session.world.score)
}

/**
 * Proves the starter game is actually completable.
 *
 * Two questions matter and static validation cannot answer either: are the
 * coins reachable from some surface, and can the player physically walk/ jump
 * from the spawn to the flag? A "stall then jump" bot answers the second; a
 * geometric reach check answers the first.
 */
private fun demoPlaythroughChecks() {
    section("Demo playthrough")
    val project = DemoGames.starterProject()
    val scene = project.scenes[0]
    val gravity = project.settings.gravity
    val jumpSpeed = scene.player()!!.platformer()!!.jumpSpeed
    val jumpHeight = (jumpSpeed * jumpSpeed) / (2f * gravity)

    // 1. Every coin must have a surface it can be collected from: a solid whose
    //    top is under the coin (standing on it overlaps the coin) or at most a
    //    full jump below it (jumping from it overlaps the coin).
    val playerObject = scene.player()!!
    val playerHeight = playerObject.transform.worldHeight
    val surfaces = scene.objects.filter { it.isSolid }
    var unreachable = 0
    for (coin in scene.objects.filter { it.collectible() != null }) {
        val coinRect = coin.transform.rect()
        val canCollectFrom = surfaces.any { solid ->
            val s = solid.transform.rect()
            val feetOnSurface = s.top
            val horizontallyClose = s.right > coinRect.left - 120f && s.left < coinRect.right + 120f
            // Jumping from the surface lifts the feet up to jumpHeight; the
            // player's body spans from feet-playerHeight to feet.
            val bodyTopWhenJumping = feetOnSurface - jumpHeight - playerHeight
            horizontallyClose && bodyTopWhenJumping < coinRect.bottom && feetOnSurface > coinRect.top - 4f
        }
        // Or from the ground while the coin hovers low enough to touch.
        val reachableFromGround = coinRect.bottom >= 952f - jumpHeight
        if (!canCollectFrom && !reachableFromGround) {
            println("DEBUG unreachable coin at ${coin.transform.position}")
            unreachable++
        }
    }
    check("every coin is reachable from a surface or the ground", unreachable == 0)

    // 2. Walk/ jump from spawn to the flag: run right; if forward progress
    //    stalls for a few frames, jump. This is how a player clears a crate.
    val world = GameWorld(project, scene, 1920f, 1080f)
    val player = world.player!!
    var bestX = player.position.x
    var lastProgressX = player.position.x
    var stallFrames = 0
    var jumpHeldFrames = 0
    var reachedAt = -1
    val frames = 60 * 45
    for (frame in 0 until frames) {
        if (world.finished) {
            reachedAt = frame
            break
        }
        if (player.position.x > lastProgressX + 24f) {
            lastProgressX = player.position.x
            stallFrames = 0
        } else {
            stallFrames++
        }
        val jumpNow = stallFrames > 10 && player.grounded
        if (jumpNow) jumpHeldFrames = 24
        val held = jumpHeldFrames > 0
        if (held) jumpHeldFrames--
        world.step(1f / 60f, PlayerInput(horizontal = 1f, jumpPressed = jumpNow, jumpHeld = held))
        bestX = maxOf(bestX, player.position.x)
    }
    check("player can reach the flag", world.finished)
    check("flag reached within 45 s", reachedAt in 0 until frames)
    check("player crossed most of the level", bestX > scene.width * 0.8f)

    // 3. The demo's second scene must also be walkable to its flag.
    val second = project.scenes[1]
    val world2 = GameWorld(project, second, 1920f, 1080f)
    val p2 = world2.player!!
    var lastX = p2.position.x
    var stall = 0
    var hold = 0
    var secondReached = false
    for (frame in 0 until 60 * 45) {
        if (world2.finished) {
            secondReached = true
            break
        }
        if (p2.position.x > lastX + 24f) { lastX = p2.position.x; stall = 0 } else stall++
        val jumpNow = stall > 10 && p2.grounded
        if (jumpNow) hold = 24
        val held = hold > 0
        if (held) hold--
        world2.step(1f / 60f, PlayerInput(horizontal = 1f, jumpPressed = jumpNow, jumpHeld = held))
    }
    check("second scene reachable to its flag", secondReached)
}

private fun exportChecks() {
    section("Export")
    val project = DemoGames.starterProject("Export test")
    check("starter validates", GameExporter.canBuild(project))

    // Broken package ids must block the export and explain why.
    val badPackage = project.copy(build = project.build.copy(packageId = "nonsense"))
    check("bad package blocks export", !GameExporter.canBuild(badPackage))
    check("bad package message actionable", run {
        val issues = GameExporter.validate(badPackage)
        issues.any { it.fatal && it.message.contains("reverse-domain") }
    })
    var refused = false
    try {
        GameExporter.prepare(badPackage)
    } catch (_: com.first2d.core.export.ExportException) {
        refused = true
    }
    check("prepare refuses invalid project", refused)

    // Missing player / goal are warnings, not blockers.
    val noPlayer = project.copy(
        scenes = project.scenes.map { scene ->
            scene.copy(objects = scene.objects.filter { it.platformer() == null })
        },
    )
    val warnings = GameExporter.validate(noPlayer)
    check("missing player warns", warnings.any { !it.fatal && it.message.contains("no Player") })
    check("missing player still exportable", GameExporter.canBuild(noPlayer))

    val prepared = GameExporter.prepare(project)
    checkEquals("prepared scenes", project.scenes.size, prepared.sceneCount)
    checkEquals("prepared package id", project.build.packageId, prepared.packageId)
    check("manifest has package", GameExporter.manifest(prepared).contains("package=\"${project.build.packageId}\""))
    check("manifest escapes names", run {
        val tricky = prepared.copy(appName = "A & B <game>")
        GameExporter.manifest(tricky).contains("A &amp; B &lt;game&gt;")
    })

    val out = java.io.ByteArrayOutputStream()
    val result = GameBundle.write(prepared, out) { null }
    check("bundle has content", out.size() > 200)
    checkEquals("bundle file name", "export-test-1.0.0.f2d", result.fileName)
    checkEquals("bundle records scenes", project.scenes.size, result.sceneCount)

    // Read the ZIP back: every declared entry must exist and parse.
    val zipBytes = out.toByteArray()
    val entries = java.util.zip.ZipInputStream(zipBytes.inputStream()).use { zip ->
        val names = mutableMapOf<String, ByteArray>()
        while (true) {
            val entry = zip.nextEntry ?: break
            names[entry.name] = zip.readBytes()
        }
        names
    }
    check("zip has project.json", entries.containsKey("project.json"))
    check("zip has ALL scene files", project.scenes.all { entries.containsKey("scenes/${it.id}.json") })
    check("zip has manifest", entries.containsKey("build/manifest.xml"))
    check("zip has export report", entries.containsKey("build/export.json"))
    check("zip has readme", entries.containsKey("README.txt"))
    check("scene in zip is loadable", runCatching {
        ProjectFormat.decodeScene(String(entries.getValue("scenes/${project.scenes[0].id}.json")))
    }.isSuccess)

    // Asset copy path: a real asset file must end up inside the bundle.
    val withAsset = project.copy(
        assets = project.assets + com.first2d.core.model.AssetInfo(
            id = "ast_test", name = "hero.png",
            kind = com.first2d.core.model.AssetKind.IMAGE,
            source = "assets/hero.png",
        ),
    )
    val out2 = java.io.ByteArrayOutputStream()
    val result2 = GameBundle.write(GameExporter.prepare(withAsset), out2) { source ->
        if (source == "assets/hero.png") byteArrayOf(1, 2, 3, 4) else null
    }
    checkEquals("asset copied", 1, result2.assetCount)
    val entries2 = java.util.zip.ZipInputStream(out2.toByteArray().inputStream()).use { zip ->
        val names = mutableSetOf<String>()
        while (true) {
            val entry = zip.nextEntry ?: break
            zip.readBytes()
            names += entry.name
        }
        names
    }
    check("asset file inside zip", entries2.contains("assets/hero.png"))

    // Missing asset file => warning recorded, bundle still written.
    val out3 = java.io.ByteArrayOutputStream()
    val result3 = GameBundle.write(GameExporter.prepare(withAsset), out3) { null }
    checkEquals("missing asset skipped", 0, result3.assetCount)
    check("bundle still written with warnings", out3.size() > 0)
}

private fun templateChecks() {
    section("Templates and validation")
    for (template in ObjectTemplate.entries) {
        val obj = template.create(Vec2(100f, 200f))
        check("template ${template.name} has a renderer", obj.components.any { it is Component.SpriteRenderer })
        check("template ${template.name} named", obj.name.isNotBlank())
    }
    check("package id valid", Ids.isValidPackageId("com.example.mygame"))
    check("package id invalid single word", !Ids.isValidPackageId("mygame"))
    check("package id invalid number start", !Ids.isValidPackageId("com.1game"))
    checkEquals("file name sanitised", "My_Game", Ids.sanitizeFileName("My Game!"))
    checkEquals("empty file name fallback", "untitled", Ids.sanitizeFileName("   "))
}
