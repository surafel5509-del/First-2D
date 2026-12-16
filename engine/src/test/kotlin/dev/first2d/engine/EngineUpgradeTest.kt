package dev.first2d.engine

import dev.first2d.engine.animation.*
import dev.first2d.engine.core.*
import dev.first2d.engine.effects.Emission
import dev.first2d.engine.effects.ParticleConfig
import dev.first2d.engine.effects.Particles
import dev.first2d.engine.node.*
import dev.first2d.engine.physics.*
import dev.first2d.engine.render.*
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.LuaScriptRuntime
import dev.first2d.engine.sprite.Sprite
import dev.first2d.engine.ui.*
import kotlin.math.abs
import kotlin.test.*

class EngineUpgradeTest {

    @Test
    fun sceneTreeParentChildTransformsGroupsSignalsAndZSort() {
        val tree = SceneTree()
        val parent = SceneNode(name = "TurretBase", kind = NodeKind.NODE2D,
            localTransform = Transform2D(Point(100f, 50f), rotationDeg = 90f, scaleX = 2f, scaleY = 2f),
            layer = Layer.MAIN, zIndex = 2)
        val child = SceneNode(name = "Barrel", kind = NodeKind.SPRITE2D,
            localTransform = Transform2D(Point(10f, 0f)),
            layer = Layer.MAIN, zIndex = 5, groups = linkedSetOf("weapons"))
        tree.root.addChild(parent)
        parent.addChild(child)

        // Child local (10, 0) scaled 2x -> (20, 0), rotated 90° -> (0, 20), translated by (100, 50) -> (100, 70)
        val world = child.worldTransform()
        assertTrue(abs(world.position.x - 100f) < 0.01f, "Expected x=100, got ${world.position.x}")
        assertTrue(abs(world.position.y - 70f) < 0.01f, "Expected y=70, got ${world.position.y}")
        assertEquals(90f, world.rotationDeg)
        assertEquals(2f, world.scaleX)

        // Cycle prevention
        assertFailsWith<IllegalArgumentException> { child.addChild(parent) }

        // Visibility propagation
        parent.visible = false
        assertFalse(child.isVisibleInTree())
        parent.visible = true
        assertTrue(child.isVisibleInTree())

        // Group lookup & signals
        assertEquals(listOf(child), tree.byGroup("weapons"))
        var received: Any? = null
        child.on("fire") { received = it }
        child.emit("fire", "plasma")
        assertEquals("plasma", received)

        // Z-index ordering
        val behind = SceneNode(name = "Backdrop", layer = Layer.MAIN, zIndex = -3)
        tree.root.addChild(behind)
        val order = tree.drawOrder().filter { it.layer == Layer.MAIN }
        assertTrue(order.indexOf(behind) < order.indexOf(parent))
        assertTrue(order.indexOf(parent) < order.indexOf(child))
    }

    @Test
    fun physicsPolygonSatLayersTriggersAndRaycasting() {
        val world = PhysicsWorld2D(gravity = Point(0f, 0f))

        // Triangle obstacle using Shape2D.Polygon
        val tri = listOf(Point(0f, -20f), Point(20f, 20f), Point(-20f, 20f))
        world.add(Body2D("tri", Point(100f, 100f), shape = Shape2D.Polygon(tri), type = BodyType.STATIC, collisionLayer = 0b01))
        val dyn = Body2D("box", Point(105f, 100f), shape = Shape2D.Box(15f, 15f), type = BodyType.DYNAMIC, collisionLayer = 0b01, collisionMask = 0b01)
        world.add(dyn)

        // Filtered-out ghost body on layer 0b10 ignoring layer 0b01
        val ghost = Body2D("ghost", Point(100f, 100f), shape = Shape2D.Circle(10f), type = BodyType.DYNAMIC, collisionLayer = 0b10, collisionMask = 0b10)
        world.add(ghost)

        // Area2D trigger zone
        val zone = Body2D("zone", Point(300f, 100f), shape = Shape2D.Box(30f, 30f), type = BodyType.STATIC, isTrigger = true, collisionLayer = 0b100, collisionMask = 0b100)
        val walker = Body2D("walker", Point(300f, 100f), shape = Shape2D.Circle(8f), type = BodyType.DYNAMIC, collisionLayer = 0b100, collisionMask = 0b100)
        world.add(zone)
        world.add(walker)

        world.step(1f / 60f)
        assertTrue(world.contacts.any { (it.first == "tri" && it.second == "box") || (it.first == "box" && it.second == "tri") })
        assertFalse(world.contacts.any { it.first == "ghost" || it.second == "ghost" })
        assertTrue(world.triggerEvents.any { it.areaId == "zone" && it.otherId == "walker" && it.phase == TriggerPhase.ENTER })

        world.step(1f / 60f)
        assertTrue(world.triggerEvents.any { it.phase == TriggerPhase.STAY })

        walker.position = Point(500f, 100f)
        world.step(1f / 60f)
        assertTrue(world.triggerEvents.any { it.phase == TriggerPhase.EXIT })

        // Raycast hits circle, box, and polygon cleanly
        val polyHit = world.raycast(Point(0f, 100f), Point(1f, 0f), 200f, mask = 0b01)
        assertNotNull(polyHit)
        assertEquals("tri", polyHit.bodyId)
        assertTrue(polyHit.distance in 70f..110f)
    }

    @Test
    fun animationTimelineEasingEventsAndStateMachineBlending() {
        val events = mutableListOf<String>()
        val idle = TimelineClip(
            name = "idle", duration = 1f, loop = true,
            tracks = listOf(PropertyTrack("y", listOf(Keyframe(0f, 0f, Easing.EASE_IN_OUT), Keyframe(1f, 10f)))),
        )
        val run = TimelineClip(
            name = "run", duration = 1f, loop = true,
            tracks = listOf(PropertyTrack("y", listOf(Keyframe(0f, 20f), Keyframe(1f, 40f)))),
            events = listOf(AnimationEvent(0.25f, "footstep")),
        )
        val sm = AnimationStateMachine(
            clips = mapOf("idle" to idle, "run" to run),
            initialState = "idle",
            transitions = listOf(StateTransition("idle", "run", blendDuration = 0.2f) { p, _ -> (p["speed"] ?: 0f) > 1f }),
            onEvent = { events += it.name },
        )

        val s0 = sm.step(0.5f)
        assertEquals("idle", sm.currentState)
        assertTrue(abs((s0["y"] ?: 0f) - 5f) < 0.01f)

        sm.params["speed"] = 3f
        val blended = sm.step(0.1f)
        assertEquals("run", sm.currentState)
        // Blended value lies between idle (~6) and run (~22)
        val y = blended["y"] ?: 0f
        assertTrue(y in 5f..30f, "Expected blended y in 5..30, got $y")

        sm.step(0.25f)
        assertTrue("footstep" in events, "Expected footstep animation event")
    }

    @Test
    fun particlesNewPresetsAndCustomConfigWork() {
        val ps = Particles()
        val box = Box(100f, 100f, 10f, 10f)
        ps.emit(box, Emission.FIRE, 12)
        ps.emit(box, Emission.SMOKE, 8)
        ps.emit(box, Emission.RAIN, 10)
        ps.emit(box, Emission.EXPLOSION, 15)
        ps.emitCustom(box, ParticleConfig(0x44ffcc, 2f, 5f, 50f, 100f, 90f, 0.5f, 1f), 5)
        assertEquals(50, ps.count)
        ps.advance(0.1f)
        assertTrue(ps.count > 0)
        ps.advance(2.5f)
        assertEquals(0, ps.count)
    }

    @Test
    fun expandedLuaApiTimersVarsParticlesSoundAndRaycastInGame() {
        val scene = Scene(
            name = "Script Lab",
            world = World(960, 540, follow = false, speed = 200, jump = 500, gravity = 1600, topDown = true),
            objects = listOf(
                GameObject("Hero", Transform(100f, 200f, 40f, 40f), Sprite("pilot"), Role.PLAYER),
                GameObject("Wall", Transform(300f, 200f, 40f, 100f), Sprite("brick"), Role.BLOCK),
            ),
            luaScript = """
                function ping()
                    game.log("timer_ok:" .. game.get_var("tag"))
                end
                function on_start()
                    game.set_var("tag", "ready")
                    game.emit("FIRE", 120, 200, 6)
                    local hit = game.raycast(100, 200, 500, 200)
                    if hit then
                        game.log("ray_hit:" .. math.floor(hit.dist))
                    end
                    game.after(0.05, "ping")
                end
            """.trimIndent(),
        )
        val game = Game(listOf(scene), 0)
        assertEquals(Game.Status.RUNNING, game.status, game.error)
        assertTrue(game.particles.count >= 6, "Lua game.emit should spawn particles")
        assertTrue(game.luaLog.any { it.startsWith("ray_hit:") }, "Lua game.raycast should hit wall")

        // Advance simulation past 0.05s timer
        repeat(10) { game.frame(it * 20_000_000L) }
        assertTrue(game.luaLog.contains("timer_ok:ready"), "Lua timer should fire and read variable")
    }

    @Test
    fun atlasRenderQueueCameraRigAndCanvasUiWork() {
        val atlas = TextureAtlas("sheet.png", listOf(AtlasRegion("hero", Box(0f, 0f, 32f, 32f))))
        assertEquals(1, atlas.size)
        assertNotNull(atlas["hero"])

        val rig = CameraRig()
        rig.register("cutscene", Camera2D())
        assertTrue(rig.switchTo("cutscene"))
        rig.shake(12f)
        rig.step(0.016f, Point(200f, 150f))
        assertTrue(rig.shakeStrength < 12f)

        val drawnOrder = mutableListOf<String>()
        val recSurface = object : Surface {
            override fun save() = Unit
            override fun scale(factor: Float) = Unit
            override fun restore() = Unit
            override fun clip(box: Box, radius: Float) = Unit
            override fun rotate(degrees: Float, cx: Float, cy: Float) = Unit
            override fun rect(box: Box, color: Int, radius: Float, stroke: Float) = Unit
            override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, stroke: Float) = Unit
            override fun fade(box: Box, left: Int, right: Int) = Unit
            override fun textWidth(text: String, size: Float, weight: Weight) = text.length * size * 0.5f
            override fun text(text: String, x: Float, cy: Float, size: Float, color: Int, weight: Weight, align: Align) = Unit
            override fun imageBounds(key: String) = Box(0f, 0f, 32f, 32f)
            override fun blit(key: String, source: Box, dest: Box, opacity: Float, tint: Int?, smooth: Boolean) {
                drawnOrder += key
            }
        }

        val queue = RenderQueue()
        queue.submit(RenderQueue.DrawCmd("front", Box(0f, 0f, 8f, 8f), Box(0f, 0f, 8f, 8f), Layer.MAIN, 10))
        queue.submit(RenderQueue.DrawCmd("back", Box(0f, 0f, 8f, 8f), Box(0f, 0f, 8f, 8f), Layer.MAIN, -2))
        queue.flush(recSurface)
        assertEquals(listOf("back", "front"), drawnOrder)

        val bar = UiWidget("hp", WidgetKind.HEALTH_BAR, Anchor.TOP_RIGHT, offsetX = 16f, offsetY = 12f, width = 180f, height = 24f, value = 0.7f, text = "HP 70%")
        val resolved = bar.resolve(Box(0f, 0f, 1120f, 630f))
        assertEquals(1120f - 180f - 16f, resolved.x)
        CanvasUiRenderer.draw(recSurface, Box(0f, 0f, 1120f, 630f), listOf(bar))
    }
}
