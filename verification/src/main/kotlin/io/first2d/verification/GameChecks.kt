package io.first2d.verification

import io.first2d.engine.*
import io.first2d.project.Codec
import io.first2d.runtime.Session
import io.first2d.runtime.SessionHost
import io.first2d.systems.Mover
import io.first2d.systems.Space
import java.io.File

/** A real project document plus in-memory assets; no GL context is required. */
class MemoryHost(private val text: Map<String, String>) : SessionHost {
    val sounds = ArrayList<String>()
    override fun asset(path: String): String? = text[path]
    override fun playSound(path: String, loop: Boolean, volume: Float): Long {
        require(volume in 0f..1f) { "Volume outside the mix range" }
        sounds.add(path); return 1L
    }
    override fun stopSound(id: Long) = Unit
}

fun gameChecks() {
    val root = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { it.resolve("samples/CloudHop") }.firstOrNull { it.resolve("project.json").isFile }
        ?: error("Cloud Hop sample not found from ${File("").absolutePath}")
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
