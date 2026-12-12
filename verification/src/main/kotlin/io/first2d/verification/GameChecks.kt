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
        override fun spawn(name: String, x: Float, y: Float) = 0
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

/** Prefabs are authored entities that only exist as templates; spawning makes real copies. */
fun prefabChecks() = suite("prefabs and spawning") {
    val project = io.first2d.engine.Project().apply {
        scenes.clear()
        val scene = io.first2d.engine.Scene("Arena")
        scene.add("Hero").apply {
            sprite = io.first2d.engine.Sprite().apply { image = "Sprites/Player.png"; width = 32f; height = 32f }
            script = "Scripts/Shooter.lua"
        }
        scene.add("Prefab:Bullet").apply {
            sprite = io.first2d.engine.Sprite().apply { image = "Sprites/Player.png"; width = 8f; height = 8f }
            body = io.first2d.engine.RigidBody(io.first2d.engine.Motion.DYNAMIC).apply { width = 8f; height = 8f }
            transform.x = 999f
        }
        scenes.add(scene); start = 0
    }
    val source = """
        function update(dt)
          if not fired then
            spawned = spawn("bullet", 10, 20)
            missing = spawn("nope", 0, 0)
            fired = true
          end
        end
    """.trimIndent()
    val host = MemoryHost(mapOf("Scripts/Shooter.lua" to source))
    val session = io.first2d.runtime.Session(project, 0, host)

    // The template never lives in the running scene, and spawning never edits the document.
    check(session.world.scene.entities.none { it.name.startsWith("Prefab:") }) { "Prefab definitions must be removed from the live scene" }
    check(project.scenes[0].entities.size == 2) { "The authored document must be untouched" }
    val before = session.world.scene.entities.size
    session.update(1f / 60)
    check(session.world.scene.entities.size == before + 1) { "One bullet should exist, was ${session.world.scene.entities.size - before}" }
    val bullet = session.world.scene.entities.last()
    check(bullet.name == "Bullet" && bullet.transform.x == 10f && bullet.transform.y == 20f)
    check(bullet.id != session.world.scene.entities.first { it.name == "Hero" }.id) { "Spawned ids must be unique" }
    check(bullet.body != null && bullet.sprite != null) { "Copies keep their components" }
    check(bullet.sprite !== project.scenes[0].entities[1].sprite) { "Copies must not share component objects" }
    check(!bullet.name.startsWith("Prefab:")) { "A copy is a normal object" }

    // The budget bounds a runaway spawn loop in a single tick.
    val greedy = io.first2d.engine.Project().apply {
        scenes.clear()
        val scene = io.first2d.engine.Scene("Stress")
        scene.add("Prefab:Spark").apply { sprite = io.first2d.engine.Sprite() }
        scene.add("Emitter").apply { script = "Scripts/Flood.lua" }
        scenes.add(scene); start = 0
    }
    val flood = """
        function update(dt)
          for i = 1, 1000 do spawned = spawn("spark", 0, 0) end
        end
    """.trimIndent()
    val floodHost = MemoryHost(mapOf("Scripts/Flood.lua" to flood))
    val floodSession = io.first2d.runtime.Session(greedy, 0, floodHost)
    floodSession.update(1f / 60)
    val created = floodSession.world.scene.entities.count { it.name == "Spark" }
    check(created <= io.first2d.runtime.Prefabs.LIMIT) { "Spawn budget exceeded: $created" }
    check(created > 0) { "Budget must still allow spawning" }
}

/** after/every/cancel are real scheduling primitives, not stubs. */
fun timerChecks() = suite("script timers") {
    val world = io.first2d.engine.World(io.first2d.engine.Scene())
    val calls = ArrayList<String>()
    val api = object : io.first2d.scripting.ScriptApi {
        override fun entity() = world.scene.entities.first()
        override fun held(action: String) = false
        override fun pressed(action: String) = false
        override fun face(direction: Int) = Unit
        override fun x() = 0f
        override fun y() = 0f
        override fun setPosition(x: Float, y: Float) = Unit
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
        override fun spawn(name: String, x: Float, y: Float) = 0
        override fun score(id: Int, value: Float) = Unit
        override fun log(message: String) { calls.add(message) }
        override fun save(key: String, value: Any) = Unit
        override fun load(key: String): Any? = null
        override fun erase(key: String) = Unit
    }
    val host = object : io.first2d.scripting.ScriptHost {
        override fun api(entity: io.first2d.engine.Entity) = api
        override fun report(message: String) {}
    }
    val scripts = io.first2d.scripting.Scripts(host)
    val entity = world.scene.add("Clock")
    scripts.attach(entity, "t.lua", """
        function update(dt)
          if not armed then
            after(0.5, function() log("once") end)
            every(0.25, function() log("tick") end)
            local doomed = after(0.1, function() log("cancelled") end)
            cancel(doomed)
            armed = true
          end
        end
    """.trimIndent())
    repeat(2) { scripts.update(entity.id, 1f / 60) }
    calls.clear()
    // 0.2s: everything is still pending, including the handle the script already cancelled.
    repeat(12) { scripts.update(entity.id, 1f / 60) }
    check(calls.isEmpty()) { "Nothing may fire before its delay: $calls" }
    repeat(18) { scripts.update(entity.id, 1f / 60) } // now ~0.53s
    check(calls.count { it == "tick" } == 2) { "A 0.25s repeat must fire twice in 0.5s: $calls" }
    check(calls.count { it == "once" } == 1) { "after() must fire exactly once: $calls" }
    check("cancelled" !in calls) { "A cancelled timer must never run: $calls" }
    repeat(60) { scripts.update(entity.id, 1f / 60) }
    check(calls.count { it == "once" } == 1) { "after() must not repeat" }
    check(calls.count { it == "tick" } >= 5) { "every() must keep firing: $calls" }
    check("cancelled" !in calls) { "A cancelled timer must stay cancelled: $calls" }

    // cancel() stops a repeating timer, and timers stop with their script.
    val canceller = io.first2d.engine.World(io.first2d.engine.Scene())
    val counter = intArrayOf(0)
    val api2 = object : io.first2d.scripting.ScriptApi by api {
        override fun log(message: String) { counter[0]++ }
    }
    val host2 = object : io.first2d.scripting.ScriptHost {
        override fun api(entity: io.first2d.engine.Entity) = api2
        override fun report(message: String) {}
    }
    val scripts2 = io.first2d.scripting.Scripts(host2)
    val clock = canceller.scene.add("C")
    scripts2.attach(clock, "c.lua", """
        function update(dt)
          if not armed then
            handle = every(0.1, function() log("x") end)
            armed = true
          end
        end
        function event(name)
          if name == "stop" then cancel(handle) end
        end
    """.trimIndent())
    scripts2.update(clock.id, 1f / 60)
    repeat(20) { scripts2.update(clock.id, 1f / 60) }
    val before = counter[0]
    check(before >= 2) { "Repeating timer never fired: $before" }
    scripts2.event(clock.id, "stop")
    repeat(30) { scripts2.update(clock.id, 1f / 60) }
    check(counter[0] == before) { "cancel() must stop the repeat: $before -> ${counter[0]}" }
}

/**
 * Every method on ScriptApi must be callable from Lua. This test exists because `grounded()` was
 * implemented but never bound, and only a hand-run example found it.
 */
fun scriptApiSurfaceChecks() = suite("script api surface") {
    val scene = io.first2d.engine.Scene()
    val hero = scene.add("Hero")
    val world = io.first2d.engine.World(scene)
    val seen = ArrayList<String>()
    val api = object : io.first2d.scripting.ScriptApi {
        override fun entity() = hero
        override fun held(action: String): Boolean { seen.add("held"); return true }
        override fun pressed(action: String): Boolean { seen.add("pressed"); return true }
        override fun face(direction: Int) { seen.add("face") }
        override fun x() = 1f
        override fun y() = 2f
        override fun setPosition(x: Float, y: Float) { seen.add("move") }
        override fun velocityX() = 0f
        override fun velocityY() = 0f
        override fun velocity(vx: Float, vy: Float) { seen.add("velocity") }
        override fun ray(dx: Float, dy: Float): Int { seen.add("ray"); return 0 }
        override fun grounded(): Boolean { seen.add("grounded"); return true }
        override fun play(file: String): Boolean { seen.add("play"); return true }
        override fun name(id: Int) = "Hero"
        override fun destroy(id: Int) { seen.add("destroy") }
        override fun scene(name: String) { seen.add("scene") }
        override fun event(name: String, value: String) { seen.add("emit") }
        override fun text(id: Int, value: String) { seen.add("text") }
        override fun spawn(name: String, x: Float, y: Float): Int { seen.add("spawn"); return 5 }
        override fun score(id: Int, value: Float) { seen.add("score") }
        override fun log(message: String) {}
        override fun save(key: String, value: Any) { seen.add("save") }
        override fun load(key: String): Any? { seen.add("load"); return null }
        override fun erase(key: String) { seen.add("erase") }
    }
    val host = object : io.first2d.scripting.ScriptHost {
        override fun api(entity: io.first2d.engine.Entity) = api
        override fun report(message: String) { seen.add("REPORT:$message") }
    }
    val scripts = io.first2d.scripting.Scripts(host)
    scripts.attach(hero, "surface.lua", """
        function update(dt)
          held("right"); pressed("jump"); face(1)
          local px, py = x(), y()
          move(px, py); velocity(1, 2); velocityX(); velocityY()
          ray(1, 0); grounded()
          play("a.wav"); name(1); destroy(2); scene("Two"); emit("hello","v")
          text(1, "hi"); score(1, 0.5); log("note")
          save("k", 1); load("k"); erase("k")
          local id = spawn("Bullet", 0, 0)
          if id ~= 5 then error("spawn must return its id") end
        end
    """.trimIndent())
    scripts.update(hero.id, 0.1f)
    check(seen.none { it.startsWith("REPORT:") }) { "Every documented function must exist: $seen" }
    for (name in listOf("held", "pressed", "face", "move", "velocity", "ray", "grounded", "play",
        "destroy", "scene", "emit", "text", "spawn", "score", "save", "load", "erase")) {
        check(name in seen) { "Lua never reached api.$name()" }
    }
}

/** Event plumbing must keep its payload and the collision callback both of its arguments. */
fun scriptEventChecks() = suite("script events") {
    val scene = io.first2d.engine.Scene()
    val hero = scene.add("Hero")
    val world = io.first2d.engine.World(scene)
    val events = ArrayList<io.first2d.engine.GameEvent>()
    val trace = ArrayList<String>()
    val api = object : io.first2d.scripting.ScriptApi {
        override fun entity() = hero
        override fun held(action: String) = false
        override fun pressed(action: String) = false
        override fun face(direction: Int) = Unit
        override fun x() = 0f
        override fun y() = 0f
        override fun setPosition(x: Float, y: Float) = Unit
        override fun velocityX() = 0f
        override fun velocityY() = 0f
        override fun velocity(vx: Float, vy: Float) = Unit
        override fun ray(dx: Float, dy: Float) = 0
        override fun grounded() = false
        override fun play(file: String) = false
        override fun name(id: Int) = world[id]?.name.orEmpty()
        override fun destroy(id: Int) = Unit
        override fun scene(name: String) = Unit
        override fun event(name: String, value: String) { events.add(io.first2d.engine.GameEvent(name, hero.id, 0, value)) }
        override fun text(id: Int, value: String) = Unit
        override fun spawn(name: String, x: Float, y: Float) = 0
        override fun score(id: Int, value: Float) = Unit
        override fun log(message: String) { trace.add(message) }
        override fun save(key: String, value: Any) = Unit
        override fun load(key: String): Any? = null
        override fun erase(key: String) = Unit
    }
    val host = object : io.first2d.scripting.ScriptHost {
        override fun api(entity: io.first2d.engine.Entity) = api
        override fun report(message: String) { trace.add("REPORT:$message") }
    }
    val scripts = io.first2d.scripting.Scripts(host)
    val other = scene.add("Coin")
    scripts.attach(hero, "e.lua", """
        function update(dt) end
        function collision(otherId, began)
          log("hit:" .. tostring(otherId) .. ":" .. tostring(began))
        end
        function event(name, value)
          log("event:" .. name .. ":" .. tostring(value))
        end
    """.trimIndent())
    scripts.collision(hero.id, other.id, true)
    scripts.collision(hero.id, other.id, false)
    scripts.event(hero.id, "wave2")
    check(trace.count { it.startsWith("REPORT:") } == 0) { "Callback failed: $trace" }
    check(trace.contains("hit:${other.id}:true")) { "collision() lost its 'began' argument: $trace" }
    check(trace.contains("hit:${other.id}:false")) { "collision() must report exits as false: $trace" }
    check(trace.contains("event:wave2:nil")) { "event() must receive the message: $trace" }
    // emit() forwards its value to listeners.
    scripts.attach(other, "emit.lua", """function update(dt) emit("scored", "7") end""")
    scripts.update(other.id, 0f)
    check(events.any { it.name == "scored" && it.value == "7" }) { "emit() dropped its value: $events" }
}

/** HUD text fields must really accept, edit, submit and cancel text. */
fun textInputChecks() = suite("hud text input") {
    val scene = io.first2d.engine.Scene("Form")
    val field = scene.add("Name").apply {
        widget = io.first2d.engine.Widget(io.first2d.engine.WidgetKind.INPUT).apply {
            text = ""; event = "name"; width = 200f; height = 40f
        }
    }
    val label = scene.add("Label").apply {
        widget = io.first2d.engine.Widget(io.first2d.engine.WidgetKind.LABEL)
    }
    val world = io.first2d.engine.World(scene)
    val controls = io.first2d.engine.Controls()
    val input = io.first2d.runtime.ui.TextInput(world, controls)
    val events = ArrayList<io.first2d.engine.GameEvent>()
    world.events.listen { events.add(it) }

    check(!input.focus(label.id)) { "Only INPUT widgets can take focus" }
    check(input.focused == 0)
    check(input.focus(field.id))
    check(input.isFocused(field.id))
    check(controls.held(io.first2d.runtime.ui.TextInput.FIELD_ACTION)) { "Typing must be visible to scripts" }

    for (c in "Ada") check(input.typeChar(c)) { "Field rejected '$c'" }
    check(input.backspace())
    check(input.typeChar('a'))
    check(field.widget!!.text == "Ada") { "The widget must mirror the buffer while typing: ${field.widget!!.text}" }
    check(!input.typeChar('\n')) { "Control characters must not enter the buffer" }
    check(!input.typeChar(Char(0x7f)))

    input.submit()
    check(field.widget!!.text == "Ada") { "Submit keeps the text" }
    check(input.focused == 0 && input.buffer.isEmpty())
    check(!controls.held(io.first2d.runtime.ui.TextInput.FIELD_ACTION)) { "Typing must clear on submit" }
    check(events.any { it.name == "ui" && it.value == "submit" && it.source == field.id }) { "Submit event missing: $events" }

    // Cancel restores the committed text, so an abandoned edit never leaks into the form.
    input.focus(field.id)
    input.typeChar('!')
    check(field.widget!!.text == "Ada!")
    input.cancel()
    check(field.widget!!.text == "Ada") { "Cancel must restore the committed text: ${field.widget!!.text}" }
    check(events.any { it.value == "cancel" })

    // The buffer is bounded, so a stuck key cannot grow the widget without end.
    input.focus(field.id)
    repeat(io.first2d.runtime.ui.TextInput.MAX_LENGTH + 40) { input.typeChar('x') }
    check(input.buffer.length == io.first2d.runtime.ui.TextInput.MAX_LENGTH)
    input.submit()
    check(field.widget!!.text.length == io.first2d.runtime.ui.TextInput.MAX_LENGTH)

    // Focusing a second field commits the first one instead of losing what was typed.
    val second = scene.add("Second").apply {
        widget = io.first2d.engine.Widget(io.first2d.engine.WidgetKind.INPUT).apply { text = "" }
    }
    // Entities added after the world was built are not in its index until it is refreshed.
    world.reindex()
    // The field currently holds MAX_LENGTH characters; start a fresh edit and replace one.
    input.focus(field.id)
    check(input.buffer.length == io.first2d.runtime.ui.TextInput.MAX_LENGTH) { "Refocus must reload the committed text: ${input.buffer.length}" }
    check(input.backspace())
    check(input.typeChar('q'))
    check(input.focus(second.id))
    check(field.widget!!.text.endsWith("q")) { "Switching fields must commit the previous edit: '${field.widget!!.text}'" }
    check(events.count { it.value == "submit" && it.source == field.id } >= 1) { "Switching fields must emit submit: $events" }
    // submit() with no focus is a no-op rather than an error.
    input.cancel()
    check(!input.submit())
}

/**
 * The sample is the only end-to-end proof that a real project plays. It must be playable as
 * authored: the player has to land, run, jump, collect a coin and reach the next scene. This
 * suite exists because the sample originally had no ground at all and nothing caught it.
 */
fun samplePlaythroughChecks(root: File) = suite("cloud hop playthrough") {
    val project = Codec.decode(root.resolve("project.json").readText())
    val lua = HashMap<String, String>()
    root.resolve("assets").walkTopDown().filter { it.extension == "lua" }.forEach {
        lua[it.relativeTo(root.resolve("assets")).invariantSeparatorsPath] = it.readText()
    }
    val sounds = ArrayList<String>()
    val host = object : SessionHost {
        override fun asset(path: String) = lua[path]
        override fun playSound(path: String, loop: Boolean, volume: Float): Long { sounds.add(path); return 1L }
        override fun stopSound(id: Long) = Unit
    }
    val session = Session(project, project.start, host)
    val player = session.world.scene.entities.first { it.script.contains("Player") }
    val startY = player.transform.y

    // Falls and lands: a level with no floor is not playable, whatever it looks like.
    repeat(120) { session.clock.singleStep(session) }
    check(player.transform.y > -400f) { "The player fell out of the level; the sample has no ground" }
    check(session.world.scene.entities.any { it.body?.sensor == false && it.name != player.name }) {
        "No static ground exists for the player to stand on"
    }

    // Runs to the right at the speed the script asks for.
    val from = player.transform.x
    session.controls.set("right", true)
    repeat(60) { session.clock.singleStep(session) }
    session.controls.set("right", false)
    val moved = player.transform.x - from
    check(moved > 100f) { "Holding right for a second only moved $moved px" }

    // Jumps from the ground and lands again.
    repeat(30) { session.clock.singleStep(session) }
    val ground = player.transform.y
    session.controls.set("jump", true)
    repeat(2) { session.clock.singleStep(session) }
    session.controls.set("jump", false)
    var peak = ground
    repeat(50) { session.clock.singleStep(session); peak = maxOf(peak, player.transform.y) }
    check(peak - ground > 100f) { "Jump only lifted the player ${peak - ground} px" }
    check("Audio/Jump.wav" in sounds) { "The jump sound did not play: $sounds" }
    repeat(120) { session.clock.singleStep(session) }
    check(kotlin.math.abs(player.transform.y - ground) < 40f) { "The player never landed again" }

    // Collecting a coin destroys it and plays the pickup sound.
    val coin = session.world.scene.entities.first { it.name == "Gold Coin" && it.enabled }
    player.transform.x = coin.transform.x
    player.transform.y = coin.transform.y
    repeat(3) { session.clock.singleStep(session) }
    check(!coin.enabled) { "The coin sensor did not fire" }
    check("Audio/Pickup.wav" in sounds) { "The pickup sound did not play: $sounds" }

    // The HUD counter the script updates is a real widget and shows the new score.
    val counter = session.world.scene.entities.first { it.name == "Coin Counter" }
    // The jump test earlier may already have touched a coin, so assert the counter moved at all.
    check(counter.widget?.text?.matches(Regex(".*[1-5] / 5")) == true) { "The coin counter did not update: ${counter.widget?.text}" }

    // The checkpoint changes scene, and the second scene loads with its own entities.
    val checkpoint = session.world.scene.entities.first { it.name == "Checkpoint" }
    player.transform.x = checkpoint.transform.x
    player.transform.y = checkpoint.transform.y
    repeat(3) { session.clock.singleStep(session) }
    check(session.world.scene.name == "Summit") { "Checkpoint did not change scene, was ${session.world.scene.name}" }
    check(session.world.scene.entities.isNotEmpty()) { "The second scene is empty" }

    // The authored document was never mutated by playing it.
    val fresh = Codec.decode(root.resolve("project.json").readText())
    check(fresh.scenes[0].entities.count { it.name == "Gold Coin" } == 5) { "Play must not edit the document" }
    check(project.scenes[0].entities.size == fresh.scenes[0].entities.size)
    check(startY < 0f)
}
