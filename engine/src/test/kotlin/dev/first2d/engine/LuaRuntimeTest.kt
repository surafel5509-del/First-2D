package dev.first2d.engine

import dev.first2d.engine.core.Point
import dev.first2d.engine.core.Game
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import dev.first2d.engine.script.*
import kotlin.test.*

class LuaRuntimeTest {
    private class Api : LuaGameApi {
        val positions = mutableMapOf("door" to Point(20f, 30f))
        val visible = mutableMapOf("door" to true)
        val messages = mutableListOf<String>()
        val logs = mutableListOf<String>()
        override fun position(id: String) = positions[id]
        override fun setPosition(id: String, x: Float, y: Float): Boolean {
            if (id !in positions) return false
            positions[id] = Point(x, y); return true
        }
        override fun setVisible(id: String, visible: Boolean): Boolean {
            if (id !in this.visible) return false
            this.visible[id] = visible; return true
        }
        override fun message(text: String) { messages += text }
        override fun log(text: String) { logs += text }
    }

    @Test fun callbacksUseTheNarrowGameApiAndKeepLuaStateBetweenTicks() {
        val api = Api()
        val script = LuaScriptRuntime("""
            local ticks = 0
            function on_start()
                game.log("Tank system ready")
                game.message("Defend the base")
            end
            function on_update(dt)
                ticks = ticks + 1
                local p = game.position("door")
                game.set_position("door", p.x + dt, p.y)
                if ticks == 2 then game.set_visible("door", false) end
            end
        """.trimIndent(), api)
        assertTrue(script.start().success)
        assertEquals(listOf("Tank system ready"), api.logs)
        assertEquals(listOf("Defend the base"), api.messages)
        assertTrue(script.update(1f / 60).success)
        assertTrue(script.update(1f / 60).success)
        assertEquals(20f + 2f / 60, api.positions.getValue("door").x, .001f)
        assertFalse(api.visible.getValue("door"))
    }

    @Test fun sandboxOmitsFilesystemReflectionAndUnboundedControlHelpers() {
        val api = Api()
        val script = LuaScriptRuntime("""
            function on_start()
                assert(io == nil and os == nil and package == nil and require == nil)
                assert(luajava == nil and debug == nil and coroutine == nil)
                assert(dofile == nil and loadfile == nil and load == nil)
                assert(pcall == nil and xpcall == nil and collectgarbage == nil)
                game.log("sandboxed")
            end
        """.trimIndent(), api)
        assertTrue(script.start().success)
        assertEquals(listOf("sandboxed"), api.logs)
    }

    @Test fun runawayCallbacksStopAtInstructionBudgetAndSyntaxErrorsAreRejected() {
        val script = LuaScriptRuntime("function on_start() while true do end end", Api(), 2_000)
        val result = script.start()
        assertFalse(result.success)
        assertTrue(result.instructions in 2_000..2_100)
        assertContains(result.error.orEmpty(), "instruction budget")
        assertFails { LuaScriptRuntime.validate("function ( broken") }
        assertFails { LuaScriptRuntime("", Api(), 999) }
    }

    @Test fun sceneLuaRunsInsideTheGameLifecycleAndCanControlNonPlayerObjects() {
        val player = GameObject("Player", Transform(80f, 100f, 24f, 24f), Sprite("pilot"), Role.PLAYER)
        val gate = GameObject("Gate", Transform(120f, 100f, 32f, 32f), Sprite("metal"))
        val scene = Scene(objects = listOf(player, gate), world = World(topDown = true), luaScript = """
            function on_start()
                game.set_position("${gate.id}", 200, 120)
            end
            function on_update(dt)
                game.move("${gate.id}", 60 * dt, 0)
            end
        """.trimIndent())
        val game = Game(listOf(scene), 0)
        assertNull(game.error)
        assertEquals(Point(200f, 120f), game.displayed(gate)?.transform?.let { Point(it.x, it.y) })
        game.frame(0L); game.frame(16_666_667L)
        assertTrue(game.displayed(gate)!!.transform.x > 200f)
        assertEquals(Game.Status.RUNNING, game.status)
    }

    @Test fun invalidSceneLuaIsAPlayErrorInsteadOfCrashingTheGame() {
        val player = GameObject("Player", Transform(80f, 100f, 24f, 24f), Sprite("pilot"), Role.PLAYER)
        val scene = Scene(objects = listOf(player), luaScript = "function on_start( broken")
        val game = Game(listOf(scene), 0)
        assertEquals(Game.Status.ERROR, game.status)
        assertContains(game.error.orEmpty(), "Lua")
    }

    @Test fun invalidIdsAndNonFiniteArgumentsCannotMutateGameState() {
        val api = Api()
        val script = LuaScriptRuntime("""
            function on_start()
                assert(not game.set_visible("missing", false))
                game.move("door", 0 / 0, 0)
            end
        """.trimIndent(), api)
        val result = script.start()
        assertFalse(result.success)
        assertEquals(Point(20f, 30f), api.positions.getValue("door"))
    }
}
