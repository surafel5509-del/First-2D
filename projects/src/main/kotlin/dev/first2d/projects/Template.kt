package dev.first2d.projects

import dev.first2d.engine.scene.*
import dev.first2d.engine.sprite.Sprite

/** The installed examples and the template picker use the same editable scene definitions. */
enum class Template(val title: String, val backdrop: Backdrop) {
    BLANK("Blank project", Backdrop.NONE),
    FOREST("Forest Quest", Backdrop.GROVE),
    CITY("Neon Dash", Backdrop.NEON),
    SKY("Sky Islands", Backdrop.SKIES),
    TANK("Tank Command", Backdrop.RIDGE),
    LANTERN("Lantern Grove", Backdrop.DUSK);

    fun create(name: String): Project {
        if (this == BLANK) return Project(name, listOf(Scene()))
        if (this == TANK) return tankProject(name)
        if (this == LANTERN) return LanternGrove.create(name)
        val blocks = when (this) {
            FOREST -> listOf(Triple(128, 440, 256), Triple(384, 360, 160), Triple(608, 280, 160), Triple(848, 360, 224))
            CITY -> listOf(Triple(112, 408, 224), Triple(336, 312, 128), Triple(536, 392, 176), Triple(816, 296, 288))
            SKY -> listOf(Triple(100, 432, 200), Triple(312, 352, 144), Triple(512, 272, 144), Triple(772, 192, 256))
            TANK, LANTERN -> error("${title} is created separately")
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

private fun tankProject(name: String): Project {
    val objects = listOf(
        GameObject("Command Base", Transform(1750f, 540f, 82f, 82f), Sprite(tankBaseSprite), Role.GOAL, Layer.FRONT),
        GameObject("Blue Tank", Transform(150f, 540f, 62f, 62f, 90f), Sprite(tankPilotSprite), Role.PLAYER),
        GameObject("Raider Alpha", Transform(600f, 260f, 62f, 62f, 210f), Sprite(tankEnemySprite), Role.HAZARD),
        GameObject("Raider Bravo", Transform(900f, 800f, 62f, 62f, 330f), Sprite(tankEnemySprite), Role.HAZARD),
        GameObject("Raider Charlie", Transform(1260f, 300f, 62f, 62f, 180f), Sprite(tankEnemySprite), Role.HAZARD),
        GameObject("Raider Delta", Transform(1480f, 770f, 62f, 62f, 270f), Sprite(tankEnemySprite), Role.HAZARD),
        GameObject("North Bunker", Transform(460f, 380f, 150f, 48f), Sprite("brick"), Role.BLOCK),
        GameObject("South Bunker", Transform(460f, 700f, 150f, 48f), Sprite("brick"), Role.BLOCK),
        GameObject("Central Bunker", Transform(940f, 540f, 170f, 48f, 90f), Sprite("brick"), Role.BLOCK),
        GameObject("East Bunker", Transform(1330f, 600f, 150f, 48f), Sprite("brick"), Role.BLOCK),
        GameObject("Ammo Cache", Transform(740f, 520f, 40f, 40f), Sprite("gem"), Role.PICKUP),
        GameObject("Signal Beacon", Transform(1120f, 850f, 40f, 64f), Sprite("beacon"), Role.BEACON),
    )
    val script = """-- Tank Command mission script. Core movement, hostiles, shell collisions and lives are built in.
        |function on_start()
        |    game.message("Clear four raiders, then reach the command base")
        |    game.log("Tank Command mission started")
        |end
        |
        |function on_update(dt)
        |    -- Extend this scene with game.position, game.move, and game.set_visible.
        |end""".trimMargin()
    val scene = Scene(
        name = "Operation Sandstorm",
        backdrop = Backdrop.RIDGE,
        objects = objects,
        world = World(width = 1920, height = 1080, speed = 230, topDown = true, tankShooter = true),
        ambientLight = .64f,
        lights = listOf(
            PointLight(150f, 540f, 300f, 0xff52aaff.toInt(), .72f),
            PointLight(1750f, 540f, 350f, 0xffffb35c.toInt(), .86f),
            PointLight(940f, 540f, 220f, 0xffff624b.toInt(), .36f),
        ),
        luaScript = script,
    )
    return Project(name, listOf(scene))
}
