package io.first2d.editor.panels

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.utils.Align
import io.first2d.editor.*
import io.first2d.editor.model.Dock
import io.first2d.editor.ui.*
import io.first2d.engine.*
import io.first2d.project.*
import io.first2d.runtime.graphics.Resources

class Browser(val app: Studio) {
    private val ui get() = app.ui
    private val doc get() = app.doc
    private val layout get() = app.layout
    private val root get() = app.store.assets
    private val thumb = TextureRegion()
    private val tabs = listOf("folder", "square-terminal", "film", "sparkles", "activity")
    private var folder = ""
    private var query = ""
    private var selection = ""
    private var visible = listOf<String>()
    var files = listOf<String>()
        private set
    private var folders = listOf<String>()
    private var drag = ""
    init { refresh() }
    fun refresh() {
        files = root.walkTopDown().filter { it.isFile && !it.name.startsWith('.') }
            .map { it.relativeTo(root).invariantSeparatorsPath }
            .sortedWith(compareBy({ if (it.endsWith(".png")) 0 else 1 }, { it })).toList()
        folders = listOf("") + files.mapNotNull { it.substringBeforeLast('/', "").ifEmpty { null } }.distinct().sorted()
        filter()
    }
    private fun filter() {
        visible = files.filter { (folder.isEmpty() || it.startsWith("$folder/")) && it.contains(query, true) }
        ui.resetScroll("assets")
    }
    fun draw(a: Area) = with(ui) {
        clip(a)
        fill(a.x, a.y, a.w, a.h, Ink.PANEL)
        val head = if (touch) 43 else 37
        val tabW = minOf(117, (a.w - 46) / 5)
        fill(a.x, a.y, a.w, head, Ink.BAR)
        for (tab in Dock.entries) {
            val x = a.x + tab.ordinal * tabW
            val selected = layout.active == tab
            if (selected) {
                fill(x, a.y, tabW, head, Ink.PANEL); fill(x, a.y, tabW, 2, Ink.BLUE)
            }
            icon(tabs[tab.ordinal], x + 21, a.y + head / 2, 16, if (selected) Ink.BLUE else Ink.MUTED)
            text(tab.name.lowercase().replaceFirstChar { it.uppercase() }, x + 37, a.y + head / 2,
                tabW - 39, if (selected) Ink.TEXT else Ink.MUTED, 13, selected)
            if (hit(x, a.y, tabW, head)) later { layout.active = tab }
        }
        if (layout.active == Dock.PROJECT && a.w > 765) {
            val y = a.y + 4
            if (search(query, "Search assets", a.end - 318, y, 165)) later {
                app.ask("Search assets", query) { query = it; filter() }
            }
            if (app.player == null && push("Import", "download", a.end - 141, y, 95, row - 3)) later { import() }
        }
        if (button("chevron-down", "Hide bottom dock", a.end - 39, a.y + 4)) later { layout.dock = false }
        val area = Area(a.x, a.y + head, a.w, a.h - head)
        when (layout.active) {
            Dock.PROJECT -> assets(area)
            Dock.CONSOLE -> console(area)
            Dock.ANIMATION -> animation(area)
            Dock.EFFECTS -> effects(area)
            Dock.PROFILER -> profiler(area)
        }
        clip(null)
        dragAsset()
    }
    private fun assets(a: Area) = with(ui) {
        val sidebar = minOf(layout.left, a.w / 4)
        fill(a.x, a.y, sidebar - 1, a.h, Ink.PANEL)
        fill(a.x + sidebar - 1, a.y, 2, a.h, Ink.BASE)
        val list = Area(a.x, a.y, sidebar, a.h)
        clip(list)
        val top = a.y + 8 - scroll("folders", list, folders.size * row + 16)
        for (i in folders.indices) {
            val y = top + i * row
            val sel = folders[i] == folder
            val inset = if (i == 0) 0 else 20
            if (sel) fill(a.x, y, sidebar - 2, row, Ink.SELECT)
            if (i == 0) icon("chevron-down", a.x + 14, y + row / 2, 13)
            icon(if (sel) "folder-open" else "folder", a.x + 35 + inset, y + row / 2, 16, if (sel) Ink.BLUE else Ink.GOLD)
            text(folders[i].ifEmpty { "Assets" }, a.x + 52 + inset, y + row / 2, sidebar - 64 - inset,
                if (sel) Ink.WHITE else Ink.SOFT, 13, sel)
            if (hit(a.x, y, sidebar, row)) later { folder = folders[i]; filter() }
        }
        val x = a.x + sidebar
        clip(a)
        fill(x, a.y, a.end - x, a.h, Ink.BACK)
        icon("folder", x + 23, a.y + 17, 15, Ink.MUTED)
        text(if (folder.isEmpty()) "Assets" else "Assets    /    $folder", x + 40, a.y + 17, a.end - x - 192, Ink.SOFT, 12)
        if (hit(x, a.y, 116, 34)) later { folder = ""; filter() }
        if (button("plus", "Add asset", a.end - 41, a.y + 2, enabled = app.player == null)) later { assetMenu() }
        text("${visible.size} items", a.end - 160, a.y + 17, 110, Ink.MUTED, 12, align = Align.right)
        val area = Area(x + 8, a.y + 35, a.end - x - 16, a.h - 35)
        clip(area)
        val cols = maxOf(1, area.w / 98)
        val tw = area.w / cols
        val offset = scroll("assets", area, ((visible.size + cols - 1) / cols) * 101, false)
        for (i in visible.indices) {
            val tx = area.x + i % cols * tw
            val ty = area.y + i / cols * 101 - offset
            if (ty >= area.bottom || ty + 100 < area.y) continue
            val file = visible[i]
            val over = hover(tx, ty, tw, 96)
            val active = file == selection
            val thumbWidth = minOf(tw - 14, 98)
            val bx = tx + (tw - thumbWidth) / 2
            card(bx, ty + 1, thumbWidth, 67, if (active) Ink.SELECT else if (over) Ink.HOVER else Ink.BAR)
            val icon = when (file.substringAfterLast('.').lowercase()) {
                "wav", "ogg" -> "audio-lines"
                "lua" -> "file-code-2"
                "png", "jpeg", "jpg" -> "image"
                else -> "file-json"
            }
            if (icon == "image") picture(thumbnail(file), bx + 7, ty + 6, thumbWidth - 14, 56)
            else icon(icon, tx + tw / 2, ty + 35, 31, if (icon == "audio-lines") Ink.VIOLET else Ink.BLUE)
            text(file.substringAfterLast('/'), tx + 2, ty + 82, tw - 4, if (active) Ink.BLUE else Ink.SOFT, 12, align = Align.center)
            if (over && app.player == null) {
                if (pointer.pressed && icon == "image") { drag = file; pointer.capture = "image" }
                if (pointer.click || pointer.context) {
                    val show = pointer.double || pointer.context || active
                    later { selection = file; if (show) fileMenu(file) }
                }
            }
        }
    }
    private fun thumbnail(file: String): TextureRegion {
        val value = app.resources.image(file)
        val anim = doc.scene.entities.firstOrNull { it.sprite?.image == file && it.animation != null }?.animation
        val frame = anim?.clips?.firstOrNull()?.frames?.firstOrNull() ?: return value
        thumb.setRegion(value, frame.x, frame.y, frame.w, frame.h)
        return thumb
    }
    private fun dragAsset() = with(ui) {
        if (pointer.capture != "image" || drag.isEmpty() || !pointer.moved) return@with
        picture(thumbnail(drag), pointer.x - 27, pointer.y - 25, 54, 50)
        val panel = app.scenePanel
        if (pointer.released && !layout.game && panel.bounds.contains(pointer.x, pointer.y)) {
            val x = panel.worldX(pointer.x); val y = panel.worldY(pointer.y)
            later { place(drag, x, y) }
        }
    }
    private fun place(path: String, x: Float, y: Float) {
        val region = thumbnail(path)
        val anim = doc.scene.entities.firstOrNull { it.sprite?.image == path && it.animation != null }?.let { Codec.copy(it).animation }
        doc.add(path.substringAfterLast('/').substringBeforeLast('.')) {
            transform = Transform(x, y).apply { layer = 3 }
            sprite = Sprite(path, region.regionWidth.toFloat(), region.regionHeight.toFloat()); animation = anim
        }
    }
    private fun fileMenu(path: String) {
        ui.menu(buildList {
            if (isScript(path)) {
                add(Option(if (path.endsWith(".lua")) "Edit script" else "Open as text", "file-code-2") { open(path) })
            }
            if (path.substringAfterLast('.').lowercase() in Resources.IMAGE_TYPES) {
                add(Option("Place sprite", "image") { place(path, layout.x, layout.y) })
            }
            add(Option("Export file", "upload") { app.host.share(root.resolve(path), path.substringAfterLast('/')) })
            add(Option("Reload files", "refresh-cw") { app.resources.clear(); refresh() })
        })
    }
    /** Opens a file in the script editor; doubles as the browser's text-file entry point. */
    fun open(path: String) = ui.openScript(app, path)
    private fun assetMenu() = ui.menu(listOf(
        Option("New Lua script", "file-code-2") { newScript() },
        Option("Import asset", "download", ::import),
        Option("Search", "search") { app.ask("Search assets", query) { query = it; filter() } },
        Option("Refresh", "refresh-cw") { app.resources.clear(); refresh() }
    ))
    /** Create a reusable script, optionally attach it to the current object and open it. */
    fun newScript(attachTo: Int? = null) {
        val document = doc
        val scene = doc.scene
        app.ask("New script name", "NewScript") { name ->
            val path = io.first2d.editor.model.ScriptAssets.create(root, name)
            refresh()
            if (attachTo != null) {
                val entity = if (doc === document && doc.scene === scene) doc.world[attachTo] else null
                if (entity != null && app.player == null) doc.edit { entity.script = path }
                else app.report("Script created, but object is no longer available")
            }
            open(path)
        }
    }
    private fun import() = app.host.pick { name, file -> app.attempt {
        val path = listOf(folder, name).filter { it.isNotEmpty() }.joinToString("/")
        Archive.checkPath("assets/$path")
        require(file.length() in 1..32L * 1024 * 1024 && !root.resolve(path).exists()) { "File already exists or exceeds 32 MiB" }
        atomicWrite(root.resolve(path), file.readBytes()); refresh()
    } }
    private fun console(a: Area) = with(ui) {
        clip(a)
        val items = app.logs
        val top = a.y + 17 - scroll("console", a, items.size * 28)
        for (i in items.indices) {
            val m = items[items.lastIndex - i]
            val color = if (m.startsWith("Error")) Ink.RED else Ink.SOFT
            icon("info", a.x + 19, top + 28 * i, 14, color)
            text(m, a.x + 34, top + 28 * i, a.w - 51, color, 13)
        }
    }
    private fun animation(a: Area) = with(ui) {
        val clip = doc.primary?.animation?.clips?.firstOrNull()
        text(if (clip == null) "Select an animated sprite" else "${clip.name}    ${clip.fps} FPS    ${clip.frames.size} frames",
            a.x + 18, a.y + 21, a.w - 32)
        clip?.frames?.forEachIndexed { i, frame ->
            text(frame.name, a.x + 20 + i * 86, a.y + 67, 78, Ink.BLUE)
        }
    }
    private fun profiler(a: Area) = with(ui) {
        val stats = app.stats
        val r = app.renderer
        val rows = listOf(
            "Rendering" to "${stats.fps.toInt()} FPS   ${"%.1f".format(stats.frameTimeMs)} ms   avg ${stats.averageFps.toInt()}   worst ${"%.1f".format(stats.worstMs)}",
            "Budget" to "${stats.dropped} frames over budget   heap ${"%.0f".format(stats.heapMb())} MiB",
            "Scene" to "${doc.scene.entities.count { it.enabled }} objects   ${r.draws} batches   ${r.sprites} sprites   ${r.tiles} tiles   ${r.culled} culled",
            "Resources" to "${app.resources.textures} textures   ${app.resources.failed.size} failed loads",
            "Simulation" to if (app.player != null) "playing ${app.player!!.session.world.scene.name}" else "stopped (editing)"
        )
        fill(a.x, a.y, a.w, a.h, Ink.PANEL)
        for ((i, row) in rows.withIndex()) {
            val y = a.y + 16 + i * 34
            if (y + 26 > a.bottom) break
            card(a.x + 12, y, a.w - 24, 26, Ink.CARD)
            text(row.first, a.x + 21, y + 13, 90, Ink.MUTED, 12, true)
            text(row.second, a.x + 108, y + 13, a.w - 128, Ink.SOFT, 12)
        }
        if (button("refresh-cw", "Reset statistics", a.end - 40, a.y + 6, size = 15)) later { stats.reset() }
        // Debug switches live with the numbers they change, so the cause of a reading is visible.
        val toggleY = a.y + 16 + rows.size * 34 + 6
        if (toggleY + 24 < a.bottom) {
            text("OVERLAYS", a.x + 16, toggleY + 8, 90, Ink.MUTED, 10, true)
            val panel = app.scenePanel.debug
            var x = a.x + 12
            for ((label, get, set) in listOf(
                Triple("Bodies", { panel.showBodies }, { v: Boolean -> panel.showBodies = v }),
                Triple("Ids", { panel.showIds }, { v: Boolean -> panel.showIds = v }),
                Triple("Velocity", { panel.showVelocity }, { v: Boolean -> panel.showVelocity = v }),
                Triple("Tile grid", { panel.showTiles }, { v: Boolean -> panel.showTiles = v })
            )) {
                val width = 22 + label.length * 7
                if (x + width > a.end - 12) break
                if (push(label, if (get()) "check" else "square", x, toggleY + 18, width, 22)) later { set(!get()) }
                x += width + 6
            }
        }
    }
}
