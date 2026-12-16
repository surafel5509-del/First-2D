package dev.first2d.projects

import dev.first2d.engine.behaviour.*
import dev.first2d.engine.core.Point
import dev.first2d.engine.physics.BodyType
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Weight
import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite
import org.json.JSONArray
import org.json.JSONObject
import kotlin.test.*

class ProjectJsonTest {
    private val crate = GameObject("Crate", Transform(300f, 200f, 40f, 40f), Sprite("crate"), Role.SOLID, behaviours = listOf(
        RigidBody(density = 2f, friction = .6f, restitution = .25f),
        Text("Supplies", 18f, 0xff00ffff.toInt(), Weight.BOLD, Align.LEFT, 4f, -30f, 120f)))
    private val lamp = GameObject("Lamp", Transform(40f, -50f, 16f, 16f), Sprite("lamp"), parentId = crate.id,
        behaviours = listOf(Light(180f, 0xffe0a0ff.toInt(), .8f, .3f, 2f, 3f)))
    private val guard = GameObject("Guard", Transform(500f, 300f, 32f, 32f), Sprite("enemy"), Role.HAZARD, behaviours = listOf(
        Patrol(listOf(PatrolWaypoint(120f, 0f, 1.5f), PatrolWaypoint(0f, 80f)), speed = 60f, mode = PatrolMode.LOOP),
        Chase(radius = 300f, speed = 70f, repath = .25f)))
    private val ball = GameObject("Ball", Transform(600f, 100f, 24f, 24f), Sprite("ball"), behaviours = listOf(
        RigidBody(BodyType.KINEMATIC, BodyShape.CIRCLE, sensor = true, fixedRotation = true, gravityScale = 0f, linearDamping = .5f, angularDamping = 2f)))
    private val hero = GameObject("Player", Transform(100f, 100f, 64f, 64f), pilot, Role.PLAYER)
    private val world = World(1920, 1080, camera = CameraSettings(200, 120, 80, .5f, 1.5f), shadows = true, physics = PhysicsSettings(50, -600))

    @Test fun format3RoundTripsHierarchyBehavioursAndWorldSystems() {
        val project = Project("Lab", listOf(Scene("Lab", objects = listOf(crate, lamp, guard, ball, hero), world = world)),
            prefabs = listOf(Prefab("Crate", crate.asPrototype().copy(behaviours = listOf(RigidBody())))))
        val text = ProjectJson.encode(project)
        assertEquals(project, ProjectJson.decode(text))
        val doc = JSONObject(text)
        assertEquals(3, doc.getInt("format"))
        val lab = doc.getJSONArray("scenes").getJSONObject(0)
        val stored = lab.getJSONObject("world")
        val camera = stored.getJSONObject("camera")
        assertEquals(200, camera.getInt("deadZoneWidth")); assertEquals(120, camera.getInt("deadZoneHeight")); assertEquals(80, camera.getInt("lookAhead"))
        assertEquals(.5f, camera.getDouble("smoothing").toFloat(), 0f); assertEquals(1.5f, camera.getDouble("zoom").toFloat(), 0f)
        assertTrue(stored.getBoolean("shadows"))
        assertEquals(50, stored.getJSONObject("physics").getInt("gravityX")); assertEquals(-600, stored.getJSONObject("physics").getInt("gravityY"))
        val objects = lab.getJSONArray("objects")
        assertEquals(crate.id, objects.getJSONObject(1).getString("parent"), "the lamp hangs under the crate")
        assertFalse(objects.getJSONObject(0).has("parent"), "roots carry no parent key")
        val behaviours = objects.getJSONObject(0).getJSONArray("behaviours")
        assertEquals(listOf("RigidBody", "Text"), List(behaviours.length()) { behaviours.getJSONObject(it).getString("kind") })
        assertEquals("BOLD", behaviours.getJSONObject(1).getString("weight")); assertEquals("LEFT", behaviours.getJSONObject(1).getString("align"))
        assertEquals("CIRCLE", objects.getJSONObject(3).getJSONArray("behaviours").getJSONObject(0).getString("shape"))
        assertEquals("LOOP", objects.getJSONObject(2).getJSONArray("behaviours").getJSONObject(0).getString("mode"))
        assertEquals(project.prefabs.single(), ProjectJson.decode(text).prefabs.single())
    }

    @Test fun olderFormatsGainTheNewSystemsAtTheirDefaults() {
        // Real format-2 document from the v0.2 editor, carrying its lights and Lua script.
        val source = checkNotNull(javaClass.getResource("/tank-v2.json")).readText()
        val legacy = ProjectJson.decode(source)
        assertEquals("Tank Command", legacy.name)
        assertEquals(World(1920, 1080, speed = 230, topDown = true, tankShooter = true), legacy.scene.world)
        assertEquals(CameraSettings(), legacy.scene.world.camera); assertFalse(legacy.scene.world.shadows)
        assertEquals(PhysicsSettings(), legacy.scene.world.physics); assertEquals(Point(0f, 0f), legacy.scene.world.physics.gravity(true))
        assertEquals(3, legacy.scene.lights.size); assertTrue(legacy.scene.luaScript.contains("on_start"))
        assertTrue(legacy.scene.objects.all { it.parentId == null && it.behaviours.isEmpty() })
        assertEquals(legacy, ProjectJson.decode(ProjectJson.encode(legacy)), "the upgraded project survives its own writer")
        assertEquals(3, JSONObject(ProjectJson.encode(legacy)).getInt("format"), "and the next save moves the document forward")
    }

    @Test fun defaultFeaturesLeaveNoTraceInADocument() {
        val text = ProjectJson.encode(Template.CITY.create("Neon Dash"))
        val world = JSONObject(text).getJSONArray("scenes").getJSONObject(0).getJSONObject("world")
        assertFalse(world.has("camera")); assertFalse(world.has("shadows")); assertFalse(world.has("physics"))
        assertFalse(text.contains("\"behaviours\""), "objects without behaviours stay as small as before")
        assertFalse(text.contains("\"parent\""))
        // A gravity of zero on the Y axis is a setting, not the default: the key must survive.
        val space = Template.BLANK.create("Space")
        val weightless = space.replace(space.scene.copy(world = World(topDown = true, physics = PhysicsSettings(0, 0))))
        assertEquals(weightless, ProjectJson.decode(ProjectJson.encode(weightless)))
        assertTrue(ProjectJson.encode(weightless).contains("\"gravityY\": 0"))
    }

    @Test fun unknownOrInvalidFeaturesAreReportedNotGuessed() {
        val base = JSONObject(ProjectJson.encode(Template.CITY.create("Neon Dash")))
        val platform = base.getJSONArray("scenes").getJSONObject(0).getJSONArray("objects").getJSONObject(0)
        platform.put("behaviours", JSONArray().put(JSONObject("""{"kind":"Jetpack"}""")))
        assertEquals("Unsupported behaviour: Jetpack", assertFails { ProjectJson.decode(base.toString()) }.message)
        platform.put("behaviours", JSONArray().put(JSONObject("""{"kind":"Patrol","speed":120,"mode":"LOOP","waypoints":[]}""")))
        assertEquals("A patrol needs 1–${Behaviour.MAX_WAYPOINTS} waypoints.", assertFails { ProjectJson.decode(base.toString()) }.message)
        platform.put("behaviours", JSONArray().put(JSONObject("""{"kind":"RigidBody","type":"DYNAMIC","shape":"DODECAHEDRON"}""")))
        assertFails { ProjectJson.decode(base.toString()) }
        platform.remove("behaviours")
        platform.put("parent", "missing")
        assertEquals("Platform 1: parent object is missing.", assertFails { ProjectJson.decode(base.toString()) }.message)
        assertEquals(3, JSONObject(ProjectJson.encode(Template.CITY.create("Neon Dash"))).getInt("format"))
    }

    @Test fun prefabInstancesInheritBehavioursAndNeverAPlacement() {
        val recipe = Prefab("Crate", crate.asPrototype())
        val placed = recipe.place(Point(500f, 400f), "Crate 2")
        assertNull(placed.parentId); assertEquals(recipe.prototype.behaviours, placed.behaviours)
        assertEquals(500f, placed.transform.x); assertEquals(40f, placed.transform.width, "size follows the recipe")
        val tuned = recipe.copy(prototype = recipe.prototype.copy(behaviours = listOf(RigidBody(density = 3f), Text("Heavy"))))
        val synced = tuned.synchronize(placed)
        assertEquals(tuned.prototype.behaviours, synced.behaviours)
        assertEquals(Point(500f, 400f), synced.transform.position); assertEquals(placed.id, synced.id)
        val restored = ProjectJson.decode(ProjectJson.encode(Template.BLANK.create("X").copy(prefabs = listOf(tuned))))
        assertEquals(tuned.prototype.behaviours, restored.prefabs.single().prototype.behaviours)
        assertEquals(synced, restored.prefabs.single().synchronize(placed))
    }

    @Test fun aPrefabRecipeIsAlwaysARoot() {
        val flag = GameObject("Flag", Transform(0f, -40f, 16f, 16f), Sprite("flag"), Role.GOAL)
        assertEquals("A prefab prototype is a root; start it from asPrototype().", assertFails { Prefab("Flag", flag.copy(parentId = "tower")) }.message)
        val child = flag.copy(parentId = "tower", prefabId = "old")
        assertEquals("A prefab cannot refer to another prefab.", assertFails { Prefab("Flag", flag.copy(prefabId = "old")) }.message)
        val recipe = Prefab("Flag", child.asPrototype())
        assertNull(recipe.prototype.parentId); assertNull(recipe.prototype.prefabId)
        assertEquals(Transform(0f, -40f, 16f, 16f), recipe.prototype.transform, "the offset becomes the recipe's own placement")
        // No writer produces a parent inside a prototype; should one appear, the recipe still loads as a root.
        val doc = JSONObject(ProjectJson.encode(Template.BLANK.create("X").copy(prefabs = listOf(recipe))))
        doc.getJSONArray("prefabs").getJSONObject(0).getJSONObject("prototype").put("parent", "tower")
        assertNull(ProjectJson.decode(doc.toString()).prefabs.single().prototype.parentId)
        assertNull(recipe.place(Point(80f, 60f), "Flag").parentId)
    }
}
