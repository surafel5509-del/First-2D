package dev.first2d.projects

import dev.first2d.engine.core.Game
import dev.first2d.engine.core.Point
import dev.first2d.engine.input.Button
import dev.first2d.engine.physics.BodyType
import dev.first2d.engine.scene.*
import dev.first2d.engine.tile.*
import kotlin.math.abs
import kotlin.test.*

private const val FRAME = 16_666_667L

/** One jump, then held towards [target]'s centre for 72 display frames. Returns the clock after the last frame. */
private fun hop(game: Game, player: GameObject, target: GameObject, time: Long): Long {
    var now = time
    game.input.key(Button.JUMP, true)
    game.input.key(Button.JUMP, false)
    repeat(72) {
        val dx = target.transform.x - game.displayed(player)!!.transform.x
        game.input.key(Button.LEFT, dx < -4)
        game.input.key(Button.RIGHT, dx > 4)
        now += FRAME; game.frame(now)
    }
    return now
}

class TemplateTest {
    @Test fun tankCommandShipsTheRuntimeSystemsArtLightingAndScript() {
        val project = Template.TANK.create("Operation")
        val scene = project.scene
        assertTrue(scene.world.topDown && scene.world.tankShooter)
        assertEquals(4, scene.objects.count { it.role == Role.HAZARD })
        assertEquals(3, scene.lights.size)
        assertTrue(scene.luaScript.contains("on_start"))
        assertTrue(project.spritePath("tank_blue")!!.endsWith("tank_blue.png"))
        val restored = ProjectJson.decode(ProjectJson.encode(project))
        assertEquals(scene.world, restored.scene.world)
        assertEquals(scene.luaScript, restored.scene.luaScript)
        assertEquals(scene.lights, restored.scene.lights)
    }

    @Test fun lanternGroveShipsTheFeatureSetAsPlainData() {
        val project = Template.LANTERN.create("Grove")
        val scene = project.scene
        val player = scene.objects.single { it.role == Role.PLAYER }
        val tower = scene.objects.single { it.name == "Watchtower" }
        val lamp = scene.objects.single { it.name == "Lamp" }
        val stones = scene.objects.filter { it.rigid != null }
        assertEquals(tower.id, lamp.parentId)
        assertEquals(Layer.BACK, lamp.layer); assertEquals(Layer.BACK, tower.layer)
        assertEquals(Point(0f, -186f), lamp.transform.position)
        assertEquals(Point(1240f, 180f), scene.worldPose(lamp).position)
        assertNotNull(player.light); assertTrue(scene.world.shadows); assertEquals(.3f, scene.ambientLight)
        assertEquals(3, stones.size); assertTrue(stones.all { it.role == Role.DECOR && it.rigid!!.type == BodyType.DYNAMIC })
        // Two stones rest on solid tiles, the third on top of them, all beyond the last ledge: nothing but the solver touches them.
        fun tile(obj: GameObject, below: Float) = scene.tiles[Cell.at(Point(obj.transform.x, obj.transform.bounds.bottom + below))]
        assertTrue(stones.take(2).all { tile(it, -1f) == null && tile(it, 1f)?.collision == Collision.WALL })
        assertNull(tile(stones[2], 1f))
        assertTrue(stones.all { it.transform.bounds.x > scene.objects.last { it.role == Role.SOLID }.transform.bounds.right })
        assertEquals(6, scene.objects.count { it.role == Role.SOLID })
        assertEquals(4, scene.objects.count { it.patrol != null }); assertEquals(1, scene.objects.count { it.chase != null })
        assertEquals(2, scene.objects.count { it.text != null })
        assertEquals(CameraSettings(deadZoneWidth = 120, deadZoneHeight = 60, smoothing = .25f), scene.world.camera)
        assertTrue(scene.world.follow && scene.world.bounds.w > STAGE.w && scene.world.bounds.h == STAGE.h)
        val restored = ProjectJson.decode(ProjectJson.encode(project))
        assertEquals(scene.objects, restored.scene.objects); assertEquals(scene.tiles, restored.scene.tiles)
        assertEquals(scene.world, restored.scene.world); assertEquals(scene.luaScript, restored.scene.luaScript)
        val game = Game(project.scenes, 0)
        assertEquals(11, game.lights().size)
        repeat(180) { game.frame(it * 16_666_667L) }
        val settled = stones.map(game::poseOf)
        repeat(180) { game.frame((it + 180) * 16_666_667L) }
        assertEquals(settled, stones.map(game::poseOf), "the stack comes to rest on the shelf")
        assertEquals(224f, game.poseOf(stones[0]).bounds.bottom, .5f)
        assertEquals(224f, game.poseOf(stones[1]).bounds.bottom, .5f)
        assertEquals(game.poseOf(stones[0]).bounds.y, game.poseOf(stones[2]).bounds.bottom, .5f)
        // Wider than one stage, so the camera matters: it holds while the player stays inside its dead zone, then follows east.
        assertEquals(STAGE, game.window)
        val hero = game.objects.single { it.role == Role.PLAYER }
        val ledges = game.objects.filter { it.role == Role.SOLID }.drop(1)
        var time = 360 * FRAME
        time = hop(game, hero, ledges[0], time)
        assertEquals(STAGE, game.window, "inside the dead zone the camera holds")
        assertEquals(settled, stones.map(game::poseOf), "passing beneath the shelf leaves the stack asleep")
        time = hop(game, hero, ledges[1], time)
        assertTrue(game.window.x > 0f, "past the dead zone the camera follows: ${game.window}")
        assertTrue(game.window.w == STAGE.w && game.window.h == STAGE.h && game.window.right <= scene.world.bounds.right, "$game.window")
    }

    @Test fun allExamplesCanBeCompletedWithJustMovementAndJump() {
        for (template in Template.entries.drop(1).filter { it != Template.TANK }) {
            val project = template.create(template.title)
            val game = Game(project.scenes, 0)
            var time = 0L
            val player = game.objects.single { it.role == Role.PLAYER }
            game.frame(time)
            fun tick() { time += FRAME; game.frame(time) }
            repeat(4) { tick() }
            for (platform in game.objects.filter { it.role == Role.SOLID }.drop(1)) {
                time = hop(game, player, platform, time)
                if (game.status == Game.Status.RUNNING) {
                    val bottom = game.displayed(player)!!.transform.bounds.bottom
                    assertTrue(abs(bottom - platform.transform.bounds.y) < .01f, "$template: missed ${platform.name}")
                }
            }
            assertEquals(game.total, game.score, template.name)
            assertEquals(Game.Status.COMPLETE, game.status, template.name)
        }
    }
}
