package io.first2d.editor

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input.Keys
import io.first2d.editor.model.Tool
import io.first2d.editor.ui.Option
import io.first2d.engine.*
import io.first2d.project.Archive
import io.first2d.project.BuildKind
import io.first2d.project.Exporter
import io.first2d.project.OutputKind
import io.first2d.project.Codec
import io.first2d.project.atomicWrite
import java.io.File
import java.nio.file.Files

internal fun Studio.shortcut(key: Int): Boolean {
    val ctrl = Gdx.input.isKeyPressed(Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Keys.CONTROL_RIGHT)
    if (key == Keys.ESCAPE || key == Keys.BACK) {
        when {
            ui.menuOpen -> ui.closeMenu()
            doc.editing -> { pointer.reset(); doc.cancel() }
            // Leaving fullscreen keeps playing; a second Escape returns to the editor.
            layout.fullscreen -> { layout.fullscreen = false; Gdx.graphics.requestRendering() }
            player != null -> stop()
            layout.maximize -> layout.maximize = false
            else -> projectMenu()
        }
        return true
    }
    // Space or P pauses fullscreen play without leaving it, which is what a playtest needs.
    if (layout.fullscreen && player != null && (key == Keys.SPACE || key == Keys.P)) {
        layout.paused = !layout.paused
        return true
    }
    // The palette is checked before every other Ctrl shortcut, because it must be reachable from
    // any state: playing, mid-transaction, or with a modal editor open.
    if (ctrl && key == Keys.K) {
        if (palette.open) palette.close() else palette.show(commands())
        return true
    }
    // Ctrl+Shift+P stages the archive the Android workflow consumes. It must be tested before the
    // plain Ctrl+P check, which would otherwise swallow it and start Play instead.
    if (ctrl && key == Keys.P && Gdx.input.isKeyPressed(Keys.SHIFT_LEFT)) { attempt { ciArchive() }; return true }
    // F5 plays fullscreen, Shift+F5 plays in the dock, so both are one keystroke away.
    if (key == Keys.F5 || ctrl && key == Keys.P) {
        val fullscreen = !Gdx.input.isKeyPressed(Keys.SHIFT_LEFT)
        attempt { play(fullscreen) }
        return true
    }
    if (player != null || doc.editing) return false
    attempt {
        if (ctrl) when (key) {
            Keys.S -> save()
            Keys.Z -> if (Gdx.input.isKeyPressed(Keys.SHIFT_LEFT)) doc.redo() else doc.undo()
            Keys.Y -> doc.redo()
            Keys.C -> doc.copy()
            Keys.V -> doc.paste()
            Keys.D -> doc.duplicate()
            Keys.G -> group()
            Keys.A -> doc.selected.addAll(doc.scene.entities.map { it.id })
        } else when (key) {
            Keys.DEL, Keys.FORWARD_DEL -> doc.delete()
            Keys.F -> focus()
            Keys.Q -> layout.tool = Tool.PAN
            Keys.W -> layout.tool = Tool.MOVE
            Keys.E -> layout.tool = Tool.ROTATE
            Keys.R -> layout.tool = Tool.SCALE
            Keys.F2 -> rename()
        }
    }
    return true
}

fun Studio.focus() {
    val t = doc.primary?.transform ?: return layout.home()
    layout.x = t.x; layout.y = t.y
}
fun Studio.rename() = doc.primary?.let { e -> ask("Object name", e.name) { doc.edit { e.name = it } } }
fun Studio.group() = ask("Group name (empty to ungroup)", doc.primary?.group.orEmpty()) { doc.group(it) }

fun Studio.objectMenu() {
    if (player != null) return
    ui.menu(buildList {
        if (doc.primary != null) {
            add(Option("Focus selection    F", "focus", ::focus))
            add(Option("Rename    F2", "pencil") { rename() })
            add(Option("Duplicate    Ctrl+D", "copy-plus", doc::duplicate))
            add(Option("Copy    Ctrl+C", "copy", doc::copy))
            add(Option("Group    Ctrl+G", "group", ::group))
            add(Option("Delete    Del", "trash-2", doc::delete))
        }
        if (doc.canPaste) add(Option("Paste    Ctrl+V", "clipboard", doc::paste))
        add(Option("Add object", "plus", ::createMenu))
    })
}

fun Studio.createMenu() {
    fun create(name: String, body: Entity.() -> Unit) = doc.add(name) {
        transform.x = layout.x; transform.y = layout.y; transform.layer = 1
        body()
    }
    ui.menu(listOf(
        Option("Empty object", "box") { create("Object") {} },
        Option("Sprite", "image") { create("Sprite") { sprite = Sprite() } },
        Option("Camera", "camera") { create("Camera") { camera = Camera().apply { active = doc.world.camera() == null } } },
        Option("UI element", "panels-top-left") {
            ui.menu(WidgetKind.entries.map { kind -> Option(kind.name, "type") {
                doc.add(kind.name) { widget = Widget(kind).apply { text = kind.name } }
            } })
        },
        Option("Tile layer", "grid-3x3") { create("Tiles") { tiles = TileLayer() } },
        Option("Point light", "lightbulb") { create("Light") { light = Light() } },
        Option("Particle emitter", "sparkles") { create("Particles") { emitter = Emitter() } },
        Option("Audio source", "volume-2") { create("Audio") { sound = AudioSource() } }
    ))
}

fun Studio.sceneMenu() {
    ui.menu(buildList {
        doc.project.scenes.forEachIndexed { index, scene ->
            add(Option(scene.name, if (index == doc.index) "check" else "layers") {
                doc.switchScene(index); layout.home()
            })
        }
        add(Option("New scene", "plus") { ask("New scene name") { doc.addScene(it) } })
        add(Option("Duplicate scene", "copy") { ask("New scene name", doc.scene.name + " copy") { doc.addScene(it, true) } })
        add(Option("Rename scene", "pencil") { ask("Scene name", doc.scene.name) { doc.edit { doc.scene.name = it } } })
        add(Option("Use as start scene", "flag") { doc.edit { doc.project.start = doc.index } })
        add(Option("Scene settings", "settings-2", ::sceneSettings))
    })
}

private fun Studio.sceneSettings() {
    val s = doc.scene
    ui.menu(listOf(
        Option("Gravity: ${s.gravity} m/s²", "arrow-down") { ask("Gravity", s.gravity.toString()) { doc.edit { s.gravity = it.toFloat() } } },
        Option("View width: ${s.viewWidth}", "monitor") { ask("Width", s.viewWidth.toString()) { doc.edit { s.viewWidth = it.toFloat() } } },
        Option("View height: ${s.viewHeight}", "monitor") { ask("Height", s.viewHeight.toString()) { doc.edit { s.viewHeight = it.toFloat() } } },
        Option("Clear color: ${s.background}", "palette") { ask("RRGGBBAA", s.background) { doc.edit { s.background = it } } },
        Option("Ambient: ${s.ambient}", "sun") { ask("RRGGBBAA", s.ambient) { doc.edit { s.ambient = it } } },
        Option("Post shader", "file-code-2") { ask("Fragment shader asset", s.postShader) { doc.edit { s.postShader = it } } }
    ))
}

fun Studio.projectMenu() {
    if (player != null) return
    ui.menu(buildList {
        add(Option("New blank project", "folder-plus") { ask("Project name") { open(library.create(it, false)) } })
        add(Option("New platformer", "gamepad-2") { ask("Project name", "Cloud Hop") { open(library.create(it, true)) } })
        add(Option("Recent projects", "history") {
            ui.menu(library.recent().map { recent ->
                val name = runCatching { recent.load().title }.getOrNull()
                Option(name ?: "Recover ${recent.root.name.take(6)}", "folder") {
                    if (name == null) recent.recover()
                    open(recent)
                }
            })
        })
        add(Option("Open .f2d archive", "folder-open") {
            host.pick { _, file -> attempt { file.inputStream().use { open(Archive.unpack(it, library.destination())) } } }
        })
        add(Option("Rename project", "pencil") { ask("Project title", doc.project.title) { doc.edit { doc.project.title = it } } })
        add(Option("Save    Ctrl+S", "save") { save(); report("Saved ${doc.project.title}") })
        if (store.backup.isFile) add(Option("Restore previous save", "history") {
            ask("Type RESTORE to replace this project") { if (it == "RESTORE") { store.recover(); doc.saved(); open(store) } }
        })
        add(Option("Edit settings (JSON)", "settings") {
            val settings = Codec.encode(doc.project.android)
            ask("Game settings", settings, true) { doc.edit { doc.project.android = Codec.read(AndroidSettings::class.java, it) } }
        })
        add(Option("Export project", "upload", ::archive))
        add(Option("Stage Android export", "package") { host.stage { path -> attempt { stageBuild(path) } } })
        add(Option("Stage for CI (.f2d)", "git-branch") { attempt { ciArchive() } })
    }, 12, 48)
}
/**
 * Writes the project as a `.f2d` archive and hands it to the platform share sheet. The CI workflow
 * reads the same format with the same unpacker, so what is shared here is exactly what a build
 * consumes — there is no second staging path to keep in sync.
 */
fun Studio.ciArchive() {
    save()
    val path = store.root.resolve("ci.f2d")
    Archive.pack(store, path.outputStream())
    val name = doc.project.title.replace(Regex("[^a-zA-Z0-9_-]"), "_") + ".f2d"
    host.share(path, name)
    report("Staged $name for CI: commit it as projects/$name and run the Build APK workflow")
}

fun Studio.archive() {
    save()
    val path = store.root.resolve("publish.f2d")
    Archive.pack(store, path.outputStream())
    host.share(path, doc.project.title.replace(Regex("[^a-zA-Z0-9_-]"), "_") + ".f2d")
    report("Project archive prepared for Android SDK host")
}
/** Writes the validated export input the Android module consumes, then plans the build. */
fun Studio.stageBuild(directory: File) = attempt {
    save()
    Exporter.stage(doc.project, store, directory)
    val environment = System.getenv()
    for ((label, kind, output) in listOf(
        Triple("debug APK", BuildKind.DEBUG, OutputKind.APK),
        Triple("release AAB", BuildKind.RELEASE, OutputKind.AAB)
    )) {
        val request = try { Exporter.request(directory, kind, output, environment) } catch (ex: IllegalArgumentException) {
            report("$label plan: ${ex.message}"); continue
        }
        report("$label: " + request.display())
    }
    report("Export staged in ${directory.path}")
}
