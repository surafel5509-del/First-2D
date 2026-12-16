package dev.first2d.projects

import dev.first2d.engine.animation.*
import dev.first2d.engine.audio.Cue
import dev.first2d.engine.effects.Emission
import dev.first2d.engine.scene.*
import dev.first2d.engine.script.*
import dev.first2d.engine.sprite.Sprite
import org.json.JSONArray
import org.json.JSONObject

/** Explicit version check: a newer project must never be silently rewritten by an older editor. */
object ProjectJson {
    private const val VERSION = 2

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
                Prefab(getString("name"), getJSONObject("prototype").readObject(), getString("id"))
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
                            it.optBoolean("tankShooter", false))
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
        obj.parentId?.let { put("parent", it) }
        if (obj.zIndex != 0) put("zIndex", obj.zIndex)
        if (obj.tags.isNotEmpty()) put("tags", JSONArray().apply { obj.tags.forEach { put(it) } })
    }

    private fun JSONObject.readObject(): GameObject = GameObject(
        id = getString("id"), name = getString("name"), layer = Layer.valueOf(getString("layer")),
        role = Role.valueOf(getString("role")), visible = getBoolean("visible"),
        prefabId = if (has("prefab")) getString("prefab") else null,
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
        parentId = if (has("parent")) getString("parent") else null,
        zIndex = optInt("zIndex", 0),
        tags = optJSONArray("tags")?.let { arr -> List(arr.length()) { arr.getString(it) } } ?: emptyList(),
    )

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
