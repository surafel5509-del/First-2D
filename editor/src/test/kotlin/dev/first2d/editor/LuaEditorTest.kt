package dev.first2d.editor

import dev.first2d.engine.core.Game
import dev.first2d.engine.scene.Role
import kotlin.test.*

class LuaEditorTest {
    @Test fun sceneLuaEditorValidatesSavesAndRunsInTheSharedGameRuntime() = StudioHarness(800, 360).use { rig -> with(rig) {
        draw(); tap("Open Forest Quest")
        val target = studio.project!!.scene.objects.first { it.role == Role.SOLID }
        response = """
            function on_start()
                game.message("Lua bridge active")
                game.set_position("${target.id}", 260, 200)
            end
            function on_update(dt)
                game.move("${target.id}", 20 * dt, 0)
            end
        """.trimIndent()
        tap("Lua script")
        assertEquals(response.trim(), studio.project!!.scene.luaScript)
        assertEquals(studio.project, store.load().projects.single { it.name == "Forest Quest" })
        tap("Play")
        assertEquals("Lua bridge active", studio.game!!.notice)
        assertEquals(260f, studio.game!!.displayed(target)!!.transform.x)
        assertEquals(Game.Status.RUNNING, studio.game!!.status)
        tap("Editor"); tap("Back")
    } }

    @Test fun badLuaIsReportedAndDoesNotReplaceTheLastGoodScript() = StudioHarness().use { rig -> with(rig) {
        draw(); tap("Open Forest Quest")
        response = "function on_start("
        tap("Lua script")
        assertTrue(studio.project!!.scene.luaScript.isEmpty())
    } }
}
