package dev.first2d.editor

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Game
import dev.first2d.engine.core.Point
import dev.first2d.engine.render.*
import dev.first2d.projects.*
import dev.first2d.runtime.*
import kotlin.math.min

internal enum class Page { HOME, PROJECTS, TEMPLATES, NEW, WORKSPACE }
internal sealed interface Dialog {
    data class Options(val project: Project) : Dialog
    data class Remove(val project: Project) : Dialog
    data object Settings : Dialog
    data object Help : Dialog
}

/** All mutable editor/UI state is confined to the host's UI thread. */
class Studio(internal val host: StudioHost, internal val store: ProjectStore, restoreProject: String? = null) : CanvasScreen(host::redraw) {
    internal val prefs = Preferences(host)
    internal val listScroll = Scroll()
    internal val helpScroll = Scroll()
    internal var page = Page.HOME
    internal var dialog: Dialog? = null
    internal var projects = emptyList<Project>()
    internal var search = ""
    internal var byName = false
    internal var draft = ""
    internal var template = Template.BLANK
    internal var workspace: Workspace? = null
        private set
    internal val project: Project? get() = workspace?.session?.project
    val projectId: String? get() = project?.id
    private var demo: Player? = null
    private var previous = Page.HOME
    private var loaded = false
    private var failed = false
    private var busy = false
    private var transfer: String? = null
    internal var notice = ""
        private set
    private var noticeUntil = 0L

    init { load(restoreProject) }

    private fun load(restore: String?) {
        failed = false
        disk(store::load) { library ->
            loaded = true
            projects = library.projects
            if (library.failures.isNotEmpty()) inform("${library.failures.size} project(s) could not be read. Files left intact.")
            projects.find { it.id == restore }?.let(::open)
        }
    }

    private fun <T> disk(task: () -> T, success: (T) -> Unit) {
        if (busy) return
        busy = true
        host.disk(task) { result ->
            busy = false
            result.fold(success) { error ->
                failed = !loaded
                inform(error.message ?: "Storage error. Check available space and try again.")
            }
            host.redraw()
        }
    }

    internal fun inform(message: String) {
        notice = message.take(100)
        noticeUntil = System.currentTimeMillis() + 3200
        host.redraw(3250)
        host.redraw()
    }

    internal fun go(destination: Page) {
        controls.cancel()
        if (destination == Page.NEW || destination == Page.WORKSPACE) {
            if (page != Page.NEW) previous = page
        }
        dialog = null
        page = destination
        if (page != Page.WORKSPACE && workspace != null) {
            val lastSaved = projects.firstOrNull { it.id == projectId }
            if (lastSaved != null) host.disk({ store.pruneAssets(lastSaved) }) {}
            workspace = null
        }
        if (page == Page.PROJECTS) { listScroll.reset(); search = "" }
        host.redraw()
    }

    internal fun start(template: Template = Template.BLANK) {
        this.template = template
        draft = suggestName(if (template == Template.BLANK) "Untitled game" else template.title, projects)
        go(Page.NEW)
    }

    internal fun playDemo() {
        controls.cancel()
        demo = Player(Starfall.create(), host.audio, editor = false, exit = ::closeDemo)
        host.redraw()
    }

    private fun closeDemo() {
        controls.cancel(); host.audio.stop(); demo = null; host.redraw()
    }

    internal fun editShowcase() {
        val result = Starfall.create(suggestName(Starfall.TITLE, projects))
        disk({ store.save(result) }) { remember(result); open(result) }
    }

    internal fun create() {
        val name = validated(draft) ?: return
        val result = template.create(name)
        disk({ store.save(result) }) { remember(result); open(result) }
    }

    private fun validated(value: String, except: String? = null): String? = try {
        projectName(value, projects, except)
    } catch (error: IllegalArgumentException) {
        inform(error.message ?: "Invalid name.")
        null
    }

    internal fun remember(updated: Project) {
        projects = listOf(updated) + projects.filterNot { it.id == updated.id }
    }

    internal fun open(value: Project) {
        workspace = Workspace(this, value)
        go(Page.WORKSPACE)
    }

    internal fun backup(value: Project) {
        if (busy) return
        busy = true; dialog = null; transfer = "Preparing backup…"
        val name = value.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "_") + ".first2d.zip"
        host.saveBackup(name, { store.archive.write(value, it) }) { result ->
            busy = false; transfer = null
            result?.fold({ inform("Backup saved: $it") }, { inform(it.message ?: "Could not save the backup.") })
            host.redraw()
        }
    }

    internal fun importBackup() {
        if (busy) return
        busy = true; transfer = "Restoring project…"
        val existing = projects
        host.openBackup({ store.archive.restore(it, existing) }) { result ->
            busy = false; transfer = null
            result?.fold({ remember(it); open(it); inform("Restored ${it.name} as a new project.") },
                { inform(it.message ?: "Unreadable project backup.") })
            host.redraw()
        }
    }

    internal fun rename(value: Project) {
        dialog = null
        host.input("Rename project", value.name) { input ->
            val name = validated(input, value.id) ?: return@input
            val changed = value.copy(name = name, modified = System.currentTimeMillis())
            disk({ store.save(changed) }) { remember(changed) }
        }
    }

    internal fun duplicate(value: Project) {
        dialog = null
        val name = suggestName(value.name.take(NAME_LIMIT - 5).trimEnd() + " copy", projects)
        disk({ store.duplicate(value, name) }) { remember(it); inform("Created ${it.name}") }
    }

    internal fun delete(value: Project) {
        dialog = null
        host.setText("save.${value.id}", null)
        disk({ store.delete(value) }) { projects = projects.filterNot { it.id == value.id } }
    }

    override fun back(): Boolean {
        when {
            demo != null -> closeDemo()
            busy -> return true
            dialog != null -> dialog = null
            page == Page.HOME -> return false
            workspace?.consumeBack() == true -> Unit
            page == Page.NEW || page == Page.WORKSPACE -> go(previous)
            else -> go(Page.HOME)
        }
        host.redraw()
        return true
    }

    override val running get() = super.running || workspace?.sheet == Sheet.COMPONENTS ||
        (workspace?.sheet == Sheet.ANIMATION && workspace?.animation?.playing == true)
    override fun pause() {
        super.pause()
        workspace?.takeIf { it.audition != null }?.stopSound()
        workspace?.animation?.takeIf { it.playing }?.toggle()
    }

    override val game: Game? get() = demo?.game ?: workspace?.preview?.game

    override fun draw(ui: Ui) {
        demo?.let { it.draw(ui); return }
        val surface = ui.s
        when {
            failed -> ui.button(ui.screen.centered(216f, 52f), "Retry loading", "refresh-cw", true) { load(null) }
            !loaded -> surface.splash(ui.screen)
            page == Page.WORKSPACE -> workspace!!.draw(ui)
            else -> hub(ui)
        }
        dialog?.let { drawDialog(ui, it) }
        transfer?.let { message ->
            val box = ui.screen.centered(336f, 84f)
            surface.rect(ui.screen, 0x9f000000.toInt()); ui.panel(box)
            surface.text(message, box.cx, box.cy, 18f, Theme.text, Weight.MEDIUM, Align.CENTER)
        }
        if (busy) controls.clear()
        if (System.currentTimeMillis() < noticeUntil) {
            val width = min(ui.w - 32f, surface.textWidth(notice, 15f, Weight.MEDIUM) + 40f)
            val toast = Box((ui.w - width) / 2f, ui.h - 66f, width, 46f)
            surface.rect(toast, Theme.text, 10f)
            ui.label(notice, toast.x + 20f, toast.cy, width - 40f, 15f, Theme.bg, Weight.MEDIUM)
        }
    }

    override fun zoom(x: Float, y: Float, factor: Float): Boolean {
        val camera = workspace?.viewport?.camera ?: return false
        val here = Point(x / scale, y / scale)
        if (game != null || dialog != null || workspace?.sheet != null || here !in camera.view) return false
        controls.cancel()
        camera.zoomAt(here, factor)
        host.redraw()
        return true
    }
}
