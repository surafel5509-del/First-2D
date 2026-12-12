package dev.first2d.runtime

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Surface
import dev.first2d.engine.render.Weight
import dev.first2d.engine.render.image

object Theme {
    val bg = 0xff101114.toInt()
    val panel = 0xff1c1e24.toInt()
    val elevated = 0xff24262e.toInt()
    val border = 0xff34363f.toInt()
    val subtle = 0xff838894.toInt()
    val dark = 0xff101908.toInt()
    val danger = 0xffff7779.toInt()
    val active = 0xff2b3920.toInt()
    val text = 0xfff7f8fa.toInt()
    val muted = 0xffa4a8b3.toInt()
    val accent = 0xffb2f654.toInt()
}

fun Surface.splash(screen: Box) {
    rect(screen, Theme.bg)
    image("logo.png", screen.centered(76f).translate(0f, -21f))
    text("First2D", screen.cx, screen.cy + 38f, 32f, Theme.text, Weight.BOLD, Align.CENTER)
}
