package io.first2d.editor.ui

object Ink {
    const val BASE = 0x121418
    const val BACK = 0x191b21
    const val PANEL = 0x20232a
    const val BAR = 0x252830
    const val CARD = 0x2b2e37
    const val EDGE = 0x353943
    const val HOVER = 0x393e49
    const val TEXT = 0xe7eaf2
    const val SOFT = 0xc0c5d0
    const val MUTED = 0x939bab
    const val DIM = 0x656e80
    const val BLUE = 0x69a5ff
    const val ACCENT = 0x3c7ef0
    const val SELECT = 0x2b466d
    const val GREEN = 0x58d6a1
    const val RED = 0xfa7880
    const val GOLD = 0xf6bf65
    const val VIOLET = 0xb499ff
    const val CYAN = 0x5ccdda
    const val WHITE = 0xffffff
}

data class Area(val x: Int, val y: Int, val w: Int, val h: Int) {
    val end get() = x + w
    val bottom get() = y + h
    fun contains(px: Int, py: Int) = px >= x && py >= y && px < end && py < bottom
}
