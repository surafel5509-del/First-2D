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
        val width = 266f
        // Systems of the last step, heaviest first; the panel grows only once something was measured.
        val profile = game.profiler.entries().filter { it.lastMs > 0f }.sortedByDescending { it.lastMs }.take(if (compact) 2 else 4)
        val area = Box(pad, pad + 54f, width, 213f + if (profile.isEmpty()) 0f else 10f + 16f * profile.size)
        val chart = Box(area.x + 13f, area.y + 40f, width - 26f, 37f)
        s.rect(area, 0xf014171e.toInt(), 11f)
        s.rect(area, 0x55ffffff, 11f, 1f)
        val meter = game.meter
        val fps = if (meter.size > 1) "${meter.fps.roundToInt()} fps" else "Sampling…"
        s.text(fps, chart.x, area.y + 21f, 16f, Theme.accent, Weight.BOLD)
        val interval = (meter.meanMs * 10).roundToInt() / 10f
        s.text("$interval ms   ·   #${game.ticks}", chart.right, area.y + 21f, 13f, Theme.text, Weight.MEDIUM, Align.RIGHT)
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
        s.text(location, chart.x, chart.bottom + 18f, 14f, Theme.text, Weight.MEDIUM)
        val state = when { paused -> "Paused"; game.scene.world.topDown -> "Top-down"; game.grounded -> "Grounded"; else -> "Airborne" }
        s.text(state, chart.right, chart.bottom + 18f, 13f, Theme.muted, align = Align.RIGHT)
        label("$drawn / ${game.objects.size} drawn   ·   ${game.scene.tiles.count} tiles", chart.x, chart.bottom + 41f, chart.w, 14f, Theme.muted)
        label("${game.particles.count} particles   ·   ${game.respawns} respawns", chart.x, chart.bottom + 62f, chart.w, 14f, Theme.muted)
        val heaviest = profile.firstOrNull()?.lastMs ?: 0f
        profile.forEachIndexed { i, entry ->
            val y = chart.bottom + 83f + 16f * i
            val bar = Box(chart.x + 76f, y - 2f, 66f, 4f)
            s.text(entry.name, chart.x, y, 13f, Theme.text, Weight.MEDIUM)
            s.rect(bar, 0x33ffffff, 2f)
            if (heaviest > 0f) s.rect(bar.copy(w = bar.w * entry.lastMs / heaviest), Theme.accent, 2f)
            s.text("${(entry.lastMs * 100).roundToInt() / 100f} ms", chart.right - 42f, y, 12f, Theme.muted, align = Align.RIGHT)
            s.text("${(entry.share * 100).roundToInt()}%", chart.right, y, 12f, Theme.accent, Weight.MEDIUM, Align.RIGHT)
        }
        val row = Box(chart.x, area.bottom - 56f, 111f, 43f)
        button(row, "Colliders", primary = colliders, font = 14f) { colliders = !colliders }
        button(row.translate(119f, 0f).copy(w = 55f), when (game.timeDivisor) { 2 -> "½×"; 4 -> "¼×"; else -> "1×" }, font = 15f) {
            game.cycleSpeed()
        }
        val step = row.translate(182f, 0f).copy(w = 58f)
        if (paused) button(step, "Step", font = 14f) { game.singleStep() }
        else button(step, "Hold", font = 14f) { controls.cancel(); game.pause() }
    }
}
