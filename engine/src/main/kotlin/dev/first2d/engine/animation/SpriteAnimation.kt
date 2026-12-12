package dev.first2d.engine.animation

import dev.first2d.engine.core.Box

/** The built-in player selects motion clips automatically. Other sprites loop their chosen default. */
enum class Motion(val title: String) { IDLE("Idle"), RUN("Running"), JUMP("Jumping"), CUSTOM("Custom") }

const val MAX_FRAMES = 64

data class Clip(val motion: Motion, val frames: List<Int>, val fps: Int = 8, val name: String = motion.title) {
    init {
        require(fps in 1..60 && frames.size in 1..MAX_FRAMES)
        require(name.isNotBlank())
    }
    fun index(seconds: Double): Int = ((seconds * fps).toLong() % frames.size).toInt()
}

data class SpriteAnimation(val columns: Int, val rows: Int, val clips: List<Clip>, val default: Motion) {
    init {
        require(columns in 1..16 && rows in 1..16)
        require(clips.any { it.motion == default } && clips.map { it.motion }.distinct().size == clips.size)
        require(clips.all { clip -> clip.frames.all { it in 0 until columns * rows } })
    }
    fun clip(motion: Motion?): Clip = clips.find { it.motion == motion } ?: clips.first { it.motion == default }
    fun frame(image: Box, seconds: Double, motion: Motion? = null): Box {
        val clip = clip(motion)
        return image.cell(columns, rows, clip.frames[clip.index(seconds)])
    }
}

fun Box.cell(columns: Int, rows: Int, index: Int): Box {
    val width = w / columns
    val height = h / rows
    return Box(x + index % columns * width, y + index / columns * height, width, height)
}
