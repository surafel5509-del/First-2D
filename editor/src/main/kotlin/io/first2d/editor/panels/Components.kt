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
    e.body?.let { if (section("Rigid body", "box", Ink.GOLD) { e.body = null; e.joint = null }) data("Physics", it) { e.body = it } }
    e.animation?.let { if (section("Animation", "film", Ink.VIOLET) { e.animation = null }) data("Animation", it) { e.animation = it } }
    e.tiles?.let { if (section("Tile layer", "grid-3x3", Ink.GREEN) { e.tiles = null }) data("Tiles", it) { e.tiles = it } }
    e.light?.let { if (section("Light", "lightbulb", Ink.GOLD) { e.light = null }) data("Light", it) { e.light = it } }
    e.emitter?.let { if (section("Particles", "sparkles", Ink.VIOLET) { e.emitter = null }) data("Particles", it) { e.emitter = it } }
    e.sound?.let { if (section("Audio", "volume-2", Ink.CYAN) { e.sound = null }) data("Audio", it) { e.sound = it } }
    e.widget?.let { if (section("UI", "panels-top-left", Ink.BLUE) { e.widget = null }) data("Widget", it) { e.widget = it } }
    if (e.script.isNotEmpty() && section("Script", "file-code-2", Ink.CYAN) { e.script = "" }) {
        asset("Script", e.script, setOf("lua")) { e.script = it }
        gap()
    }
}

internal fun Inspector.addComponent(e: Entity) {
    fun add(type: io.first2d.editor.ComponentType) = Option(type.title, type.icon) { doc.edit { type.add(e) } }
    ui.menu(buildList {
        io.first2d.editor.Components.registry.missing(e).forEach { add(it) }
        // Scripts are files, not registered types: the browser owns the list.
        app.browser.files.filter { it.endsWith(".lua") }.forEach { file ->
            add(Option("Script: ${file.substringAfterLast('/')}", "file-code-2") { doc.edit { e.script = file } })
        }
    })
}
