package io.first2d.project

import io.first2d.engine.*
import kotlin.math.abs

object Validation {
    private val pathSegment = Regex("[A-Za-z0-9][A-Za-z0-9 _.-]{0,95}")
    private val color = Regex("[0-9a-fA-F]{8}")
    private val identifier = Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+")
    val orientations = listOf("sensorLandscape", "sensorPortrait", "fullSensor")
    val permissions = setOf("INTERNET", "VIBRATE", "ACCESS_NETWORK_STATE")

    fun asset(name: String): String {
        require(name.length in 1..240 && name.split('/').all {
            pathSegment.matches(it) && !it.endsWith('.') && !it.endsWith(' ')
        }) { "Invalid asset path: $name" }
        return name
    }

    fun project(p: Project) {
        require(p.format == FORMAT_VERSION && p.title.isNotBlank() && p.title.length <= 80)
        require(p.start in p.scenes.indices && p.scenes.map { it.name }.distinct().size == p.scenes.size) {
            "Select a start scene and use unique scene names"
        }
        android(p.android)
        with(p.mix) { require(master in 0f..1f && music in 0f..1f && sfx in 0f..1f) }
        for (scene in p.scenes) {
            require(scene.name.isNotBlank() && scene.viewWidth in 1f..65536f && scene.viewHeight in 1f..65536f)
            require(scene.gravity in -1000f..1000f && color.matches(scene.background) && color.matches(scene.ambient))
            if (scene.postShader.isNotEmpty()) asset(scene.postShader)
            val world = World(scene)
            for (entity in scene.entities) {
                try { entity(entity, world) } catch (ex: IllegalArgumentException) {
                    throw IllegalArgumentException("${entity.name}: ${ex.message}", ex)
                }
            }
        }
    }

    /** Shared by the project and the export pipeline so a staged build is never less checked. */
    fun android(settings: AndroidSettings) {
        with(settings) {
            require(appName.isNotBlank() && appName.length <= 80 && packageId.matches(identifier)) { "Invalid Android app name or package" }
            require(versionCode in 1..2_100_000_000 && versionName.matches(Regex("[a-zA-Z0-9._-]{1,50}"))) { "Invalid app version" }
            require(orientation in orientations && permissions.all { it in Validation.permissions })
            if (icon.isNotEmpty()) asset(icon)
        }
    }

    private fun entity(e: Entity, world: World) {
        require(e.name.isNotBlank()) { "Object name required" }
        with(e.transform) {
            require(abs(x) <= 1e7f && abs(y) <= 1e7f && z.isFinite() && rotation.isFinite())
            require(abs(scaleX) in .001f..1000f && abs(scaleY) in .001f..1000f) { "Invalid scale" }
        }
        for (name in e.references()) asset(name)
        e.sprite?.run {
            require(width in .01f..65536f && height in .01f..65536f && color.matches(tint) && parallax in -10f..10f)
        }
        e.camera?.run { require(zoom in .01f..100f && (follow == 0 || world[follow] != null)) }
        e.body?.run {
            require(width in 1f..65536f && height in 1f..65536f && density in 0f..10000f)
            require(friction in 0f..100f && restitution in 0f..1f && gravityScale in -100f..100f)
            require(category in 1..65535 && mask in 0..65535)
            if (collider == Collider.POLYGON) polygon(points)
        }
        e.joint?.run {
            require(other != e.id && e.body != null && world[other]?.body != null && length in 1f..65536f) { "Joint needs two bodies" }
        }
        e.animation?.run {
            require(start in clips.indices && clips.map { it.name }.toSet().size == clips.size)
            for (clip in clips) {
                require(clip.fps in .01f..240f && clip.name.isNotBlank() && clip.blend in 0f..600f)
                require(clip.next.isEmpty() || clips.any { it.name == clip.next })
                for (f in clip.frames) require(f.x >= 0 && f.y >= 0 && f.w in 1..65536 && f.h in 1..65536)
                var previous = -1f
                for (key in clip.keys) {
                    require(key.time in 0f..86400f && key.time > previous && key.x.isFinite() && key.y.isFinite())
                    require(key.scale in 0f..1000f && key.rotation.isFinite())
                    previous = key.time
                }
            }
        }
        e.tiles?.let(::tiles)
        e.emitter?.let(::emitter)
        e.light?.run {
            require(Validation.color.matches(this.color) && radius in 1f..65536f && intensity in 0f..10f)
            require(mask in 0..65535 && rays in 4..1024)
        }
        e.sound?.run { require(volume in 0f..1f && fadeIn in 0f..600f && range in 0f..1e7f) }
        e.widget?.run {
            require(Validation.color.matches(this.color) && Validation.color.matches(background))
            require(width in 1f..65536f && height in 1f..65536f && value in 0f..1f)
            var id = parent
            var depth = 0
            while (id != 0) {
                val container = world[id]?.widget
                require(++depth <= 32 && container != null && container.kind in setOf(WidgetKind.COLUMN, WidgetKind.ROW, WidgetKind.SCROLL)) {
                    "Parent must be a layout; cycles are not allowed"
                }
                id = container.parent
            }
        }
    }

    fun tiles(layer: TileLayer) = with(layer) {
        require(columns in 1..4096 && rows in 1..4096 && columns * rows <= 1_048_576 && size in 1..2048)
        require(cells.size == columns * rows && cells.all { it in 0..1_000_000 })
        require(animated in 0..1_000_000 && count in 1..10000 && fps in .01f..240f)
        if (image.isNotEmpty()) asset(image)
    }

    fun emitter(p: Emitter) = with(p) {
        require(life in .01f..600f && rate in 0f..5000f && burst in 0..4096)
        require(speed.isFinite() && gravity.isFinite() && spread.isFinite() && spin.isFinite())
        require(startSize in 0f..65536f && endSize in 0f..65536f && color.matches(from) && color.matches(to))
        if (texture.isNotEmpty()) asset(texture)
        // Professional controls. Ranges are wide but finite: a NaN here would propagate into every
        // particle and is not recoverable at runtime.
        require(angle.isFinite() && angle in -3600f..3600f) { "Emitter angle must be finite" }
        require(wind.isFinite() && abs(wind) <= 100000f) { "Emitter wind must be finite" }
        require(radius.isFinite() && radius in 0f..65536f) { "Emitter radius must be 0..65536" }
        require(damping in 0f..32f) { "Damping is a per-second fraction, 0..32" }
        require(speedSpread in 0f..2f && lifeSpread in 0f..1f && sizeSpread in 0f..1f && spinSpread in 0f..2f) {
            "Emitter spread values are fractions: speed 0..2, the rest 0..1"
        }
        require(prewarm in 0f..30f) { "Prewarm is seconds, 0..30" }
        require(maxParticles in 1..4096) { "An emitter may keep 1..4096 particles alive" }
        require(pulse in 0f..1f && pulseRate in .01f..60f) { "Pulse is 0..1 at 0.01..60 Hz" }
    }

    /** Reject degenerate and concave fixtures before entering native Box2D. */
    fun polygon(p: FloatArray) {
        require(p.size in 6..16 && p.size % 2 == 0 && p.all { abs(it) <= 32768f }) { "Use 3–8 convex vertices" }
        var sign = 0f
        for (a in p.indices step 2) {
            val b = (a + 2) % p.size
            val dx = p[b] - p[a]
            val dy = p[b + 1] - p[a + 1]
            require(dx * dx + dy * dy >= 1f) { "Polygon edge too short" }
            for (c in p.indices step 2) if (c != a && c != b) {
                val cross = dx * (p[c + 1] - p[a + 1]) - dy * (p[c] - p[a])
                if (sign == 0f) sign = cross
                require(abs(cross) > .1f && sign * cross > 0) { "Polygon must be convex and ordered" }
            }
        }
    }
}

fun Entity.references(): List<String> = listOfNotNull(
    sprite?.image, sprite?.normal, sprite?.shader, sound?.file, tiles?.image, emitter?.texture,
    widget?.image, widget?.font, script
).filter(String::isNotEmpty)
