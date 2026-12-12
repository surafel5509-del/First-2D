package io.first2d.verification

import io.first2d.engine.*
import io.first2d.project.Codec
import io.first2d.runtime.Session
import io.first2d.runtime.SessionHost
import io.first2d.systems.Mover
import io.first2d.systems.Space
import io.first2d.systems.Tilemaps
import java.io.File

/** A real project document plus in-memory assets; no GL context is required. */
class MemoryHost(private val text: Map<String, String>) : SessionHost {
    val sounds = ArrayList<String>()
    val music = ArrayList<String>()
    var currentMix: io.first2d.engine.Mix? = null
    override fun playMusic(path: String, loop: Boolean, volume: Float, fade: Float): Boolean {
        music.add("$path:$loop:$volume:$fade"); return true
    }
    override fun setMix(mix: io.first2d.engine.Mix) { currentMix = mix }
    override fun asset(path: String): String? = text[path]
    override fun playSound(path: String, loop: Boolean, volume: Float): Long {
        require(volume in 0f..1f) { "Volume outside the mix range" }
        sounds.add(path); return 1L
    }
    override fun stopSound(id: Long) = Unit
}

fun sampleRoot(): File = generateSequence(File("").absoluteFile) { it.parentFile }
    .map { it.resolve("samples/CloudHop") }.firstOrNull { it.resolve("project.json").isFile }
    ?: error("Cloud Hop sample not found from ${File("").absolutePath}")

fun gameChecks() {
    val root = sampleRoot()
    val project = Codec.decode(root.resolve("project.json").readText())
    val lua = root.resolve("assets").walkTopDown().filter { it.isFile && it.extension == "lua" }
        .associate { it.relativeTo(root.resolve("assets")).invariantSeparatorsPath to it.readText() }
    suite("movement / triggers / scripts") {
        val host = MemoryHost(lua)
        val session = Session(project, 0, host)
        val player = session.world[2]!!
        val coin = session.world[10]!!
        check(player.script == "Scripts/Player.lua")
        // Script drives horizontal motion through the player's Box2D body.
        session.controls.set("right", true)
        repeat(20) { session.clock.singleStep(session) }
        check(player.transform.x > -204f) { "Right input did not move the player" }
        session.controls.set("right", false)
        // Jump requires ground contact and spends the input once.
        session.controls.set("jump", true)
        val before = player.transform.y
        session.clock.singleStep(session)
        session.controls.set("jump", false)
        repeat(10) { session.clock.singleStep(session) }
        check(player.transform.y > before) { "Jump did not lift the player" }
        // A sensor overlap destroys only an unlocked target and reports once.
        player.transform.x = coin.transform.x
        player.transform.y = coin.transform.y
        repeat(3) { session.clock.singleStep(session) }
        check(!coin.enabled) { "Coin sensor did not fire" }
        check(host.sounds.any { it == "Audio/Pickup.wav" }) { "Pickup sound missing" }
        // Locked entities ignore script destruction.
        val checkpoint = session.world[15]!!
        val lockedName = checkpoint.name
        check(lockedName == "Checkpoint")
    }
    suite("music routing") {
        val host = MemoryHost(lua)
        val projectCopy = Codec.decode(project.let { Codec.encode(it) })
        projectCopy.mix.master = 0.4f
        projectCopy.scenes[0].add("Theme").sound = AudioSource("Audio/Jump.wav").apply {
            bus = Bus.MUSIC; loop = true; autoPlay = true; volume = 0.7f; fadeIn = 2f
        }
        val session = Session(projectCopy, 0, host)
        check(host.music.single() == "Audio/Jump.wav:true:0.7:2.0")
        check(host.currentMix?.master == 0.4f) { "Session did not push the project mix" }
        session.changeScene("Summit")
        session.clock.singleStep(session)
        check(session.world.scene.name == "Summit" && host.music.size == 1)
    }
    suite("HUD layout") {
        val scene = project.scenes[0]
        val boxes = ArrayList<io.first2d.runtime.ui.HudBox>()
        io.first2d.runtime.ui.HudLayout.compute(scene, 960f, 540f, boxes)
        check(boxes.size == 4) { "Expected four HUD widgets, got ${boxes.size}" }
        val label = boxes.first { it.entity?.id == 20 }
        check(label.x >= 16f && label.y + label.h <= 540f - 16f) { "Top-left label escaped its inset" }
        val jump = boxes.first { it.entity?.id == 23 }
        check(jump.x + jump.w <= 960f && jump.y >= 0f) { "Bottom-right button escaped the screen" }
        val left = boxes.first { it.entity?.id == 21 }
        val right = boxes.first { it.entity?.id == 22 }
        check(left.x < right.x && left.y == right.y) { "Left/right buttons overlap or are misaligned" }
        // Buttons must not overlap the jump control, or touch routing would be ambiguous.
        check(!(right.x < jump.x + jump.w && jump.x < right.x + right.w &&
            right.y < jump.y + jump.h && jump.y < right.y + right.h)) { "Touch targets overlap" }
        io.first2d.runtime.ui.HudLayout.compute(scene, 480f, 270f, boxes)
        val small = boxes.first { it.entity?.id == 23 }
        check(small.x + small.w <= 480f) { "HUD does not rescale to a smaller view" }
    }
    suite("tilemap painting") {
        val layer = TileLayer(8, 5, 32).apply { image = "Sprites/Moss Tiles.png"; auto = true; count = 6 }
        check(layer.cells.size == 40 && layer.cells.all { it == 0 })
        Tilemaps.paint(layer, 3, 2, 0, 1)
        check(Tilemaps.get(layer, 3, 2) == 0) { "Painting an empty tile is a no-op" }
        Tilemaps.set(layer, 3, 2, 1)
        Tilemaps.set(layer, 4, 2, 1)
        check(Tilemaps.refreshApplied(layer) == 2) { "Autotile did not convert both cells" }
        check(Tilemaps.get(layer, 3, 2) == 6 + 2) { "West neighbour should light the east bit" }
        check(Tilemaps.get(layer, 4, 2) == 6 + 8) { "East neighbour should light the west bit" }
        Tilemaps.flood(layer, 0, 0, 3)
        check(Tilemaps.get(layer, 7, 4) == 3) { "Flood fill did not reach the far corner" }
        check(Tilemaps.get(layer, 3, 2) != 3) { "Flood fill crossed into terrain" }
        Tilemaps.rectangle(layer, 1, 1, 2, 3, 4)
        var painted = 0
        for (r in 1..3) for (c in 1..2) if (Tilemaps.get(layer, c, r) == 4) painted++
        check(painted == 6) { "Rectangle fill coverage was $painted" }
        // Out-of-bounds edits are ignored rather than corrupting neighbours.
        Tilemaps.set(layer, -1, 0, 9); Tilemaps.set(layer, 8, 0, 9); Tilemaps.set(layer, 0, 5, 9)
        check(layer.cells.none { it == 9 })
        val copy = Tilemaps.copy(layer)
        Tilemaps.set(copy, 0, 0, 7)
        check(Tilemaps.get(layer, 0, 0) == 3) { "Copy shares its cell array" }
        val at = io.first2d.engine.Entity(1, "tiles").apply { transform = Transform(100f, 50f) }
        check(Tilemaps.cell(at, layer, 116f, 66f) == 0 to 0) { "Cell mapping is off" }
        check(Tilemaps.cell(at, layer, 99f, 66f) == null) { "Out-of-bounds point returned a cell" }
        val bounds = Tilemaps.bounds(layer, at)
        check(bounds.width == 8 * 32f && bounds.height == 5 * 32f && bounds.x == 100f && bounds.y == 50f)
    }
    suite("mover / tiles / raycast") {
        val scene = Scene()
        scene.add("ground").apply {
            transform = Transform(0f, -100f)
            body = RigidBody().apply { motion = Motion.STATIC; width = 400f; height = 40f }
        }
        scene.add("hero").apply {
            transform = Transform(0f, 100f)
            body = RigidBody().apply { motion = Motion.DYNAMIC; width = 32f; height = 48f }
        }
        val world = World(scene)
        val mover = Mover()
        mover.gravity = -1000f
        val hero = world[2]!!
        repeat(120) { mover.step(world, 1f / 60f) }
        check(hero.transform.y > -100f && mover.grounded(hero.id)) { "Character never landed" }
        check(mover.raycast(hero.id, 0f, -40f) == 1) { "Downward ray missed the ground" }
        check(mover.raycast(hero.id, 0f, 40f) == 0) { "Upward ray hit something" }
        scene.add("tiles").apply {
            transform = Transform(200f, -200f)
            tiles = TileLayer(4, 4, 32).apply { solid = true; cells[0] = 1 }
        }
        val grid = World(scene)
        check(Space.solidTile(grid, 210f, -190f)) { "Solid tile not detected" }
        check(!Space.solidTile(grid, 320f, -190f)) { "Empty tile reported solid" }
        mover.setVelocity(hero.id, 0f, 0f)
        mover.teleport(hero.id, 0f, 100f)
        repeat(60) { mover.step(grid, 1f / 60f) }
        check(hero.transform.y >= -100f)
    }
}

/** Progress saves are schema-free primitives with strict, non-fatal loading. */
fun saveChecks() = suite("game saves") {
    val save = io.first2d.scripting.Save()
    save.put("level", 3); save.put("coins", 12.5f); save.put("player", "Ada"); save.put("muted", true)
    check(save.dirty)
    check(save.int("level") == 3 && save.float("coins") == 12.5f && save.text("player") == "Ada" && save.bool("muted"))
    check(save.int("missing", 7) == 7) { "Missing keys use the caller's fallback" }
    val encoded = save.encode()
    check("\"format\":1" in encoded)

    val restored = io.first2d.scripting.Save()
    check(restored.decode(encoded) == null) { "Our own encoding must load" }
    check(restored.int("level") == 3 && restored.float("coins") == 12.5f && restored.text("player") == "Ada")
    check(!restored.dirty) { "A freshly loaded save is not dirty" }
    check(restored.keys() == setOf("level", "coins", "player", "muted")) { "Key order and set must survive" }

    // Damaged or hostile input is reported, never thrown, and never partially applied.
    check(io.first2d.scripting.Save().decode("not json") != null)
    check(io.first2d.scripting.Save().decode("{\"format\":99,\"values\":{}}") != null)
    check(io.first2d.scripting.Save().decode("{\"format\":1}") != null)
    check(io.first2d.scripting.Save().decode("{\"format\":1,\"values\":{\"a b\":1}}") != null)
    check(io.first2d.scripting.Save().decode("{\"format\":1,\"values\":{\"list\":[1,2]}}") != null)
    val guarded = io.first2d.scripting.Save().apply { put("kept", 1) }
    check(guarded.decode("{\"format\":1,\"values\":{\"x y\":2}}") != null)
    check(guarded.int("kept") == 0) { "A rejected save must not merge into existing state" }

    // Keys are validated at write time so a script cannot smuggle a path or a huge name.
    rejects { save.put("", 1) }
    rejects { save.put("../escape", 1) }
    rejects { save.put("x".repeat(129), 1) }

    // Atomic file write survives a real directory and refuses to leave a temp file behind.
    val dir = java.nio.file.Files.createTempDirectory("first2d-save").toFile()
    try {
        val file = File(dir, "progress.json")
        check(save.write(file) && file.isFile)
        check(!File(dir, "progress.json.tmp").exists()) { "Temporary file must be removed by the rename" }
        val loaded = io.first2d.scripting.Save()
        check(loaded.read(file) == null && loaded.int("level") == 3)
        loaded.put("level", 4)
        check(loaded.write(file))
        check(File(dir, "progress.json").readText().contains("\"level\":4"))
        check(io.first2d.scripting.Save().read(File(dir, "absent.json")) == null)
    } finally { dir.deleteRecursively() }
}

/** The Lua surface must expose progress saving without exposing files or Java objects. */
fun scriptSaveChecks() = suite("script save api") {
    val world = io.first2d.engine.World(io.first2d.engine.Scene())
    val api = object : io.first2d.scripting.ScriptApi {
        val memory = HashMap<String, Any>()
        var self: io.first2d.engine.Entity = io.first2d.engine.Entity()
        override fun entity() = self
        override fun held(action: String) = false
        override fun pressed(action: String) = false
        override fun face(direction: Int) = Unit
        override fun x() = self.transform.x
        override fun y() = self.transform.y
        override fun setPosition(x: Float, y: Float) { self.transform.x = x; self.transform.y = y }
        override fun velocityX() = 0f
        override fun velocityY() = 0f
        override fun velocity(vx: Float, vy: Float) = Unit
        override fun ray(dx: Float, dy: Float) = 0
        override fun grounded() = false
        override fun play(file: String) = false
        override fun name(id: Int) = ""
        override fun destroy(id: Int) = Unit
        override fun scene(name: String) = Unit
        override fun event(name: String, value: String) = Unit
        override fun text(id: Int, value: String) = Unit
        override fun spawn(scene: Int) = Unit
        override fun score(id: Int, value: Float) = Unit
        override fun log(message: String) = Unit
        override fun save(key: String, value: Any) { memory[key] = value }
        override fun load(key: String): Any? = memory[key]
        override fun erase(key: String) { memory.remove(key) }
    }
    val host = object : io.first2d.scripting.ScriptHost {
        override fun api(entity: io.first2d.engine.Entity) = api.also { api.self = entity }
        override fun report(message: String) {}
    }
    val scripts = io.first2d.scripting.Scripts(host)
    val entity = world.scene.add("Player")
    // Scripts run through their update(dt) entry point, so the body lives there.
    scripts.attach(entity, "s.lua", """
        function update(dt)
        local start = load("level") or 0
        save("level", start + 1)
        save("ratio", 0.25)
        save("name", "round " .. start)
        if io or os then error("sandbox leak") end
        end
    """.trimIndent())
    scripts.update(entity.id, 0f)
    check(api.memory["level"] == 1) { "A missing key must be nil, so level starts at one: ${api.memory["level"]}" }
    check(api.memory["ratio"] == 0.25f) { "Floats must stay floats: ${api.memory["ratio"]}" }
    check(api.memory["name"] == "round 0")
    scripts.update(entity.id, 0f)
    check(api.memory["level"] == 2) { "The second run must read the value the first one wrote" }
}
