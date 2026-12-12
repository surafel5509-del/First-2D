package dev.first2d.projects

import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite

/** The installed examples and the template picker use the same editable scene definitions. */
enum class Template(val title: String, val backdrop: Backdrop) {
    BLANK("Blank project", Backdrop.NONE),
    FOREST("Forest Quest", Backdrop.GROVE),
    CITY("Neon Dash", Backdrop.NEON),
    SKY("Sky Islands", Backdrop.SKIES);

    fun create(name: String): Project {
        if (this == BLANK) return Project(name, listOf(Scene()))
        val blocks = when (this) {
            FOREST -> listOf(Triple(128, 440, 256), Triple(384, 360, 160), Triple(608, 280, 160), Triple(848, 360, 224))
            CITY -> listOf(Triple(112, 408, 224), Triple(336, 312, 128), Triple(536, 392, 176), Triple(816, 296, 288))
            SKY -> listOf(Triple(100, 432, 200), Triple(312, 352, 144), Triple(512, 272, 144), Triple(772, 192, 256))
            BLANK -> error("Blank scenes have no platforms")
        }
        val tile = when (this) { CITY -> "metal"; SKY -> "cloud"; else -> "grass" }
        val objects = buildList {
            for ((i, platform) in blocks.withIndex()) {
                val (cx, top, width) = platform
                add(GameObject("Platform ${i + 1}", Transform(cx.toFloat(), top + 24f, width.toFloat(), 48f),
                    Sprite(tile), Role.SOLID))
                if (i in 1..2) add(GameObject("Gem $i", Transform(cx.toFloat(), top - 48f, 32f, 32f),
                    Sprite("gem"), Role.PICKUP))
            }
            add(GameObject("Exit", Transform(blocks.last().first + 32f, blocks.last().second - 40f, 64f, 80f),
                Sprite("flag"), Role.GOAL))
            add(GameObject("Player", Transform(96f, blocks.first().second - 32f, 64f, 64f), pilot, Role.PLAYER))
        }
        return Project(name, listOf(Scene("Level 1", backdrop, objects)))
    }
}
