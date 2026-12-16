package dev.first2d.runtime

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Game
import dev.first2d.engine.render.*
import dev.first2d.engine.scene.*
import kotlin.math.roundToInt

/** Only the editor instantiates this overlay; instrumentation has no effect on saved scene data. */
internal class Debugger {
    var visible = false
    var colliders = true
    var consoleTab = false
    val outlineTiles get() = visible && colliders

    fun collider(s: Surface, camera: Camera2D, obj: GameObject) {
        if (!outlineTiles || obj.role == Role.DECOR || !camera.sees(obj.transform)) return
        val box = camera.screen(obj.sensor())
        val color = when (obj.role) {
            Role.HAZARD -> Theme.danger
            Role.PLAYER -> Theme.accent
            Role.SOLID, Role.BLOCK -> 0xff67ddff.toInt()
            else -> 0xffffcc6d.toInt()
        }
        s.rect(box, color and 0x33ffffff)
        s.rect(box, color, stroke = 1.65f)
        if (obj.role == Role.SOLID) s.line(box.x, box.y, box.right, box.y, color, 3f)
        if (obj.role == Role.PLAYER && obj.components.hitbox != 100)
            s.rect(camera.screen(obj.transform.bounds), Theme.text, stroke = 1f)
    }

    fun draw(ui: Ui, game: Game, pad: Float, drawn: Int) = with(ui) {
        val paused = game.status == Game.Status.PAUSED
        val width = 282f
        val area = Box(pad, pad + 54f, width, if (consoleTab) 264f else 242f)
        s.rect(area, 0xf014171e.toInt(), 11f)
        s.rect(area, 0x55ffffff, 11f, 1f)

        // Metrics / Console tab strip
        val tabW = (width - 32f) / 2f
        val metricsTab = Box(area.x + 12f, area.y + 10f, tabW, 28f)
        button(metricsTab, "Profiler", primary = !consoleTab, font = 12.5f) { consoleTab = false }
        button(metricsTab.translate(tabW + 8f, 0f), "Console (${game.luaLog.size})", primary = consoleTab, font = 12.5f) {
            consoleTab = true
        }

        if (consoleTab) {
            val box = Box(area.x + 12f, area.y + 46f, width - 24f, area.h - 58f)
            s.rect(box, Theme.bg, 7f)
            val err = game.error
            var ly = box.y + 16f
            if (err != null) {
                label("ERROR: $err", box.x + 8f, ly, box.w - 16f, 11.5f, Theme.danger, Weight.BOLD)
                ly += 19f
            }
            val logs = game.luaLog.takeLast(9)
            if (logs.isEmpty() && err == null) {
                s.text("No script logs yet.", box.cx, box.cy - 6f, 12.5f, Theme.muted, Weight.NORMAL, Align.CENTER)
                s.text("Call game.log(...) in Lua", box.cx, box.cy + 14f, 11f, Theme.subtle, Weight.NORMAL, Align.CENTER)
            } else {
                for (line in logs) {
                    if (ly > box.bottom - 10f) break
                    label("> $line", box.x + 8f, ly, box.w - 16f, 11f, Theme.text)
                    ly += 18f
                }
            }
            return@with
        }

        val chart = Box(area.x + 13f, area.y + 72f, width - 26f, 37f)
        val meter = game.meter
        val fps = if (meter.size > 1) "${meter.fps.roundToInt()} fps" else "Sampling…"
        s.text(fps, chart.x, area.y + 54f, 16f, Theme.accent, Weight.BOLD)
        val interval = (meter.meanMs * 10).roundToInt() / 10f
        s.text("$interval ms   ·   #${game.ticks}", chart.right, area.y + 54f, 12.5f, Theme.text, Weight.MEDIUM, Align.RIGHT)
        s.rect(chart, Theme.bg)
        for (i in 0 until meter.size) {
            val ms = meter.read(i)
            val height = (ms * .7f).coerceIn(1f, chart.h)
            s.rect(Box(chart.right - (meter.size - i) * 4f, chart.bottom - height, 3f, height),
                if (ms > 33.5f) Theme.danger else 0xff84c650.toInt())
        }
        s.line(chart.x, chart.bottom - 11.7f, chart.right, chart.bottom - 11.7f, 0x66ffffff)
        val actor = game.objects.firstOrNull { it.role == Role.PLAYER }?.let(game::displayed)?.transform
        val location = if (actor == null) "No player" else "X ${actor.x.roundToInt()}   Y ${actor.y.roundToInt()}"
        s.text(location, chart.x, chart.bottom + 18f, 13.5f, Theme.text, Weight.MEDIUM)
        val state = when { paused -> "Paused"; game.scene.world.topDown -> "Top-down"; game.grounded -> "Grounded"; else -> "Airborne" }
        s.text(state, chart.right, chart.bottom + 18f, 12.5f, Theme.muted, align = Align.RIGHT)
        val rt = Runtime.getRuntime()
        val usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)
        val maxMb = rt.maxMemory() / (1024 * 1024)
        label("$drawn / ${game.objects.size} drawn   ·   ${game.scene.tiles.count} tiles   ·   ${usedMb}/${maxMb} MB",
            chart.x, chart.bottom + 40f, chart.w, 12f, Theme.muted)
        label("${game.particles.count} particles   ·   ${game.respawns} respawns   ·   ${game.luaLog.size} logs",
            chart.x, chart.bottom + 60f, chart.w, 12f, Theme.muted)
        val row = Box(chart.x, area.bottom - 52f, 118f, 40f)
        button(row, "Colliders", primary = colliders, font = 13.5f) { colliders = !colliders }
        button(row.translate(126f, 0f).copy(w = 58f), when (game.timeDivisor) { 2 -> "½×"; 4 -> "¼×"; else -> "1×" }, font = 14f) {
            game.cycleSpeed()
        }
        val step = row.translate(192f, 0f).copy(w = 64f)
        if (paused) button(step, "Step", font = 13.5f) { game.singleStep() }
        else button(step, "Hold", font = 13.5f) { controls.cancel(); game.pause() }
    }
}
