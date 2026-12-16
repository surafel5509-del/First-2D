package dev.first2d.engine

import dev.first2d.engine.audio.Cue
import dev.first2d.engine.audio.GameAudio
import dev.first2d.engine.behaviour.RigidBody
import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Game
import dev.first2d.engine.input.Button
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import java.util.IdentityHashMap
import kotlin.test.*

/** The expanded `game.*` / `save.*` surface, driven through the real runtime so every call is validated end to end. */
class LuaApiTest {
    private val clocks = IdentityHashMap<Game, Long>()

    private fun tick(game: Game, frames: Int) {
        var now = clocks[game] ?: 0L
        game.frame(now)
        repeat(frames) { now += 16_666_667L; game.frame(now) }
        clocks[game] = now
    }

    private class FakeAudio : GameAudio {
        val played = ArrayList<Pair<String, Float>>()
        val cues = ArrayList<Cue>()
        override fun trigger(cue: Cue) { cues += cue }
        override fun play(path: String, volume: Float) { played += path to volume }
        override fun pause() = Unit
        override fun resume() = Unit
        override fun stop() = Unit
    }

    private fun hero(x: Float = 100f, y: Float = 520f) = GameObject("Player", Transform(x, y, 40f, 40f), Sprite("pilot"), Role.PLAYER, id = "player")

    private fun gate(x: Float = 300f, y: Float = 100f) = GameObject("Gate", Transform(x, y, 40f, 40f), Sprite("gate"), id = "gate")

    private fun beacon() = GameObject("Beacon", Transform(160f, 520f, 40f, 40f), Sprite("flag"), Role.BEACON, id = "beacon")

    /** A running scene with the player, any [extra] objects and a Lua chunk; ids are fixed so scripts can name them. */
    private fun play(lua: String, vararg extra: GameObject, world: World = World(), audio: GameAudio? = null, x: Float = 100f, y: Float = 520f): Game {
        val objects = listOf(hero(x, y)) + extra
        return Game(listOf(Scene(objects = objects, world = world, luaScript = lua.trimIndent())), 0, audio)
    }

    @Test fun timersFireInSimulationTimeAndCanBeCancelled() {
        val game = play("""
            function on_start()
                game.after(0.25, function() game.log("once") end)
                local id = game.every(0.5, function() game.log("tick") end)
                game.after(0.75, function() game.log("cancel:" .. tostring(game.cancel_timer(id))) end)
                game.log("repeat:" .. tostring(game.cancel_timer(99)))
            end
        """)
        assertNull(game.error)
        assertEquals(listOf("repeat:false"), game.luaLog)
        tick(game, 15)
        assertEquals(listOf("repeat:false", "once"), game.luaLog, "a quarter of a second in")
        tick(game, 15)
        assertEquals(listOf("repeat:false", "once", "tick"), game.luaLog, "the repeat timer shares the same due time and fires in registration order")
        tick(game, 15)
        assertEquals("cancel:true", game.luaLog.last(), "the cancel timer is due three quarters in")
        tick(game, 45)
        assertEquals(4, game.luaLog.size, "the repeat timer is gone")
    }

    @Test fun tweensMoveObjectsKeepTheirEndValueAndReportCompletion() {
        val game = play("""
            function on_start()
                local h = game.tween("gate", "x", 400, 1, "linear", 1, false, 0, function() game.log("arrived") end)
                game.log("handle:" .. h)
                game.tween("gate", "opacity", 0, 0.5)
                game.log("player:" .. tostring(game.tween("player", "x", 0, 1)))
                game.log("missing:" .. tostring(game.tween("nobody", "x", 0, 1)))
            end
        """, gate())
        assertEquals(listOf("handle:1", "player:nil", "missing:nil"), game.luaLog, "the player and unknown ids refuse tweens")
        tick(game, 15)
        assertEquals(.5f, game.displayed(game.objects[1])!!.sprite.opacity, .001f, "the opacity tween fades")
        assertEquals(325f, game.poseOf(game.objects[1]).x, .1f, "linear: a quarter of the way")
        tick(game, 15)
        assertEquals(350f, game.poseOf(game.objects[1]).x, .1f, "linear: half way")
        tick(game, 32)
        assertEquals(400f, game.poseOf(game.objects[1]).x, .01f)
        assertEquals(listOf("handle:1", "player:nil", "missing:nil", "arrived"), game.luaLog)
        tick(game, 30)
        assertEquals(400f, game.poseOf(game.objects[1]).x, .01f, "a finished tween keeps its end value")
        assertEquals(0f, game.displayed(game.objects[1])!!.sprite.opacity, .001f, "so does a finished fade")
    }

    @Test fun opacityAndScaleTweensStartFromTheValueOnScreen() {
        val faint = GameObject("Gate", Transform(300f, 100f, 40f, 40f), Sprite("gate", opacity = .5f), id = "gate")
        val game = play("""
            function on_start()
                game.tween("gate", "opacity", 1, 1, "linear")
                game.tween("gate", "scale", 2, 1, "linear")
                -- Both have finished by then: the next pair must continue from what is on screen.
                game.after(1.1, function()
                    fade = game.tween("gate", "opacity", 0, 1, "linear")
                    game.tween("gate", "scale", 3, 1, "linear")
                end)
                game.after(1.7, function() game.cancel_tween(fade) end)
            end
        """, faint)
        assertNull(game.error)
        tick(game, 30)
        assertEquals(.75f, game.displayed(game.objects[1])!!.sprite.opacity, .001f, "fades from the authored 0.5, not from 1")
        assertEquals(60f, game.displayed(game.objects[1])!!.transform.width, .1f, "grows from the authored size")
        tick(game, 30)
        assertEquals(1f, game.displayed(game.objects[1])!!.sprite.opacity, .001f)
        assertEquals(80f, game.displayed(game.objects[1])!!.transform.width, .01f)
        tick(game, 36)
        assertEquals(.5f, game.displayed(game.objects[1])!!.sprite.opacity, .02f, "the second fade starts from 1, where the first ended")
        assertEquals(100f, game.displayed(game.objects[1])!!.transform.width, 2f, "the second growth starts from twice the size, not from 1")
        tick(game, 7)
        assertEquals(1f, game.displayed(game.objects[1])!!.sprite.opacity, .001f, "a cancelled tween falls back to the last value a finished one left")
        assertEquals(105f, game.displayed(game.objects[1])!!.transform.width, 1f, "and leaves the other channel running")
    }

    @Test fun tweenChannelsCanBeCancelledAndScaled() {
        val game = play("""
            function on_start()
                local a = game.tween("gate", "y", 200, 1)
                game.tween("gate", "scale", 2, 1)
                game.log("cancel:" .. tostring(game.cancel_tween(a)) .. "/" .. tostring(game.cancel_tween(a)))
                ticked = 0
            end
            function on_update(dt)
                ticked = ticked + 1
                if ticked == 61 then game.log("left:" .. game.cancel_tweens("gate")) end
            end
        """, gate())
        assertEquals(listOf("cancel:true/false"), game.luaLog)
        tick(game, 30)
        assertEquals(100f, game.poseOf(game.objects[1]).y, .001f, "the cancelled y tween never moves the gate")
        assertEquals(60f, game.displayed(game.objects[1])!!.transform.width, .5f, "scale eases from 1 towards 2")
        tick(game, 1)
        assertEquals(listOf("cancel:true/false", "left:1"), game.luaLog, "the scale tween is cancelled too")
        tick(game, 30)
        assertEquals(40f, game.displayed(game.objects[1])!!.transform.width, .001f, "back to the authored size")
    }

    @Test fun touchHandlersRunOncePerEdge() {
        val game = play("""
            function on_start()
                game.on_enter("beacon", function() game.log("enter") end)
                game.on_leave("beacon", function() game.log("leave") end)
            end
        """, beacon(), x = 60f)
        assertEquals("", game.notice)
        game.input.key(Button.RIGHT, true)
        tick(game, 10)
        assertTrue(game.luaLog.isEmpty(), "not there yet: ${game.luaLog}")
        tick(game, 20)
        assertEquals(listOf("enter", "leave"), game.luaLog, "walked across the beacon")
        assertFalse(game.touching("beacon"))
        tick(game, 30)
        assertEquals(2, game.luaLog.size, "no repeated edges while standing still")
        assertEquals("Checkpoint reached", game.notice)
    }

    @Test fun physicsCallsDriveRigidBodiesAndReportVelocities() {
        val crate = GameObject("Crate", Transform(300f, 500f, 30f, 30f), Sprite("crate"), id = "crate", behaviours = listOf(RigidBody(gravityScale = 0f)))
        val game = play("""
            function on_start()
                local v0 = game.velocity("crate")
                game.log("v0:" .. tostring(v0.x == 0 and v0.y == 0))
                game.log("impulse:" .. tostring(game.apply_impulse("crate", 0, -117)))
                game.log("v1:" .. tostring(game.velocity("crate").y == -13))
                game.log("rotate:" .. tostring(game.set_rotation("crate", 45)) .. "/" .. tostring(math.abs(game.rotation("crate") - 45) < 0.001))
                game.set_velocity("crate", 60, -120)
                local v2 = game.velocity("crate")
                game.log("v2:" .. tostring(v2.x == 60 and v2.y == -120))
                game.log("ghost:" .. tostring(game.set_velocity("ghost", 1, 1)) .. "/" .. tostring(game.apply_impulse("ghost", 1, 1)) .. "/" .. tostring(game.velocity("ghost")))
            end
        """, crate)
        assertNull(game.error)
        assertEquals(listOf("v0:true", "impulse:true", "v1:true", "rotate:true/true", "v2:true", "ghost:false/false/nil"), game.luaLog,
            "an impulse of 117 on a 30 by 30 unit-density crate (mass 9) gives 13 units per second")
        assertEquals(5, game.bodyCount, "the crate and the four world edges")
        tick(game, 10)
        val pose = game.poseOf(game.objects[1])
        assertEquals(310f, pose.x, .1f, "60 units per second for a sixth of a second"); assertEquals(480f, pose.y, .1f, "weightless: no gravity")
        assertEquals(45f, pose.rotation, .001f)
    }

    @Test fun cameraCallsShakeAndZoomWithinAuthoringLimits() {
        val game = play("""
            function on_start()
                game.camera_shake(500, 10)
                game.camera_zoom(10, 0)
                game.log("done")
            end
        """, world = World(1920, 1080), x = 900f, y = 1060f)
        assertEquals(listOf("done"), game.luaLog)
        assertTrue(game.camera.shaking); assertEquals(3f, game.camera.zoom, .0001f, "clamped to the authoring range")
        tick(game, 1)
        assertEquals(320f, game.window.w, .001f, "3x zoom"); assertEquals(180f, game.window.h, .001f)
        tick(game, 250)
        assertFalse(game.camera.shaking, "a shake lasts at most four seconds")
        assertEquals(Box(740f, 900f, 320f, 180f), game.window, "and the window returns to the zoomed view, clamped to the world")
    }

    @Test fun soundsRouteThroughTheHostAudioAndFailWithoutOne() {
        val audio = FakeAudio()
        val game = play("""
            function on_start()
                game.log("sound:" .. tostring(game.sound("hit.wav", 0.5)) .. "/" .. tostring(game.sound("loud.wav", 4)))
            end
        """, audio = audio)
        assertEquals(listOf("sound:true/true"), game.luaLog)
        assertEquals(listOf("hit.wav" to .5f, "loud.wav" to 1f), audio.played, "volume is clamped for the host")
        assertEquals(listOf(Cue.MUSIC), audio.cues)
        val silent = play("function on_start() game.log(tostring(game.sound('a.wav', 1))) end")
        assertEquals(listOf("false"), silent.luaLog, "no audio, no sound")
    }

    @Test fun saveCallsAreTypedValidatedAndPersisted() {
        val game = play("""
            function on_start()
                save.set_number("coins", 4)
                save.set_flag("open", true)
                save.set_text("hero", "Ada")
                -- A key that was never saved reads as 0, so counting needs no guard.
                save.set_number("visits", save.number("visits") + 1)
                game.log(tostring(save.number("coins") == 4) .. "/" .. tostring(save.flag("open") == true) .. "/" .. save.text("hero")
                    .. "/" .. tostring(save.number("missing")) .. "/" .. tostring(save.flag("missing"))
                    .. "/" .. tostring(save.has("coins")) .. "/" .. tostring(save.has("missing")))
                game.log("erase:" .. tostring(save.erase("hero")) .. "/" .. save.text("hero") .. "/" .. tostring(save.has("hero")))
            end
        """)
        assertNull(game.error)
        assertEquals(listOf("true/true/Ada/0/false/true/false", "erase:true//false"), game.luaLog)
        assertEquals(5L, game.save.writes); assertTrue(game.save.modified)
        assertEquals(4f, game.save.number("coins"), .0001f); assertTrue(game.save.flag("open")); assertEquals("", game.save.text("hero"))
        assertEquals(1f, game.save.data.number("visits"))
        assertTrue(game.saved().contains("coins=n:4.0"))

        val nan = play("function on_start() save.set_number('n', 0 / 0) end")
        assertEquals(Game.Status.ERROR, nan.status); assertTrue(nan.error!!.contains("Invalid value"), nan.error)
        val key = play("function on_start() save.set_flag('Bad Key', true) end")
        assertEquals(Game.Status.ERROR, key.status); assertTrue(key.error!!.contains("Save keys"), key.error)
    }

    @Test fun sceneQueriesAndInstancesWorkFromScripts() {
        val crate = GameObject("Crate", Transform(300f, 100f, 40f, 40f), Sprite("crate"), id = "crate", behaviours = listOf(RigidBody()))
        val game = play("""
            function on_start()
                local route = game.path(100, 520, 900, 520)
                game.log("path:" .. tostring(#route > 0) .. "/" .. tostring(route[#route].x == 900))
                local hit = game.ray(0, 100, 960, 100)
                game.log("ray:" .. hit.id .. "/" .. tostring(hit.nx == -1 and hit.ny == 0) .. "/" .. tostring(math.abs(hit.x - 280) < 0.01))
                game.log("miss:" .. tostring(game.ray(0, 300, 960, 300)))
                game.log("burst:" .. tostring(game.burst("sparks", 300, 500, 5)) .. "/" .. tostring(game.burst("wobble", 0, 0, 5)))
                local id = game.instantiate("crate", 500, 300)
                game.log("instance:" .. id)
                game.log("gone:" .. tostring(game.destroy(id)) .. "/" .. tostring(game.destroy("crate")) .. "/" .. tostring(game.destroy(id)))
                game.log("outside:" .. tostring(game.instantiate("crate", 5000, 300)))
            end
        """, crate)
        assertNull(game.error)
        assertEquals(listOf("path:true/true", "ray:crate/true/true", "miss:nil", "burst:true/false", "instance:crate#1", "gone:true/false/false", "outside:nil"), game.luaLog)
        assertEquals(5, game.particles.count); assertTrue(game.instances.isEmpty()); assertEquals(5, game.bodyCount, "the clone's body left with it")
    }

    @Test fun queriesReflectTheLiveSimulationAndScriptsCannotMoveThePlayer() {
        val coin = GameObject("Coin", Transform(160f, 520f, 40f, 40f), Sprite("gem"), Role.PICKUP)
        val game = play("""
            function on_start()
                game.log("spawn:" .. tostring(game.player().x == 100) .. "/" .. tostring(game.score()) .. "/" .. tostring(game.time() == 0))
                game.log("locked:" .. tostring(game.set_position("player", 0, 0)) .. "/" .. tostring(game.move("player", 5, 0)) .. "/" .. tostring(game.set_visible("player", false)))
                game.move("gate", 10, -20)
                game.log("moved:" .. tostring(game.position("gate").x == 310 and game.position("gate").y == 80))
                game.log("hidden:" .. tostring(game.set_visible("gate", false)))
                ticked = 0
            end
            function on_update(dt)
                ticked = ticked + 1
                if ticked == 60 then game.log("half:" .. tostring(game.time() > 0.49) .. "/" .. tostring(game.player().x > 100) .. "/" .. tostring(game.score() == 1)) end
            end
        """, coin, gate())
        assertNull(game.error)
        assertEquals(listOf("spawn:true/0/true", "locked:false/false/false", "moved:true", "hidden:true"), game.luaLog)
        assertNull(game.displayed(game.objects[2]), "hidden by the script")
        game.input.key(Button.RIGHT, true)
        tick(game, 30)
        assertEquals(listOf("spawn:true/0/true", "locked:false/false/false", "moved:true", "hidden:true", "half:true/true/true"), game.luaLog)
        assertEquals(1, game.score)
    }

    @Test fun scriptErrorsInAnyCallbackStopTheSceneWithTheCallbackName() {
        val update = play("function on_update(dt) error('boom') end")
        assertEquals(Game.Status.RUNNING, update.status)
        tick(update, 1)
        assertEquals(Game.Status.ERROR, update.status)
        assertTrue(update.error!!.contains("Lua on_update"), update.error); assertTrue(update.error!!.contains("boom"), update.error)
        val ticks = update.ticks
        tick(update, 10)
        assertEquals(ticks, update.ticks, "an errored scene stops simulating")

        val late = play("""
            function on_start()
                game.tween("gate", "x", 400, 1 / 120, nil, 1, false, 0, function() error("late") end)
            end
        """, gate())
        tick(late, 3)
        assertEquals(Game.Status.ERROR, late.status); assertTrue(late.error!!.contains("Lua on_tween"), late.error)

        val property = play("function on_start() game.tween('gate', 'hue', 1, 1) end", gate())
        assertEquals(Game.Status.ERROR, property.status); assertTrue(property.error!!.contains("Unknown tween property"), property.error)
        val easing = play("function on_start() game.tween('gate', 'x', 400, 1, 'wobble') end", gate())
        assertEquals(Game.Status.ERROR, easing.status); assertTrue(easing.error!!.contains("Unknown easing"), easing.error)

        val leave = play("function on_start() game.on_leave('beacon', function() error('bye') end) end", beacon(), x = 60f)
        leave.input.key(Button.RIGHT, true)
        tick(leave, 30)
        assertEquals(Game.Status.ERROR, leave.status); assertTrue(leave.error!!.contains("Lua on_leave"), leave.error)
        val enter = play("function on_start() game.on_enter('beacon', function() error('hi') end) end", beacon(), x = 60f)
        enter.input.key(Button.RIGHT, true)
        tick(enter, 30)
        assertEquals(Game.Status.ERROR, enter.status); assertTrue(enter.error!!.contains("Lua on_enter"), enter.error)
    }

    @Test fun nonFiniteAndOutOfRangeArgumentsAreRefusedBeforeTouchingState() {
        val game = play("""
            function on_start()
                game.set_position("gate", 0 / 0, 0)
            end
        """, gate())
        assertEquals(Game.Status.ERROR, game.status); assertTrue(game.error!!.contains("Invalid x value"), game.error)
        assertEquals(Transform(300f, 100f, 40f, 40f), game.poseOf(game.objects[1]))

        val far = play("function on_start() game.set_position('gate', 20000, 0) end", gate())
        assertEquals(Game.Status.ERROR, far.status); assertTrue(far.error!!.contains("Invalid x value"), far.error)

        val outside = play("function on_start() game.log(tostring(game.set_position('gate', 2000, 100))) end", gate())
        assertEquals(listOf("false"), outside.luaLog, "inside the argument range but outside the world")

        val timed = play("function on_start() game.log(tostring(game.camera_shake(0 / 0, 1))) end")
        assertEquals(Game.Status.ERROR, timed.status); assertTrue(timed.error!!.contains("Invalid strength value"), timed.error)
    }

    @Test fun scriptsResolveObjectsByTheNameShownInTheHierarchy() {
        val game = play("""
            local gate
            function on_start()
                gate = game.id("Gate")
                game.log(gate .. "/" .. game.id("Player") .. "/" .. tostring(game.id("Nowhere")))
                game.after(0.1, function() game.set_visible(gate, false) end)
            end
        """, gate())
        assertNull(game.error)
        assertEquals(listOf("gate/player/nil"), game.luaLog)
        tick(game, 12)
        assertNull(game.displayed(game.objects[1]), "the timer hid the gate that was resolved by name")
    }

    @Test fun scriptInstancesNeverMakeANameAmbiguous() {
        val game = play("""
            function on_start()
                game.instantiate("gate", 500, 100)
                game.log(game.id("Gate") .. "/" .. tostring(game.set_visible("gate#1", false)))
            end
        """, gate())
        assertNull(game.error)
        assertEquals(listOf("gate/true"), game.luaLog, "a clone answers to its own id and leaves the authored name alone")
    }

    @Test fun anAmbiguousNameStopsTheScriptInsteadOfGuessing() {
        val game = play("""
            function on_start()
                game.log("first")
                game.id("Gate")
                game.log("second")
            end
        """, gate(), GameObject("Gate", Transform(500f, 100f, 40f, 40f), Sprite("gate"), id = "gate-2"))
        assertEquals(Game.Status.ERROR, game.status)
        assertEquals("Lua on_start: scene.lua:3 Several objects are named 'Gate'; rename all but one", game.error)
        assertEquals(listOf("first"), game.luaLog, "the lookup failed before anything ran after it")
    }
}
