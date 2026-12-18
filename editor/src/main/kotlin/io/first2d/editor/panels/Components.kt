package io.first2d.editor.panels

import io.first2d.editor.ui.*
import io.first2d.engine.*
import io.first2d.runtime.graphics.Resources

internal fun Inspector.components(e: Entity) {
    if (section("Transform", "move", Ink.BLUE)) with(e.transform) {
        pair("Position", x, y) { a, b -> x = a; y = b }
        number("Rotation", rotation) { rotation = it }
        pair("Scale", scaleX, scaleY) { a, b -> scaleX = a; scaleY = b }
        gap()
    }
    e.sprite?.run {
        if (section("Sprite Renderer", "image", Ink.GREEN) { e.sprite = null }) {
            asset("Sprite", image, Resources.IMAGE_TYPES + "atlas") { image = it }
            if (image.endsWith(".atlas")) field("Region", region) { region = it }
            color("Color", tint) { tint = it }
            pair("Size", width, height, "WH") { a, b -> width = a; height = b }
            field("Layer", e.transform.layer.toString()) { e.transform.layer = it.toInt() }
            number("Z order", e.transform.z) { e.transform.z = it }
            choice("Blending", blend, Blend.entries) { blend = it }
            number("Parallax", parallax) { parallax = it }
            asset("Normal", normal, Resources.IMAGE_TYPES) { normal = it }
            asset("Shader", shader, setOf("frag")) { shader = it }
            gap()
        }
    }
    e.camera?.run {
        if (section("Camera", "camera", Ink.BLUE) { e.camera = null }) {
            toggle("Active", active) { on ->
                if (on) doc.scene.entities.forEach { it.camera?.active = false }
                active = on
            }
            number("Zoom", zoom) { zoom = it }
            field("Follow ID", follow.toString()) { follow = it.toInt() }
            gap()
        }
    }
    e.body?.let { b ->
        if (section("Rigid body", "box", Ink.GOLD) { e.body = null; e.joint = null }) {
            choice("Motion", b.motion, Motion.entries) { b.motion = it }
            choice("Collider", b.collider, Collider.entries) { b.collider = it }
            pair("Size", b.width, b.height, "WH") { w, h -> b.width = w; b.height = h }
            number("Density", b.density) { b.density = it }
            number("Friction", b.friction) { b.friction = it }
            number("Restitution", b.restitution) { b.restitution = it }
            number("Gravity scale", b.gravityScale) { b.gravityScale = it }
            toggle("Sensor", b.sensor) { b.sensor = it }
            toggle("Lock rotation", b.lockRotation) { b.lockRotation = it }
            field("Category", b.category.toString()) { b.category = it.toIntOrNull() ?: b.category }
            field("Mask", b.mask.toString()) { b.mask = it.toIntOrNull() ?: b.mask }
            gap()
        }
    }
    e.sprite?.let { sp ->
        if (section("Sprite", "image", Ink.BLUE) { e.sprite = null }) {
            asset("Image", sp.image, io.first2d.runtime.graphics.Resources.IMAGE_TYPES) { sp.image = it }
            pair("Size", sp.width, sp.height, "WH") { w, h -> sp.width = w; sp.height = h }
            color("Tint", sp.tint) { sp.tint = it }
            choice("Blend", sp.blend, Blend.entries) { sp.blend = it }
            number("Parallax", sp.parallax) { sp.parallax = it }
            field("Atlas region", sp.region) { sp.region = it.trim() }
            asset("Shader", sp.shader, setOf("frag")) { sp.shader = it }
            gap()
        }
    }
    e.light?.let { l ->
        if (section("Light", "lightbulb", Ink.GOLD) { e.light = null }) {
            toggle("Directional", l.directional) { l.directional = it }
            color("Color", l.color) { l.color = it }
            number("Radius", l.radius) { l.radius = it.coerceIn(1f, 8192f) }
            number("Intensity", l.intensity) { l.intensity = it.coerceIn(0f, 8f) }
            toggle("Shadows", l.shadows) { l.shadows = it }
            field("Rays", l.rays.toString()) { l.rays = (it.toIntOrNull() ?: l.rays).coerceIn(8, 512) }
            gap()
        }
    }
    e.emitter?.let { em ->
        if (section("Particles", "sparkles", Ink.VIOLET) { e.emitter = null }) {
            asset("Texture", em.texture, io.first2d.runtime.graphics.Resources.IMAGE_TYPES) { em.texture = it }
            // A preset is a starting point, never a lock: it writes the fields and the designer
            // keeps every control below.
            action("Preset  ·  ${ParticlePresets.nameFor(em)}", "wand-2") {
                ui.menu(ParticlePresets.all.map { preset ->
                    Option(preset.name, "sparkles") { doc.edit { preset.apply(em) } }
                })
            }
            toggle("Playing", em.playing) { em.playing = it }
            gap()
            number("Rate", em.rate) { em.rate = it.coerceIn(0f, 2000f) }
            field("Burst", em.burst.toString()) { em.burst = (it.toIntOrNull() ?: em.burst).coerceIn(0, 4096) }
            field("Max alive", em.maxParticles.toString()) {
                em.maxParticles = (it.toIntOrNull() ?: em.maxParticles).coerceIn(1, 4096)
            }
            number("Life", em.life) { em.life = it.coerceIn(.05f, 60f) }
            number("Life ±", em.lifeSpread) { em.lifeSpread = it.coerceIn(0f, 1f) }
            gap()
            number("Angle", em.angle) { em.angle = it }
            number("Speed", em.speed) { em.speed = it.coerceIn(0f, 4000f) }
            number("Speed ±", em.speedSpread) { em.speedSpread = it.coerceIn(0f, 2f) }
            number("Spread", em.spread) { em.spread = it.coerceIn(0f, 360f) }
            number("Radius", em.radius) { em.radius = it.coerceIn(0f, 4096f) }
            gap()
            number("Gravity", em.gravity) { em.gravity = it }
            number("Wind", em.wind) { em.wind = it }
            number("Damping", em.damping) { em.damping = it.coerceIn(0f, 16f) }
            number("Spin", em.spin) { em.spin = it }
            number("Spin ±", em.spinSpread) { em.spinSpread = it.coerceIn(0f, 2f) }
            gap()
            pair("Size", em.startSize, em.endSize, "SE") { a, b -> em.startSize = a; em.endSize = b }
            number("Size ±", em.sizeSpread) { em.sizeSpread = it.coerceIn(0f, 1f) }
            choice("Ramp", em.ramp, Ramp.entries) { em.ramp = it }
            color("From", em.from) { em.from = it }
            color("To", em.to) { em.to = it }
            gap()
            number("Pulse", em.pulse) { em.pulse = it.coerceIn(0f, 1f) }
            number("Pulse Hz", em.pulseRate) { em.pulseRate = it.coerceIn(.01f, 60f) }
            number("Prewarm s", em.prewarm) { em.prewarm = it.coerceIn(0f, 30f) }
            gap()
        }
    }
    e.sound?.let { s2 ->
        if (section("Audio", "volume-2", Ink.CYAN) { e.sound = null }) {
            asset("File", s2.file, setOf("wav", "ogg")) { s2.file = it }
            choice("Bus", s2.bus, Bus.entries) { s2.bus = it }
            number("Volume", s2.volume) { s2.volume = it.coerceIn(0f, 1f) }
            number("Fade in", s2.fadeIn) { s2.fadeIn = it.coerceAtLeast(0f) }
            number("Range", s2.range) { s2.range = it.coerceAtLeast(0f) }
            toggle("Loop", s2.loop) { s2.loop = it }
            toggle("Play on start", s2.autoPlay) { s2.autoPlay = it }
            gap()
        }
    }
    e.tiles?.let { if (section("Tile layer", "grid-3x3", Ink.GREEN) { e.tiles = null }) data("Tiles", it) { e.tiles = it } }
    e.animation?.let { if (section("Animation", "film", Ink.VIOLET) { e.animation = null }) data("Animation", it) { e.animation = it } }
    e.widget?.let { if (section("UI", "panels-top-left", Ink.BLUE) { e.widget = null }) data("Widget", it) { e.widget = it } }
    if (e.script.isNotEmpty() && section("Script", "file-code-2", Ink.CYAN) { e.script = "" }) {
        asset("Script", e.script, setOf("lua")) { e.script = it }
        action("Edit script", "file-code-2") { ui.openScript(app, e.script) }
        gap()
    }
}

internal fun Inspector.addComponent(e: Entity) {
    fun add(type: io.first2d.editor.ComponentType) = Option(type.title, type.icon) { doc.edit { type.add(e) } }
    ui.menu(buildList {
        io.first2d.editor.Components.registry.missing(e).forEach { add(it) }
        add(Option("New script and attach", "file-code-2") { app.browser.newScript(e.id) })
        // Scripts are files, not registered types: the browser owns the list.
        app.browser.files.filter { it.endsWith(".lua") }.forEach { file ->
            add(Option("Script: ${file.substringAfterLast('/')}", "file-code-2") { doc.edit { e.script = file } })
        }
    })
}
