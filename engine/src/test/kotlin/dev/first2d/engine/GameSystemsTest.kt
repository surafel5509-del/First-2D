package dev.first2d.engine

import dev.first2d.engine.behaviour.*
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Game
import dev.first2d.engine.core.Point
import dev.first2d.engine.input.Button
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.Command
import dev.first2d.engine.script.Condition
import dev.first2d.engine.script.Event
import dev.first2d.engine.script.Signal
import dev.first2d.engine.sprite.Sprite
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.test.*

/** The systems runtime as a whole: every test drives [Game.frame] at 60 Hz, two fixed steps per frame. */
class GameSystemsTest {
    private val clocks = IdentityHashMap<Game, Long>()

    /** Advances [frames] display frames on a per-game clock; the first call only sets the baseline. */
    private fun tick(game: Game, frames: Int) {
        var now = clocks[game] ?: 0L
        game.frame(now)
        repeat(frames) { now += 16_666_667L; game.frame(now) }
        clocks[game] = now
    }

    private fun hero(x: Float = 100f, y: Float = 520f) = GameObject("Player", Transform(x, y, 40f, 40f), Sprite("pilot"), Role.PLAYER)

    private fun assertPoint(expected: Point, actual: Point, message: String? = null, tolerance: Float = .001f) {
        assertEquals(expected.x, actual.x, tolerance, message); assertEquals(expected.y, actual.y, tolerance, message)
    }

    private fun crate(name: String, x: Float, y: Float, size: Float = 40f, extra: List<Behaviour> = emptyList()) =
        GameObject(name, Transform(x, y, size, size), Sprite("crate"), behaviours = listOf(RigidBody()) + extra)

    /** A solid floor whose top edge is at [y]: camera tests need a player that stands still. */
    private fun ground(y: Float) = GameObject("Ground", Transform(960f, y + 20f, 1920f, 40f), Sprite("brick"), Role.SOLID)

    @Test fun rigidCratesFallRestOnTheWorldFloorAndCanBePushed() {
        val player = hero()
        val crate = crate("Crate", 300f, 100f)
        val game = Game(listOf(Scene(objects = listOf(player, crate))), 0)
        assertNull(game.error)
        assertEquals(5, game.bodyCount, "one crate and four world edges")
        assertTrue(game.rigidContacts().isEmpty(), "nothing has touched anything yet")
        assertEquals(crate.transform, game.poseOf(crate), "the solver has not stepped")
        tick(game, 180)
        assertEquals(300f, game.poseOf(crate).x, .01f); assertEquals(520f, game.poseOf(crate).y, .5f, "rests on the world floor")
        assertTrue(abs(game.poseOf(crate).rotation) < .5f, "a flat crate must not tip")
        assertTrue(game.rigidContacts().isEmpty(), "terrain contacts are not reported with object IDs")
        val hit = game.ray(Point(0f, 520f), Point(960f, 520f))!!
        assertEquals(crate.id, hit.id); assertEquals(280f, hit.point.x, .01f, "the crate's left face")
        assertEquals(.2917f, hit.fraction, .001f)
        assertNull(game.ray(Point(0f, 300f), Point(960f, 300f)), "nothing else is in the way")
        assertPoint(Point(-1f, 0f), hit.normal, "the solver leaves a landing tilt of a few hundredths of a degree", .001f)

        assertTrue(game.burst("sparks", Point(300f, 500f), 5)); assertEquals(5, game.particles.count)
        assertFalse(game.burst("wobble", Point.ZERO, 5)); assertEquals(5, game.particles.count, "an unknown kind emits nothing")
        assertTrue(game.burst(" Snow ", Point.ZERO, 500)); assertEquals(69, game.particles.count, "a burst is capped at 64 specks")

        game.input.key(Button.RIGHT, true)
        tick(game, 30)
        assertEquals(259f, game.poseOf(player).x, .01f, "sixty steps to a pixel")
        assertEquals(300f, game.poseOf(crate).x, .01f, "not reached yet")
        tick(game, 60)
        assertEquals(40f, game.poseOf(crate).x - game.poseOf(player).x, 3f, "the player keeps a crate's width away")
        assertTrue(game.poseOf(crate).x > 500f, "dragged along at the player's pace: ${game.poseOf(crate).x}")
        assertEquals(520f, game.poseOf(crate).y, .5f)
        game.input.key(Button.RIGHT, false)
        val released = game.poseOf(crate).x
        val pushedBy = game.poseOf(player).x
        tick(game, 90)
        val stopped = game.poseOf(crate).x
        tick(game, 30)
        assertEquals(stopped, game.poseOf(crate).x, "friction stops the crate")
        assertTrue(stopped - released > 60f && stopped - released < 120f, "and it slides on for a while: ${stopped - released}")
        assertEquals(pushedBy, game.poseOf(player).x, .001f, "the player stops with the input")
    }

    @Test fun stackedCratesSettleIntoATowerAndRenderBetweenSteps() {
        val player = hero()
        val lower = crate("Lower", 300f, 480f)
        val upper = crate("Upper", 300f, 440f)
        val game = Game(listOf(Scene(objects = listOf(player, lower, upper))), 0)
        assertEquals(6, game.bodyCount)
        tick(game, 10)
        val before = game.displayed(lower, 0f)!!.transform
        val middle = game.displayed(lower, .5f)!!.transform
        val after = game.displayed(lower, 1f)!!.transform
        assertTrue(before.y < middle.y && middle.y < after.y, "falling: $before $middle $after")
        assertEquals(1.36f, after.y - before.y, .2f, "one step of fall at 163 units per second")
        assertEquals((before.y + after.y) / 2, middle.y, .01f, "half a step between them")
        assertEquals(game.poseOf(lower), after); assertEquals(game.poseOf(lower), game.displayed(lower)!!.transform)
        assertTrue(game.alpha in 0f..0.01f, "forty nanoseconds into the next step: ${game.alpha}")
        assertEquals(300f, before.x, .001f)
        tick(game, 230)
        assertEquals(520f, game.poseOf(lower).y, .5f, "the lower crate on the floor"); assertEquals(480f, game.poseOf(upper).y, .5f, "the upper on the lower")
        assertEquals(300f, game.poseOf(lower).x, .5f); assertEquals(300f, game.poseOf(upper).x, .5f, "a landing impact may offset a crate by a fraction of a pixel")
        assertTrue(abs(game.poseOf(upper).rotation) < .5f && abs(game.poseOf(lower).rotation) < .5f, "the tower stands upright")
        val settled = game.poseOf(lower)
        tick(game, 120)
        assertEquals(settled, game.poseOf(lower), "the stack sleeps instead of creeping")
        val pair = game.rigidContacts().single()
        assertEquals(setOf(lower.id, upper.id), setOf(pair.first, pair.second))
        // Pair order follows the sweep, so read the normal in the direction lower -> upper.
        val up = if (pair.first == lower.id) pair.normal else pair.normal * -1f
        assertPoint(Point(0f, -1f), up, "the upper crate rests on the lower", .01f)
        assertTrue(pair.points >= 1); assertTrue(pair.penetration > 0f)
    }

    @Test fun lightsTextsAndSensorsFollowTheDisplayedObjects() {
        val player = hero()
        val coin = GameObject("Coin", Transform(700f, 100f, 24f, 24f), Sprite("gem"), Role.PICKUP, id = "coin")
        val torch = GameObject("Torch", Transform(400f, 300f, 20f, 40f), Sprite("torch"), behaviours = listOf(Light(radius = 150f, dx = 10f, dy = -10f)))
        val sign = GameObject("Sign", Transform(500f, 200f, 40f, 40f), Sprite("sign"), behaviours = listOf(Text("Hello")))
        val ghost = GameObject("Ghost", Transform(600f, 400f, 40f, 40f), Sprite("sign"), visible = false, behaviours = listOf(Text("Boo"), Light(radius = 100f)))
        val beacon = GameObject("Beacon", Transform(130f, 520f, 40f, 40f), Sprite("flag"), Role.BEACON)
        val game = Game(listOf(Scene(objects = listOf(player, coin, torch, sign, ghost, beacon))), 0)
        assertNull(game.error)
        assertEquals(1, game.total)
        val light = game.lights().single()
        assertPoint(Point(410f, 290f), light.center, "offset from its object"); assertEquals(150f, light.radius); assertEquals(1f, light.intensity)
        val text = game.texts().single()
        assertEquals("Hello", text.second.value); assertEquals(game.poseOf(sign), text.first)
        assertSame(torch, game.displayed(torch)); assertSame(torch.transform, game.poseOf(torch), "static objects keep their authored pose")
        assertNull(game.displayed(ghost), "hidden objects are not displayed")
        assertFalse(game.touching(beacon.id)); assertNull(game.checkpoint); assertEquals("", game.notice)
        tick(game, 8)
        assertTrue(game.touching(beacon.id)); assertEquals(beacon.id, game.checkpoint); assertEquals("Checkpoint reached", game.notice)
        tick(game, 80)
        assertEquals("", game.notice, "the message expires"); assertTrue(game.touching(beacon.id), "still standing on it")
        assertPoint(Point(100f, 520f), game.poseOf(player).position, "the beacon is not a hazard")

        val id = game.instantiate("coin", 500f, 300f)!!
        assertEquals("coin#1", id); assertEquals(2, game.total)
        assertTrue(game.renderObjects().any { it.id == id }); assertEquals(game.objects.size + 1, game.renderObjects().size)
        assertEquals(game.objects, game.renderObjects().dropLast(1), "instances are appended, never mixed into the authored list")
        assertNull(game.instantiate("coin", 2000f, 300f), "outside the world"); assertNull(game.instantiate("coin", 100f, Float.NaN))
        assertNull(game.instantiate("missing", 100f, 100f), "unknown source"); assertNull(game.instantiate(id, 100f, 100f), "instances are not sources")
        repeat(63) { assertNotNull(game.instantiate("coin", 300f + it * 8f, 300f), "slot $it") }
        assertEquals(64, game.instances.size); assertEquals(Game.MAX_INSTANCES, 64); assertEquals(65, game.total)
        assertNull(game.instantiate("coin", 100f, 300f), "the pool is full")
        assertTrue(game.destroy("coin#5")); assertFalse(game.destroy("coin#5"))
        assertEquals(63, game.instances.size); assertEquals(64, game.total)
        assertEquals("coin#65", game.instantiate("coin", 100f, 300f), "a freed slot is reused, the serial is not")
        assertFalse(game.destroy(coin.id), "authored objects are hidden, not destroyed")
        assertEquals(coin.transform, game.poseOf(coin)); assertEquals(65, game.total)
    }

    @Test fun pursuersShareTheNavigationGridAndDetourAroundWalls() {
        val player = GameObject("Player", Transform(860f, 270f, 40f, 40f), Sprite("pilot"), Role.PLAYER)
        val hunter = GameObject("Hunter", Transform(100f, 270f, 40f, 40f), Sprite("pilot"), behaviours = listOf(Chase(radius = 900f, speed = 100f, repath = .5f)))
        val far = GameObject("Far", Transform(100f, 500f, 40f, 40f), Sprite("pilot"), behaviours = listOf(Chase(radius = 100f)))
        val wall = GameObject("Wall", Transform(480f, 270f, 64f, 372f), Sprite("brick"), Role.BLOCK)
        val game = Game(listOf(Scene(objects = listOf(player, hunter, far, wall), world = World(topDown = true))), 0)
        assertNull(game.error)
        assertNotNull(game.navigation()); assertSame(game.navigation(), game.navigation(), "built once per scene")
        val route = game.path(Point(100f, 270f), Point(860f, 270f))
        assertTrue(route.isNotEmpty()); assertEquals(Point(860f, 270f), route.last())
        assertTrue(game.path(Point(100f, 270f), Point(5000f, 270f)).isEmpty(), "outside the world")
        val block = wall.transform.bounds
        repeat(600) {
            tick(game, 1)
            assertFalse(block.contains(game.poseOf(hunter).position), "inside the wall at ${game.poseOf(hunter).position}")
        }
        assertTrue(game.poseOf(hunter).position.distanceTo(player.transform.position) < 2f, "reached the player: ${game.poseOf(hunter).position}")
        assertTrue(game.poseOf(hunter).rotation.isFinite())
        assertEquals(far.transform, game.poseOf(far), "out of range: holds its authored pose")
        assertPoint(Point(860f, 270f), game.poseOf(player).position, "the player never moved")
        assertSame(hunter, game.scene.objects.first { it.id == hunter.id }, "pursuit never edits the scene")
    }

    @Test fun cameraTracksThePlayerAndInterpolatesBetweenSteps() {
        val player = GameObject("Player", Transform(900f, 540f, 40f, 40f), Sprite("pilot"), Role.PLAYER)
        val world = World(1920, 1080)
        val game = Game(listOf(Scene(objects = listOf(player, ground(560f)), world = world)), 0)
        assertEquals(world.window(Point(900f, 540f)), game.window)
        assertEquals(Box(420f, 270f, 960f, 540f), game.window)
        tick(game, 10)
        assertEquals(game.poseOf(player).x - 480f, game.window.x, .001f)
        assertEquals(game.window, game.windowAt(game.alpha))
        game.input.key(Button.LEFT, true)
        tick(game, 1)
        val newest = game.window
        val before = game.windowAt(0f)
        val middle = game.windowAt(.5f)
        assertTrue(newest.x < middle.x && middle.x < before.x, "walking left: newest, middle, oldest = $newest $middle $before")
        assertEquals(318f / 120f, before.x - newest.x, .01f, "one fixed step of travel")
        assertEquals((before.x + newest.x) / 2, middle.x, .001f)
        assertEquals(270f, newest.y, .001f)
        assertEquals(before, game.windowAt(-1f), "alpha is clamped below"); assertEquals(newest, game.windowAt(2f), "and above")
        assertEquals(game.poseOf(player), game.displayed(player)!!.transform)
        assertEquals(318f / 120f, game.displayed(player, 0f)!!.transform.x - game.poseOf(player).x, .01f, "the previous step's pose")
        tick(game, 240)
        assertEquals(20f, game.poseOf(player).x, .001f, "stopped at the world's left edge")
        assertEquals(Box(0f, 270f, 960f, 540f), game.window, "the window clamps to the world")
        assertEquals(game.window, game.windowAt(0f), "and no longer moves")
    }

    @Test fun deadZoneCameraHoldsUntilThePlayerLeavesTheZone() {
        val player = GameObject("Player", Transform(900f, 540f, 40f, 40f), Sprite("pilot"), Role.PLAYER)
        val world = World(1920, 1080, camera = CameraSettings(deadZoneWidth = 200))
        val game = Game(listOf(Scene(objects = listOf(player, ground(560f)), world = world)), 0)
        val home = Box(420f, 270f, 960f, 540f)
        assertEquals(home, game.window)
        game.input.key(Button.RIGHT, true)
        tick(game, 10)
        assertEquals(home, game.window, "53 units to the right still fit the 200 unit zone")
        tick(game, 60)
        assertEquals(game.poseOf(player).x - 100f, game.window.cx, .001f, "the zone's right edge tracks the player")
        assertEquals(270f, game.window.y, .001f)
        game.input.key(Button.RIGHT, false); game.input.key(Button.LEFT, true)
        val held = game.window
        tick(game, 10)
        assertEquals(held, game.window, "walking back into the zone does not drag the view")
        tick(game, 80)
        assertTrue(game.window.cx < held.cx, "leaving on the left follows again")
    }

    @Test fun shakeJittersTheWindowAndZoomEasesThroughSettings() {
        val player = GameObject("Player", Transform(900f, 540f, 40f, 40f), Sprite("pilot"), Role.PLAYER)
        val game = Game(listOf(Scene(objects = listOf(player, ground(560f)), world = World(1920, 1080))), 0)
        val settled = Box(420f, 270f, 960f, 540f)
        assertEquals(settled, game.window)
        game.shake(30f, .5f); game.shake(Float.NaN, 1f); game.shake(10f, 0f)
        assertTrue(game.camera.shaking)
        var jittered = false
        repeat(30) { tick(game, 1); if (game.window != settled) jittered = true }
        assertTrue(jittered, "the window moved during the shake")
        assertFalse(game.camera.shaking)
        tick(game, 60)
        assertEquals(settled, game.window, "and settles back exactly")

        game.zoomTo(3f, 0f)
        assertEquals(3f, game.camera.zoom, .0001f)
        tick(game, 1)
        assertEquals(Box(740f, 450f, 320f, 180f), game.window, "3x shows a third of the stage")
        game.zoomTo(10f, 0f); assertEquals(3f, game.camera.zoom, .0001f, "clamped to the authoring range")
        game.zoomTo(.5f, 0f); tick(game, 1)
        assertEquals(Box(0f, 0f, 1920f, 1080f), game.window, "half zoom shows the whole world")
        game.zoomTo(1f, 1f)
        tick(game, 30)
        assertTrue(game.camera.zoom > .9f && game.camera.zoom < 1f, "half way through the ease: ${game.camera.zoom}")
        assertTrue(game.window.w > 960f && game.window.w < 1920f, "a window between the two")
        tick(game, 30)
        assertEquals(1f, game.camera.zoom, .0001f); assertEquals(settled, game.window)
    }

    @Test fun moversCarryTheirChildrenAndPatrolsRunOnce() {
        val player = hero()
        val mover = GameObject("Mover", Transform(100f, 100f, 40f, 40f), Sprite("lift"), components = Components(dx = 60, periodMs = 1000))
        val child = GameObject("Child", Transform(0f, 10f, 20f, 20f), Sprite("lamp"), parentId = mover.id)
        val guard = GameObject("Guard", Transform(100f, 300f, 40f, 40f), Sprite("pilot"),
            behaviours = listOf(Patrol(listOf(PatrolWaypoint(200f, 0f)), speed = 200f, mode = PatrolMode.ONCE)))
        val crate = crate("Crate", 300f, 100f, extra = listOf(Patrol(listOf(PatrolWaypoint(200f, 0f)), speed = 200f)))
        val game = Game(listOf(Scene(objects = listOf(player, mover, child, guard, crate))), 0)
        assertNull(game.error)
        tick(game, 30)
        // Poses are evaluated a fraction of a step behind (render interpolation), hence the loose bounds.
        assertTrue(game.poseOf(mover).x > 159.5f, "half way through the cycle the mover has travelled: ${game.poseOf(mover)}")
        assertEquals(110f, game.poseOf(child).y, .001f, "the child rides along at its offset")
        assertTrue(game.poseOf(child).x > 159.5f, "and inherits the parent's travel")
        assertEquals(game.poseOf(child), game.displayed(child)!!.transform)
        assertTrue(game.poseOf(guard).x in 198f..200f, "half way to the waypoint: ${game.poseOf(guard)}")
        assertEquals(300f, game.poseOf(crate).x, .01f, "the solver owns a rigid body's pose; its patrol is ignored")
        assertTrue(game.poseOf(crate).y > 150f, "and it still falls")
        tick(game, 30)
        assertTrue(game.poseOf(mover).x < 100.5f && game.poseOf(child).x < 100.5f, "back where the cycle started")
        assertEquals(300f, game.poseOf(guard).x, .5f, "arrived at the waypoint")
        tick(game, 90)
        assertEquals(300f, game.poseOf(guard).x, .001f, "ONCE holds the last waypoint")
        assertTrue(game.poseOf(mover).x > 159.5f && game.poseOf(child).x > 159.5f, "the mover keeps cycling")
        assertEquals(300f, game.poseOf(crate).x, .01f)
    }

    @Test fun aParentedPlayerIsAnActionablePlayError() {
        val parent = GameObject("Carrier", Transform(400f, 300f, 100f, 100f), Sprite("lift"))
        val player = GameObject("Player", Transform(400f, 300f, 40f, 40f), Sprite("pilot"), Role.PLAYER, parentId = parent.id)
        val game = Game(listOf(Scene(objects = listOf(parent, player))), 0)
        assertEquals(Game.Status.ERROR, game.status)
        assertTrue(game.error!!.contains("root"), game.error)
        assertEquals(0L, game.ticks)
        tick(game, 5)
        assertEquals(0L, game.ticks, "an errored scene never steps")
    }

    @Test fun saveDataLoadsOnceAndSurvivesRestartsButNotCorruption() {
        val player = hero()
        val game = Game(listOf(Scene(objects = listOf(player))), 0, saved = "first2d-save:1\ncoins=n:5\nopen=b:1\n")
        assertEquals(5f, game.save.number("coins"), .0001f); assertTrue(game.save.flag("open")); assertFalse(game.save.modified)
        assertTrue(game.save.setNumber("gems", 2f)); assertEquals(2f, game.save.number("gems"), .0001f); assertTrue(game.save.modified)
        val saved = game.saved()
        assertTrue(saved.startsWith("first2d-save:1\n")); assertTrue(saved.contains("coins=n:5"), "stored values round-trip verbatim"); assertTrue(saved.contains("gems=n:2.0"))
        assertTrue(saved.contains("open=b:1"))
        assertFalse(game.save.modified, "the host acknowledged the snapshot")
        game.restart()
        assertEquals(2f, game.save.number("gems"), .0001f, "restart keeps the save"); assertEquals(5f, game.save.number("coins"), .0001f)
        assertFalse(game.save.setNumber("nan", Float.NaN)); assertFalse(game.save.setNumber("Bad Key", 1f))
        assertEquals("", game.save.text("missing"))
        val corrupt = Game(listOf(Scene(objects = listOf(player))), 0, saved = "junk")
        assertEquals(0, corrupt.save.data.size); assertEquals("first2d-save:1\n", corrupt.saved())
        val broken = Game(listOf(Scene(objects = listOf(player))), 0, saved = "first2d-save:1\ncoins=5\n")
        assertEquals(0, broken.save.data.size, "a malformed entry discards the blob")
        assertNull(game.error)
    }

    @Test fun profilerAccountsEveryStepBySystemAndResetsOnRestart() {
        val player = hero()
        val game = Game(listOf(Scene(objects = listOf(player))), 0)
        assertEquals(0L, game.profiler.frames)
        tick(game, 60)
        assertEquals(120L, game.profiler.frames, "one measurement per fixed step")
        assertEquals(listOf("scripts", "pursuit", "physics", "player", "tweens", "effects", "sensors", "camera"), game.profiler.entries().map { it.name })
        assertTrue(game.profiler.entries().all { it.lastMs >= 0f && it.meanMs >= 0f })
        assertTrue(game.profiler.frameNanos >= 0L)
        game.pause()
        tick(game, 10)
        assertEquals(120L, game.profiler.frames, "paused frames do not simulate")
        game.resume()
        tick(game, 10)
        assertEquals(140L, game.profiler.frames)
        game.restart()
        assertEquals(0L, game.profiler.frames); assertEquals(0L, game.profiler.frameNanos)
        assertTrue(game.profiler.entries().all { it.lastMs == 0f && it.peakMs == 0f }, "names survive a reset; their samples do not")
    }

    @Test fun signalsAddTheirOwnProfilerSectionAndFireOnSimulationTime() {
        val player = hero()
        val scene = Scene(objects = listOf(player), signals = listOf(Signal(Event.AFTER, Condition.ALWAYS, Command.MESSAGE, "hi")))
        val game = Game(listOf(scene), 0)
        assertEquals("", game.notice)
        tick(game, 59)
        assertEquals("", game.notice, "not yet a second of simulation time")
        tick(game, 2)
        assertEquals("hi", game.notice)
        assertEquals(listOf("scripts", "pursuit", "physics", "player", "tweens", "effects", "sensors", "signals", "camera"), game.profiler.entries().map { it.name })
    }
}
