package dev.first2d.projects

import dev.first2d.engine.behaviour.*
import dev.first2d.engine.effects.Emission
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Weight
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import dev.first2d.engine.tile.*

/**
 * Lantern Grove: a night platformer built from the 1.0 feature set, all of it plain data that users
 * can author in the editor. The player carries a light that ledges shadow; wisps patrol, a moth
 * pursues, a lamp is parented to a watchtower, stones stack on a tiled shelf, and the level is wider
 * than one stage so the camera's dead zone and smoothing are in play. Every ledge is one proven
 * jump from the previous (the reach of the other examples), so movement and jump finish it.
 */
object LanternGrove {
    const val TITLE = "Lantern Grove"
    private val WARM = 0xffffd27a.toInt()
    private val COOL = 0xff8fd6ff.toInt()

    private fun actor(name: String, x: Float, y: Float, width: Float, height: Float, key: String, role: Role = Role.DECOR,
                      layer: Layer = Layer.MAIN, components: Components = Components(), behaviours: List<Behaviour> = emptyList()) =
        GameObject(name, Transform(x, y, width, height), if (role == Role.PLAYER) pilot else Sprite(key), role, layer,
            components = components, behaviours = behaviours)

    fun create(name: String = TITLE): Project {
        // Transform positions are centres: each ledge centre sits 24 below its walking surface.
        val ledges = listOf(Triple(128, 440, 256), Triple(384, 360, 160), Triple(608, 280, 160), Triple(848, 360, 224),
            Triple(1072, 280, 160), Triple(1312, 360, 224))
            .mapIndexed { index, (cx, top, width) ->
                actor("Ledge ${index + 1}", cx.toFloat(), top + 24f, width.toFloat(), 48f, "grass", Role.SOLID)
            }
        // A timber shelf on the east wall, above and beyond the gate: no jump reaches it, so nothing but the solver touches it.
        val shelf = buildMap {
            for (x in 45..47) put(Cell(x, 7), Tile("plank", Collision.WALL))
            for (y in 8..16) put(Cell(47, y), Tile("plank", Collision.WALL))
        }
        val tower = actor("Watchtower", 1240f, 366f, 48f, 348f, "brick", layer = Layer.BACK)
        val lamp = GameObject("Lamp", Transform(0f, -186f, 22f, 22f), Sprite("gem"), Role.DECOR, Layer.BACK, parentId = tower.id,
            behaviours = listOf(Light(radius = 230f, color = WARM, intensity = .9f, flicker = .1f)))
        fun wisp(n: Int, x: Float, y: Float, speed: Float, vararg stops: Pair<Float, Float>) = actor(
            "Wisp $n", x, y, 22f, 22f, "gem", components = Components(emission = Emission.FIREFLIES, rate = 6),
            behaviours = listOf(
                Patrol(stops.map { PatrolWaypoint(it.first, it.second) }, speed = speed),
                Light(radius = 140f, color = COOL, intensity = .75f, flicker = .3f)))
        val stone = RigidBody(density = .8f, friction = .7f, angularDamping = .3f)
        val objects = buildList {
            add(tower); add(lamp)
            addAll(ledges)
            add(GameObject("Sign", Transform(196f, 410f, 80f, 60f), Sprite("bush"), behaviours = listOf(
                Text("Lantern Grove", size = 18f, color = WARM, weight = Weight.MEDIUM, dy = -46f))))
            add(actor("Stone 1", 1460f, 204f, 40f, 40f, "basalt", behaviours = listOf(stone)))
            add(actor("Stone 2", 1502f, 204f, 40f, 40f, "basalt", behaviours = listOf(stone)))
            add(actor("Stone 3", 1481f, 164f, 40f, 40f, "basalt", behaviours = listOf(stone)))
            add(wisp(1, 250f, 396f, 80f, 70f to -60f, 160f to -50f))
            add(wisp(2, 444f, 300f, 70f, -120f to -36f, -40f to -90f))
            add(wisp(3, 650f, 226f, 60f, 60f to -40f, -30f to -70f))
            add(wisp(4, 1116f, 226f, 60f, 60f to -40f, -30f to -70f))
            add(actor("Moth", 520f, 250f, 18f, 18f, "gem", behaviours = listOf(
                Chase(radius = 320f, speed = 120f, repath = .4f),
                Light(radius = 110f, color = 0xffd9b3ff.toInt(), intensity = .7f, flicker = .2f))))
            // One ember above each of three ledges, a jump's landing away from its centre.
            for ((n, x, y) in listOf(Triple(1, 384f, 312f), Triple(2, 608f, 232f), Triple(3, 1072f, 232f))) {
                add(actor("Ember $n", x, y, 32f, 32f, "gem", Role.PICKUP, components = Components(emission = Emission.SPARKS, rate = 5),
                    behaviours = listOf(Light(radius = 110f, color = WARM, intensity = .7f))))
            }
            add(actor("Gate", 1344f, 320f, 64f, 80f, "flag", Role.GOAL, behaviours = listOf(
                Light(radius = 210f, color = WARM, intensity = .85f), Text("Home", size = 20f, color = WARM, align = Align.CENTER, dy = -56f))))
            add(actor("Player", 96f, 408f, 64f, 64f, "pilot", Role.PLAYER, behaviours = listOf(
                Light(radius = 280f, color = WARM, intensity = .95f, flicker = .08f))))
        }
        val script = """-- Lantern Grove. Ledges, lights, the watchtower and the stones are all authored in the editor.
            |function on_start()
            |    game.message("Carry the light home")
            |    game.log("Lantern Grove lit")
            |    game.after(4, function() game.message("The moth follows the light") end)
            |end
            |
            |function on_update(dt)
            |    -- game.tween(id, "x", to, seconds) eases an object; game.camera_shake(strength, seconds) shakes the view.
            |end""".trimMargin()
        return Project(name, listOf(Scene(
            name = "Nightfall", backdrop = Backdrop.DUSK, objects = objects, tiles = TileMap().paint(shelf),
            world = World(width = 1536, camera = CameraSettings(deadZoneWidth = 120, deadZoneHeight = 60, smoothing = .25f), shadows = true),
            ambientLight = .3f,
            lights = listOf(PointLight(500f, 250f, 200f, COOL, .45f)),
            luaScript = script,
        )))
    }
}
