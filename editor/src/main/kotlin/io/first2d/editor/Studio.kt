package io.first2d.editor

import com.badlogic.gdx.*
import com.badlogic.gdx.Input.Keys
import com.badlogic.gdx.utils.ScreenUtils
import com.badlogic.gdx.utils.Timer
import io.first2d.editor.model.*
import io.first2d.editor.panels.*
import io.first2d.editor.ui.*
import io.first2d.project.*
import io.first2d.runtime.GameHost
import io.first2d.runtime.Player
import io.first2d.runtime.graphics.Resources
import io.first2d.runtime.graphics.SceneRenderer
import ktx.app.KtxApplicationAdapter
import ktx.app.KtxInputAdapter
import java.io.File
import kotlin.math.min

/** Implementations return callbacks on the GL thread, not Android's UI thread. */
interface Host {
    val projects: File
    fun prompt(title: String, current: String, multiline: Boolean, submit: (String) -> Unit)
    fun pick(submit: (name: String, file: File) -> Unit)
    fun share(file: File, name: String)
    /** Ask for a directory (Android SAF tree, desktop chooser) for staged exports. */
    fun stage(submit: (directory: File) -> Unit)
}

class Studio(val host: Host) : KtxApplicationAdapter {
    val library = Library(host.projects)
    val layout = Workspace(host.projects.resolve("workspace.properties"))
    val pointer = Pointer()
    val logs = ArrayDeque<String>()
    lateinit var ui: Ui
    lateinit var doc: Document
    lateinit var store: ProjectStore
    lateinit var resources: Resources
    lateinit var renderer: SceneRenderer
    lateinit var hierarchy: Hierarchy
    lateinit var inspector: Inspector
    lateinit var browser: Browser
    lateinit var scenePanel: ScenePanel
    lateinit var shell: Shell
    val scriptEditor get() = _scriptEditor
    private lateinit var _scriptEditor: io.first2d.editor.panels.ScriptEditor
    val mixer get() = _mixer
    private lateinit var _mixer: io.first2d.editor.panels.AudioMixer
    var player: Player? = null
        private set
    private var gameHost: GameHost? = null
    val stats = io.first2d.runtime.Stats()
    /** Searchable launcher for every command, opened with Ctrl+K. */
    val palette = io.first2d.editor.ui.CommandPalette()
    private val keys = object : KtxInputAdapter {
        override fun keyDown(keycode: Int): Boolean {
            if (palette.open) return paletteKey(keycode, 0.toChar())
            return if (::_scriptEditor.isInitialized && _scriptEditor.isOpen) scriptKey(keycode, false) else shortcut(keycode)
        }
        override fun keyTyped(character: Char): Boolean {
            if (palette.open) return paletteKey(0, character)
            return if (::_scriptEditor.isInitialized && _scriptEditor.isOpen) scriptKey(0, true, character) else false
        }
    }
    /** The script editor owns the keyboard while it is open; typing must never reach a shortcut. */
    /**
     * While the palette is open it owns the keyboard: arrows and Enter drive it, and typing filters
     * rather than reaching a shortcut or the script editor.
     */
    private fun paletteKey(keycode: Int, character: Char): Boolean {
        if (!palette.open) return false
        when (keycode) {
            Keys.ESCAPE, Keys.BACK -> palette.close()
            Keys.ENTER, Keys.NUMPAD_ENTER -> {
                val command = palette.chosen()
                palette.close()
                attempt { command?.run() }
            }
            Keys.UP -> palette.move(-1)
            Keys.DOWN, Keys.TAB -> palette.move(1)
            Keys.BACKSPACE, Keys.DEL -> palette.backspace()
            Keys.PAGE_UP -> repeat(5) { palette.move(-1) }
            Keys.PAGE_DOWN -> repeat(5) { palette.move(1) }
            else -> if (character != 0.toChar()) palette.type(character)
        }
        return true
    }

    private fun scriptKey(keycode: Int, typ: Boolean, character: Char = 0.toChar()): Boolean {
        val editor = _scriptEditor
        val ctrl = Gdx.input.isKeyPressed(Keys.CONTROL_LEFT) || Gdx.input.isKeyPressed(Keys.CONTROL_RIGHT)
        val shift = Gdx.input.isKeyPressed(Keys.SHIFT_LEFT) || Gdx.input.isKeyPressed(Keys.SHIFT_RIGHT)
        if (ctrl && !typ) return editor.handleShortcut(keycode, true, shift)
        if (typ) return editor.handleKey(0, character)
        return editor.handleKey(keycode, 0.toChar())
    }
    private var idle: Timer.Task? = null
    private var lastSave = 0L
    private val mobile get() = Gdx.app.type == Application.ApplicationType.Android

    override fun create() {
        ui = Ui(pointer).apply { touch = mobile }
        val recent = library.recent()
        val last = recent.firstOrNull { it.root.name == layout.project } ?: recent.firstOrNull()
        try { open(last ?: library.create("Cloud Hop", true)) }
        catch (ex: Exception) {
            report("Open failed: ${ex.message}. Original files retained.")
            open(library.create("Recovered workspace", true))
        }
        if (mobile) {
            Gdx.input.setCatchKey(Input.Keys.BACK, true)
            idle = Timer.schedule(object : Timer.Task() {
                override fun run() = Gdx.graphics.requestRendering()
            }, 1f, 1f)
        }
    }
    fun open(project: ProjectStore) {
        val next = Document(project.load())
        if (::store.isInitialized) {
            if (doc.dirty) save()
            stop(); resources.dispose(); renderer.dispose(); gameHost?.dispose(); mixer.dispose()
        }
        store = project; doc = next
        layout.project = project.root.name; layout.home(); layout.active = Dock.PROJECT
        resources = Resources(Gdx.files.absolute(store.assets.absolutePath), ::report)
        renderer = SceneRenderer(resources)
        gameHost = GameHost(Gdx.files.absolute(store.assets.absolutePath))
        hierarchy = Hierarchy(this); browser = Browser(this); inspector = Inspector(this)
        scenePanel = ScenePanel(this); shell = Shell(this)
        _scriptEditor = io.first2d.editor.panels.ScriptEditor(this)
        _mixer = io.first2d.editor.panels.AudioMixer(this)
        updateInput()
        layout.save()
        lastSave = System.currentTimeMillis()
        report("Opened ${doc.project.title}")
    }
    fun report(message: String) {
        if (logs.size >= 300) logs.removeFirst()
        logs.addLast(message.take(2000))
        Gdx.app.log("First2D", message)
    }
    fun attempt(action: () -> Unit) {
        try { action() } catch (ex: Exception) {
            report("Error: ${ex.message ?: ex.javaClass.simpleName}")
            layout.active = Dock.CONSOLE; layout.dock = true
        }
        Gdx.graphics.requestRendering()
    }
    fun ask(title: String, initial: String = "", multiline: Boolean = false, submit: (String) -> Unit) {
        host.prompt(title, initial, multiline) { value -> attempt { submit(if (multiline) value else value.trim()) } }
    }
    fun save() {
        if (doc.editing) doc.finish()
        store.save(doc.project); doc.saved(); layout.save()
        lastSave = System.currentTimeMillis()
    }
    private fun updateInput() {
        val mux = InputMultiplexer(keys)
        player?.let { mux.addProcessor(it) }
        mux.addProcessor(pointer)
        Gdx.input.inputProcessor = mux
    }
    /**
     * Starts a playtest. [fullscreen] hands the whole window to the game; the default stays in the
     * scene dock so a designer can keep editing around it. Both share one Player, so behaviour
     * cannot drift between the two views.
     */
    fun play(fullscreen: Boolean = false) {
        if (player != null) { stop(); return }
        if (doc.editing) doc.finish()
        player = Player(doc.project, doc.index, resources, gameHost, ::report)
        layout.game = true
        layout.fullscreen = fullscreen
        layout.paused = false
        // A playtest is a fresh start, so the cursor is released for the game's own input.
        pointer.reset()
        updateInput(); report("Playing ${doc.scene.name}" + if (fullscreen) " (fullscreen)" else "")
    }
    /**
     * Flips the world-space debug overlay. It lives here rather than in the palette because a
     * `lateinit` panel's backing field cannot be read through `::` from another file.
     */
    fun toggleDebug() {
        if (!::scenePanel.isInitialized) return
        scenePanel.debug.showBodies = !scenePanel.debug.showBodies
    }

    fun stop() {
        player?.dispose(); player = null
        layout.game = false
        layout.fullscreen = false
        layout.paused = false
        pointer.reset(); updateInput()
    }
    override fun resize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val scale = when {
            width < height -> width / 544f
            mobile -> min(width / 1010f, height / 520f)
            else -> min(width / 1300f, height / 760f).coerceIn(.78f, 1.45f)
        }.coerceAtLeast(.4f)
        pointer.scale = scale
        ui.size(width, height, scale)
    }
    override fun render() {
        // Fullscreen play owns the whole backbuffer: no shell, no docks, no status bar. It is the
        // same Player and the same view object the docked view uses, so what is played here is
        // exactly what an exported build shows.
        val playing = player
        if (playing != null && layout.fullscreen) {
            ScreenUtils.clear(0f, 0f, 0f, 1f)
            playing.paused = layout.paused
            playing.frame(renderer, Gdx.graphics.deltaTime, 0, 0,
                Gdx.graphics.backBufferWidth, Gdx.graphics.backBufferHeight)
            renderOverlay()
            return
        }
        ScreenUtils.clear(.065f, .071f, .087f, 1f)
        ui.begin()
        val modal = ::_scriptEditor.isInitialized && _scriptEditor.isOpen
        val mixing = ::_mixer.isInitialized && _mixer.open
        // Both overlays are modal, so the panels behind them must not react to the click that lands in them.
        if (modal || mixing) ui.blocked = true
        shell.draw()
        if (modal) {
            _scriptEditor.draw(io.first2d.editor.ui.Area(0, 0, ui.w, ui.h))
            if (pointer.pressed) _scriptEditor.click(pointer.x, pointer.y)
        } else if (mixing) _mixer.draw(io.first2d.editor.ui.Area(0, 0, ui.w, ui.h))
        ui.blocked = false
        if (player == null) scenePanel.sheetEditor.update(Gdx.graphics.deltaTime)
        // Drawn last so it sits over docks, overlays and the canvas alike.
        ui.drawPalette(palette)
        attempt { ui.finish() }
        stats.sample(Gdx.graphics.deltaTime, doc.scene.entities.count { it.enabled }, renderer.draws,
            renderer.sprites, renderer.tiles, resources.textures)
        if (!doc.editing && doc.dirty && System.currentTimeMillis() - lastSave > 12000L) {
            lastSave = System.currentTimeMillis()
            attempt { save() }
        }
        if (mobile) Gdx.graphics.isContinuousRendering = player?.paused == false || pointer.held ||
            (::_scriptEditor.isInitialized && _scriptEditor.isOpen) || (::_mixer.isInitialized && _mixer.open)
    }
    /** Escape hint and a way back out, drawn over fullscreen play. */
    private fun renderOverlay() {
        ui.begin()
        val hint = "Esc  exit fullscreen" + if (layout.paused) "     Paused" else ""
        ui.text(hint, 18, ui.h - 26, 420, io.first2d.editor.ui.Ink.SOFT, 13)
        ui.icon("minimize-2", ui.w - 34, 22, 18, io.first2d.editor.ui.Ink.SOFT)
        // `hit` already folds the click into the hover test, so it is the whole condition.
        if (ui.hit(ui.w - 46, 8, 38, 38)) ui.later { layout.fullscreen = false }
        ui.finish()
    }

    override fun pause() {
        player?.suspend()
        pointer.reset()
        attempt { save() }
    }
    /**
     * Leaving the app clears the input multiplexer on Android, so a Studio that was backgrounded
     * for a moment came back ignoring every tap. `open()` has run before this can be called, so
     * the processor can be rebuilt unconditionally.
     */
    override fun resume() {
        updateInput()
        Gdx.graphics.requestRendering()
    }
    override fun dispose() {
        idle?.cancel()
        attempt { save() }
        player?.dispose(); renderer.dispose(); resources.dispose(); ui.dispose(); gameHost?.dispose()
    }
}
