package io.first2d.verification

import io.first2d.editor.model.Document
import io.first2d.engine.*
import io.first2d.project.ProjectStore
import java.io.File

fun documentChecks() = suite("editor / multi-object transactions") {
    val doc = Document(ProjectStore(File(".")).load())
    check(doc.primary?.name == "Player")
    doc.select(1, true)
    doc.group("Test")
    doc.duplicate()
    check(doc.selected.size == 2 && doc.primary!!.name == "Main Camera copy")
    doc.undo(); check(doc.world[1]?.group == "Test")
    doc.redo(); doc.delete(); check(doc.selected.isEmpty())
    doc.select(2)
    doc.begin()
    for (i in 1..100) doc.primary!!.transform.x = i.toFloat()
    doc.finish(); doc.undo()
    check(doc.primary!!.transform.x == -204f)
    rejects { doc.edit { doc.primary!!.transform.scaleX = 0f } }
    check(doc.primary!!.transform.scaleX == 1f && !doc.editing)
    doc.addScene("Clone", true)
    check(doc.scene.name == "Clone" && doc.world[2] !== doc.project.scenes[0].entities[1])
    doc.undo(); check(doc.scene.name == "Sky Meadow")
}

/** The component registry is the extension point; plugins must be able to add types safely. */
fun extensionChecks() = suite("component registry") {
    val registry = io.first2d.editor.ComponentRegistry().apply {
        register(io.first2d.editor.ComponentType("Sprite", "image", 0, { it.sprite != null }) { it.sprite = io.first2d.engine.Sprite() })
        register(io.first2d.editor.ComponentType("Body", "box", 1, { it.body != null }) { it.body = io.first2d.engine.RigidBody() })
    }
    val e = io.first2d.engine.Entity()
    check(registry.missing(e).map { it.title } == listOf("Sprite", "Body")) { "Ordering must follow registration order" }
    registry.all.first { it.title == "Sprite" }.add(e)
    check(e.sprite != null) { "Adding a component must mutate the entity" }
    check(registry.missing(e).map { it.title } == listOf("Body")) { "Present components must not be offered again" }
    rejects { registry.register(io.first2d.editor.ComponentType("sprite", "image", present = { false }) { }) }
    // The built-in set is complete and unique, so the Add menu covers every component.
    val builtIn = io.first2d.editor.Components.registry.all.map { it.title }
    check(builtIn.toSet().size == builtIn.size)
    check(builtIn.containsAll(listOf("Sprite Renderer", "Rigid body", "Camera", "Animation", "Tile layer",
        "Particle emitter", "Light", "Audio source", "UI element"))) { "Missing built-in component types: $builtIn" }
    // Every built-in add function must produce a component the inspector can then show.
    for (type in io.first2d.editor.Components.registry.all) {
        val target = io.first2d.engine.Entity()
        type.add(target)
        check(type.present(target)) { "${type.title} did not mark itself present" }
    }
}
