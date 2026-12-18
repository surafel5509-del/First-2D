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

/**
 * The script editor edits a file, not the document, so its invariants are its own: the buffer and
 * the caret must never desynchronise, undo must not lose text, and the save path must refuse
 * anything it would write outside the project.
 */
fun scriptEditorChecks(root: File) = suite("script editor") {
    val original = "function update(dt)\n  velocity(10, 0)\nend\n"
    val file = io.first2d.editor.model.ScriptFile("Scripts/Player.lua", original)
    // The trailing newline is the empty final line, so a saved file is byte-identical to the one read.
    check(file.text == original) { "Round trip changed the text: ${file.text.replace("\n", "\\n")}" }
    check(!file.dirty) { "A freshly opened file is not dirty" }

    // Typing inserts at the caret and marks the buffer dirty.
    file.caret(1, 2)
    file.insert("-- ")
    check(file.line(1) == "  -- velocity(10, 0)") { "Insert went to the wrong place: ${file.line(1)}" }
    check(file.column == 5) { "Caret did not follow the insert: ${file.column}" }
    check(file.dirty) { "Editing did not mark the file dirty" }

    // Undo restores exactly, and redo replays it.
    check(file.undoEdit()) { "Undo was unavailable after an edit" }
    check(file.line(1) == "  velocity(10, 0)") { "Undo did not restore the line: ${file.line(1)}" }
    check(file.redoEdit()) { "Redo was unavailable after undo" }
    check(file.line(1) == "  -- velocity(10, 0)") { "Redo did not replay the edit" }

    // Enter, backspace at column 0 and delete at end of line join and split correctly.
    val lines = io.first2d.editor.model.ScriptFile("a.lua", "abc\ndef")
    lines.caret(0, 1)
    lines.newline()
    check(lines.text == "a\nbc\ndef") { "Enter split wrongly: ${lines.text.replace("\n", "\\n")}" }
    check(lines.row == 1 && lines.column == 0) { "Caret did not move to the new line" }
    lines.backspace()
    check(lines.text == "abc\ndef") { "Backspace at column 0 did not join: ${lines.text.replace("\n", "\\n")}" }
    check(lines.row == 0 && lines.column == 1) { "Caret did not return to the join point" }
    lines.caret(0, 3)
    lines.delete()
    check(lines.text == "abcdef") { "Delete at end of line did not join: ${lines.text.replace("\n", "\\n")}" }

    // The caret can never leave the buffer, whatever the pointer or page keys do.
    val guard = io.first2d.editor.model.ScriptFile("b.lua", "one\ntwo")
    guard.caret(99, 99)
    check(guard.row == 1 && guard.column == 3) { "Caret escaped the buffer: ${guard.row},${guard.column}" }
    guard.caret(-5, -5)
    check(guard.row == 0 && guard.column == 0)
    io.first2d.editor.model.ScriptFile("c.lua", "").let {
        check(it.lineCount == 1 && it.line(0).isEmpty()) { "An empty file must still have one line" }
    }

    // Revert restores the file on disk and clears the dirty flag; save keeps the new text.
    val revert = io.first2d.editor.model.ScriptFile("d.lua", "keep me")
    revert.insert("X")
    check(revert.dirty && revert.text == "Xkeep me")
    revert.revert()
    check(!revert.dirty && revert.text == "keep me") { "Revert did not restore the file: ${revert.text}" }
    revert.caret(0, 0)
    revert.insert("Y")
    check(revert.text == "Ykeep me") { "Caret was not at the start: ${revert.text}" }
    revert.saved()
    check(!revert.dirty && revert.text == "Ykeep me") { "Save must keep the buffer and clear dirty" }

    revert.insert("Z")
    revert.revert()
    check(revert.text == "Ykeep me") { "Revert must restore the last save, not the first version opened" }

    // Validation rejects what the editor must not write.
    check(io.first2d.editor.model.ScriptFile.validate("print(1)") == null)
    check(io.first2d.editor.model.ScriptFile.validate("a\u0000b") != null) { "NUL bytes must be rejected" }
    check(io.first2d.editor.model.ScriptFile.validate("x".repeat(300 * 1024)) != null) { "Oversize must be rejected" }
    check(io.first2d.editor.model.ScriptFile.validate("\n".repeat(5000)) != null) { "Too many lines must be rejected" }

    // The phone's multiline editor is a single validated, undoable buffer edit.
    val mobile = io.first2d.editor.model.ScriptFile("mobile.lua", "old\ntext")
    mobile.replaceAll("new\r\ntext\n")
    check(mobile.text == "new\ntext\n" && mobile.dirty) { "Multiline replacement failed" }
    check(mobile.undoEdit() && mobile.text == "old\ntext") { "Multiline undo failed" }
    check(mobile.redoEdit() && mobile.text == "new\ntext\n") { "Multiline redo failed" }
    rejects { mobile.replaceAll("bad\u0000text") }
    check(mobile.text == "new\ntext\n") { "Invalid text changed the buffer" }

    val scratchAssets = java.nio.file.Files.createTempDirectory("f2d-script-assets").toFile()
    try {
        val path = io.first2d.editor.model.ScriptAssets.create(scratchAssets, "Player")
        check(path == "Scripts/Player.lua") { "Unexpected new script path: $path" }
        val created = scratchAssets.resolve(path)
        check(created.readText().contains("function update(dt)")) { "Missing starter callback" }
        rejects { io.first2d.editor.model.ScriptAssets.create(scratchAssets, "Player.lua") }
        check(created.readText() == io.first2d.editor.model.ScriptAssets.TEMPLATE) { "Existing script overwritten" }
        for (bad in listOf("../escape", "a/b", "", ".hidden")) {
            rejects { io.first2d.editor.model.ScriptAssets.create(scratchAssets, bad) }
        }
        val doc = Document(io.first2d.project.ProjectStore(root).load())
        val entity = doc.scene.entities.first()
        val id = entity.id
        val old = entity.script
        doc.edit { entity.script = path }
        check(doc.world[id]?.script == path) { "Script attachment failed" }
        doc.undo()
        check(doc.world[id]?.script == old) { "Undo attachment failed" }
        doc.redo()
        check(doc.world[id]?.script == path) { "Redo attachment failed" }
    } finally { scratchAssets.deleteRecursively() }

    // Only existing, in-project text files can be opened. The sample ships real scripts to check with.
    val assets = root.resolve("assets")
    check(io.first2d.editor.panels.scriptBlocker(assets, "Scripts/Player.lua") == null) { "The sample script must open" }
    check(io.first2d.editor.panels.scriptBlocker(assets, "../project.json") != null) { "Traversal must be refused" }
    check(io.first2d.editor.panels.scriptBlocker(assets, "Scripts/Missing.lua") != null) { "Missing files must be refused" }
    check(io.first2d.editor.panels.isScript("Scripts/Player.lua")) { "Lua must be considered a script" }
    check(!io.first2d.editor.panels.isScript("Sprites/Player.png")) { "A PNG is not a script" }

    // A script written through the editor's own path is loadable by the engine afterwards.
    val scratch = File.createTempFile("f2d-script", ".lua").apply { deleteOnExit() }
    val written = io.first2d.editor.model.ScriptFile("t.lua", "function update(dt)\n  emit('tick')\nend")
    io.first2d.project.atomicWrite(scratch, written.text.toByteArray())
    check(scratch.readText().contains("emit('tick')")) { "atomicWrite lost the script text" }
}

/** The undo history is bounded by bytes, not characters, and a drag is one step rather than many. */
fun undoBudgetChecks() = suite("undo budget") {
    val root = sampleRoot()
    val doc = Document(io.first2d.project.ProjectStore(root).load())
    // A budget smaller than one document would let a single entry evict everything, so the cap must
    // always keep at least one step: undo after one edit has to work.
    doc.select(doc.scene.entities.first().id)
    doc.edit { doc.scene.entities.first().transform.x += 10f }
    check(doc.canUndo) { "One edit must always leave an undo step" }
    doc.undo()
    check(!doc.canUndo) { "Undo of the only step left something behind" }

    // Many edits keep the history bounded and never grow without limit.
    val name = doc.scene.entities.first().name
    repeat(300) { i -> doc.edit { doc.scene.entities.first().name = "$name$i" } }
    var undone = 0
    while (doc.canUndo && undone < 1000) { doc.undo(); undone++ }
    check(undone <= io.first2d.editor.model.Document.MAX_HISTORY_STEPS) { "History kept $undone steps" }
    check(undone > 1) { "History was evicted too aggressively: $undone steps" }

    // Non-ASCII text costs more bytes than characters, so the budget must be measured in bytes.
    val fat = Document(io.first2d.project.ProjectStore(root).load())
    repeat(40) { i -> fat.edit { fat.scene.entities.first().name = "é".repeat(4000) + i } }
    check(fat.canUndo) { "Byte-heavy edits discarded the whole history" }
}
