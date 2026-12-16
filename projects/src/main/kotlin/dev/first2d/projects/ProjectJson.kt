package dev.first2d.projects

import dev.first2d.engine.animation.*
import dev.first2d.engine.audio.Cue
import dev.first2d.engine.behaviour.*
import dev.first2d.engine.effects.Emission
import dev.first2d.engine.physics.BodyType
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Weight
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.*
import dev.first2d.engine.sprite.Sprite
import org.json.JSONArray
import org.json.JSONObject

/**
 * Explicit version check: a newer project must never be silently rewritten by an older editor.
 *
 * Format 1: the v0.1 standalone game. Format 2: lights, Lua and terrain. Format 3: parent/child
 * hierarchy, behaviours, and the world's camera, shadow and rigid-body settings. Each format only
 * adds keys, so an older document decodes with the new features at their defaults.
 */
object ProjectJson {
    private const val VERSION = 3

    fun encode(project: Project): String = JSONObject().apply {
        put("format", VERSION)
        put("id", project.id)
        put("name", project.name)
        put("modified", project.modified)
        put("active", project.active)
        project.config?.let { config ->
            put("game", JSONObject().apply {
                put("title", config.title); put("package", config.packageId)
                put("orientation", config.orientation.name); put("icon", config.icon)
            })
        }
        put("sounds", project.sounds.array { sound ->
            put("id", sound.id); put("name", sound.name)
            sound.preset?.let { put("preset", it.name) }
            put("cue", sound.cue.name); put("volume", sound.volume.toDouble())
        })
        put("prefabs", project.prefabs.array { recipe ->
            put("id", recipe.id); put("name", recipe.name)
            put("prototype", JSONObject().apply { writeObject(recipe.prototype) })
        })
        put("images", project.images.array { image ->
            put("id", image.id); put("name", image.name)
            put("width", image.width); put("height", image.height)
        })
        put("scenes", project.scenes.array { scene ->
            put("id", scene.id); put("name", scene.name)
            put("backdrop", scene.backdrop.name)
            if (scene.ambientLight < 1f || scene.lights.isNotEmpty()) {
                put("ambient", scene.ambientLight.toDouble())
                put("lights", scene.lights.array { light ->
                    put("x", light.x.toDouble()); put("y", light.y.toDouble()); put("radius", light.radius.toDouble())
                    put("color", light.color); put("intensity", light.intensity.toDouble())
                })
            }
            val world = scene.world
            put("world", JSONObject().apply {
                put("width", world.width); put("height", world.height); put("follow", world.follow)
                put("speed", world.speed); put("jump", world.jump); put("gravity", world.gravity); put("topDown", world.topDown)
                if (world.tankShooter) put("tankShooter", true)
                if (world.camera != CameraSettings()) put("camera", JSONObject().apply {
                    put("deadZoneWidth", world.camera.deadZoneWidth); put("deadZoneHeight", world.camera.deadZoneHeight)
                    put("lookAhead", world.camera.lookAhead); put("smoothing", world.camera.smoothing.toDouble())
                    put("zoom", world.camera.zoom.toDouble())
                })
                if (world.shadows) put("shadows", true)
                if (world.physics != PhysicsSettings()) put("physics", JSONObject().apply {
                    if (world.physics.gravityX != 0) put("gravityX", world.physics.gravityX)
                    world.physics.gravityY?.let { put("gravityY", it) }
                })
            })
            if (scene.luaScript.isNotEmpty()) put("lua", scene.luaScript)
            if (scene.tiles.count > 0) put("terrain", TerrainJson.encode(scene.tiles))
            if (scene.signals.isNotEmpty()) put("signals", scene.signals.array { link ->
                put("event", link.event.name); put("condition", link.condition.name); put("command", link.command.name)
                put("value", link.value); put("millis", link.millis); link.source?.let { put("source", it) }
            })
            put("script", scene.script.array { link ->
                put("event", link.event.name); put("condition", link.condition.name); put("action", link.action.name)
            })
            put("objects", scene.objects.array { writeObject(it) })
        })
    }.toString(2)

    fun decode(text: String): Project = with(JSONObject(text)) {
        require(getInt("format") in 1..VERSION) { "Unsupported project format" }
        Project(
            id = getString("id"), name = getString("name"), modified = getLong("modified"), active = getString("active"),
            config = optJSONObject("game")?.let { config ->
                GameConfig(config.getString("title"), config.getString("package"),
                    Orientation.valueOf(config.getString("orientation")),
                    if (config.has("icon")) config.getString("icon") else null)
            },
            sounds = if (!has("sounds")) emptyList() else objects("sounds") {
                SoundAsset(getString("name"), Cue.valueOf(getString("cue")), float("volume"),
                    if (has("preset")) SoundPreset.valueOf(getString("preset")) else null, getString("id"))
            },
            prefabs = if (!has("prefabs")) emptyList() else objects("prefabs") {
                // A parent can never travel with a prefab: the prototype is a root by definition.
                Prefab(getString("name"), getJSONObject("prototype").readObject().copy(parentId = null), getString("id"))
            },
            images = objects("images") {
                ImageAsset(getString("name"), getInt("width"), getInt("height"), getString("id"))
            },
            scenes = objects("scenes") {
                Scene(id = getString("id"), name = getString("name"), backdrop = Backdrop.valueOf(getString("backdrop")),
                    ambientLight = optDouble("ambient", 1.0).toFloat(),
                    luaScript = optString("lua", ""),
                    lights = if (!has("lights")) emptyList() else objects("lights") {
                        PointLight(getDouble("x").toFloat(), getDouble("y").toFloat(), getDouble("radius").toFloat(),
                            getInt("color"), getDouble("intensity").toFloat())
                    },
                    tiles = optJSONArray("terrain")?.let(TerrainJson::decode) ?: dev.first2d.engine.tile.TileMap(),
                    world = optJSONObject("world")?.let {
                        World(it.getInt("width"), it.getInt("height"), it.getBoolean("follow"),
                            it.getInt("speed"), it.getInt("jump"), it.getInt("gravity"), it.optBoolean("topDown", false),
                            it.optBoolean("tankShooter", false),
                            camera = it.optJSONObject("camera")?.let { camera ->
                                CameraSettings(camera.optInt("deadZoneWidth", 0), camera.optInt("deadZoneHeight", 0),
                                    camera.optInt("lookAhead", 0), camera.optDouble("smoothing", 0.0).toFloat(),
                                    camera.optDouble("zoom", 1.0).toFloat())
                            } ?: CameraSettings(),
                            shadows = it.optBoolean("shadows", false),
                            physics = it.optJSONObject("physics")?.let { physics ->
                                PhysicsSettings(physics.optInt("gravityX", 0), if (physics.has("gravityY")) physics.getInt("gravityY") else null)
                            } ?: PhysicsSettings())
                    } ?: World(),
                    signals = if (!has("signals")) emptyList() else objects("signals") {
                        Signal(Event.valueOf(getString("event")), Condition.valueOf(getString("condition")),
                            Command.valueOf(getString("command")), getString("value"),
                            if (has("source")) getString("source") else null, getInt("millis"))
                    },
                    script = if (!has("script")) platformer else objects("script") {
                        Link(Trigger.valueOf(getString("event")), Condition.valueOf(getString("condition")),
                            Effect.valueOf(getString("action")))
                    },
                    objects = objects("objects") { readObject() })
            },
        )
    }

    private fun JSONObject.writeObject(obj: GameObject) {
        put("id", obj.id); put("name", obj.name)
        obj.prefabId?.let { put("prefab", it) }
        obj.parentId?.let { put("parent", it) }
        if (obj.behaviours.isNotEmpty()) put("behaviours", JSONArray(obj.behaviours.map(::encodeBehaviour)))
        put("layer", obj.layer.name); put("visible", obj.visible); put("role", obj.role.name)
        put("sprite", JSONObject().put("key", obj.sprite.key).put("opacity", obj.sprite.opacity.toDouble()))
        obj.sprite.animation?.let { put("animation", encodeAnimation(it)) }
        val c = obj.components
        if (c != Components()) put("components", JSONObject().apply {
            put("dx", c.dx); put("dy", c.dy); put("periodMs", c.periodMs); put("spin", c.spin); put("hitbox", c.hitbox)
            put("emission", c.emission.name); put("rate", c.rate)
        })
        put("transform", JSONObject().apply {
            val t = obj.transform
            put("x", t.x.toDouble()); put("y", t.y.toDouble())
            put("width", t.width.toDouble()); put("height", t.height.toDouble()); put("rotation", t.rotation.toDouble())
        })
    }

    private fun JSONObject.readObject(): GameObject = GameObject(
        id = getString("id"), name = getString("name"), layer = Layer.valueOf(getString("layer")),
        role = Role.valueOf(getString("role")), visible = getBoolean("visible"),
        prefabId = if (has("prefab")) getString("prefab") else null,
        parentId = if (has("parent")) getString("parent") else null,
        behaviours = if (!has("behaviours")) emptyList() else objects("behaviours") { decodeBehaviour() },
        components = optJSONObject("components")?.let {
            Components(it.getInt("dx"), it.getInt("dy"), it.getInt("periodMs"), it.getInt("spin"), it.getInt("hitbox"),
                Emission.valueOf(it.optString("emission", "NONE")), it.optInt("rate", 12))
        } ?: Components(),
        sprite = getJSONObject("sprite").let { sprite ->
            Sprite(sprite.getString("key"), sprite.float("opacity"), optJSONObject("animation")?.let(::decodeAnimation))
        },
        transform = with(getJSONObject("transform")) {
            Transform(float("x"), float("y"), float("width"), float("height"), float("rotation"))
        },
    )

    /** Every field is written, so a document stays readable when defaults change between releases. */
    private fun encodeBehaviour(behaviour: Behaviour): JSONObject = when (behaviour) {
        is Text -> JSONObject().apply {
            put("kind", "Text"); put("value", behaviour.value); put("size", behaviour.size.toDouble())
            put("color", behaviour.color); put("weight", behaviour.weight.name); put("align", behaviour.align.name)
            put("dx", behaviour.dx.toDouble()); put("dy", behaviour.dy.toDouble()); put("width", behaviour.width.toDouble())
        }
        is RigidBody -> JSONObject().apply {
            put("kind", "RigidBody"); put("type", behaviour.type.name); put("shape", behaviour.shape.name)
            put("density", behaviour.density.toDouble()); put("restitution", behaviour.restitution.toDouble())
            put("friction", behaviour.friction.toDouble()); put("gravityScale", behaviour.gravityScale.toDouble())
            put("linearDamping", behaviour.linearDamping.toDouble()); put("angularDamping", behaviour.angularDamping.toDouble())
            put("fixedRotation", behaviour.fixedRotation); put("sensor", behaviour.sensor)
        }
        is Light -> JSONObject().apply {
            put("kind", "Light"); put("radius", behaviour.radius.toDouble()); put("color", behaviour.color)
            put("intensity", behaviour.intensity.toDouble()); put("flicker", behaviour.flicker.toDouble())
            put("dx", behaviour.dx.toDouble()); put("dy", behaviour.dy.toDouble())
        }
        is Patrol -> JSONObject().apply {
            put("kind", "Patrol"); put("speed", behaviour.speed.toDouble()); put("mode", behaviour.mode.name)
            put("waypoints", behaviour.waypoints.array { waypoint ->
                put("dx", waypoint.dx.toDouble()); put("dy", waypoint.dy.toDouble()); put("wait", waypoint.wait.toDouble())
            })
        }
        is Chase -> JSONObject().apply {
            put("kind", "Chase"); put("radius", behaviour.radius.toDouble()); put("speed", behaviour.speed.toDouble())
            put("repath", behaviour.repath.toDouble())
        }
    }

    /** Missing optional keys fall back to the authored defaults, which is how older and hand-edited documents read in. */
    private fun JSONObject.decodeBehaviour(): Behaviour = when (val kind = getString("kind")) {
        "Text" -> Text(getString("value"), float("size"), getInt("color"), Weight.valueOf(optString("weight", "MEDIUM")),
            Align.valueOf(optString("align", "CENTER")), float("dx"), float("dy"), float("width"))
        "RigidBody" -> RigidBody(BodyType.valueOf(optString("type", "DYNAMIC")), BodyShape.valueOf(optString("shape", "BOX")),
            float("density"), float("restitution"), float("friction"), float("gravityScale"), float("linearDamping"),
            float("angularDamping"), getBoolean("fixedRotation"), getBoolean("sensor"))
        "Light" -> Light(float("radius"), getInt("color"), float("intensity"), float("flicker"), float("dx"), float("dy"))
        "Patrol" -> {
            val waypoints = getJSONArray("waypoints")
            Patrol(List(waypoints.length()) { i ->
                with(waypoints.getJSONObject(i)) { PatrolWaypoint(float("dx"), float("dy"), float("wait")) }
            }, float("speed"), PatrolMode.valueOf(optString("mode", "PING_PONG")))
        }
        "Chase" -> Chase(float("radius"), float("speed"), float("repath"))
        else -> throw IllegalArgumentException("Unsupported behaviour: $kind")
    }

    private fun encodeAnimation(value: SpriteAnimation) = JSONObject().apply {
        put("columns", value.columns); put("rows", value.rows); put("default", value.default.name)
        put("clips", value.clips.array { clip ->
            put("motion", clip.motion.name); put("name", clip.name); put("fps", clip.fps)
            val frames = JSONArray()
            clip.frames.forEach { frames.put(it) }
            put("frames", frames)
        })
    }

    private fun decodeAnimation(value: JSONObject) = with(value) {
        val clips = objects("clips") {
            val frames = getJSONArray("frames")
            Clip(Motion.valueOf(getString("motion")), List(frames.length()) { frames.getInt(it) },
                getInt("fps"), getString("name"))
        }
        SpriteAnimation(getInt("columns"), getInt("rows"), clips, Motion.valueOf(getString("default")))
    }

    private fun JSONObject.float(key: String) = getDouble(key).toFloat()
    private fun <T> JSONObject.objects(key: String, read: JSONObject.() -> T): List<T> {
        val array = getJSONArray(key)
        return List(array.length()) { array.getJSONObject(it).read() }
    }
    private fun <T> List<T>.array(write: JSONObject.(T) -> Unit) = JSONArray().also { array ->
        forEach { item -> array.put(JSONObject().apply { write(item) }) }
    }
}
