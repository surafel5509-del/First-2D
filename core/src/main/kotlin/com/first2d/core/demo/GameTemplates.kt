package com.first2d.core.demo

import com.first2d.core.model.AssetInfo
import com.first2d.core.model.BuildSettings
import com.first2d.core.model.Component
import com.first2d.core.model.GameObject
import com.first2d.core.model.GameProject
import com.first2d.core.model.GameSettings
import com.first2d.core.model.Ids
import com.first2d.core.model.Scene
import com.first2d.core.model.SceneCamera
import com.first2d.core.model.Transform2D

/**
 * Project templates offered by "New project".
 *
 * Each template is a complete, playable starting point rather than an empty
 * scene: the blank platformer teaches ground/coin/goal; the dungeon teaches
 * lights, logic gates and hazards; the runner teaches movers and long-level
 * camera tuning. All of them use built-in art so they build and play instantly,
 * and all of them pass the level validator that ships with the editor.
 */
enum class GameTemplate(val title: String, val blurb: String, val difficulty: String) {
    BLANK("Blank platformer", "Ground, coins and a goal. The fastest way to start building.", "Starter"),
    MEADOW("Sunny Meadows", "Two linked levels with enemies, lifts, spikes and a coin gate.", "Complete game"),
    DUNGEON("Dungeon crawl", "Dark rooms, checkpoint lights, hazards and a logic-gated exit.", "Intermediate"),
    RUNNER("Sky runner", "Long auto-scrolling feel with moving platforms and flyers.", "Advanced"),
    ;

    companion object {
        val default: GameTemplate get() = MEADOW
    }
}

/** Builds a project from a template, with a name and optional package id. */
object ProjectTemplates {

    fun create(template: GameTemplate, name: String, packageId: String? = null, now: Long = System.currentTimeMillis()): GameProject {
        val base = when (template) {
            GameTemplate.BLANK -> blankProject(name, now)
            GameTemplate.MEADOW -> DemoGames.starterProject(name, now)
            GameTemplate.DUNGEON -> dungeonProject(name, now)
            GameTemplate.RUNNER -> runnerProject(name, now)
        }
        val id = packageId?.trim()?.takeIf { it.isNotBlank() } ?: base.build.packageId
        return base.copy(build = base.build.copy(packageId = sanitizePackage(id), appName = name))
    }

    /** Package ids must be valid Java identifiers. */
    fun sanitizePackage(raw: String): String {
        val cleaned = raw.trim().lowercase()
            .replace(Regex("[^a-z0-9._]"), "")
            .split(".")
            .filter { it.isNotBlank() }
            .map { segment ->
                if (segment.first().isDigit()) "g$segment" else segment
            }
            .joinToString(".")
        if (cleaned.isEmpty()) return "com.first2d.game"
        if (cleaned.count { it == '.' } < 1) return "com.first2d.$cleaned"
        return cleaned
    }

    private fun blankProject(name: String, now: Long): GameProject {
        val scene = DemoGames.blankScene("Scene 1")
        return GameProject(
            id = Ids.project(),
            name = name,
            scenes = listOf(scene),
            assets = DemoGames.builtinAssets(),
            startSceneId = scene.id,
            settings = GameSettings(designWidth = 1920, designHeight = 1080, gravity = 2600f),
            build = BuildSettings(packageId = "com.first2d.${IdSlug.from(name)}", appName = name),
            createdAt = now,
            updatedAt = now,
        )
    }

    /** A three-room dungeon: dark, gated, and lit by checkpoints. */
    private fun dungeonProject(name: String, now: Long): GameProject {
        val width = 3200
        val height = 1080
        val groundTop = 940f
        val objects = mutableListOf<GameObject>()

        objects += GameObject.solid("Floor", width / 2f, groundTop + 70f, width.toFloat(), 140f, assetId = DemoGames.GRASS, layer = 2, tile = true)
        // Room dividers hang from the ceiling, leaving a walkable doorway.
        objects += GameObject.solid("Wall A", 900f, 300f, 64f, 600f, color = "#3E3A55", layer = 2)
        objects += GameObject.solid("Wall B", 2100f, 300f, 64f, 600f, color = "#3E3A55", layer = 2)
        // Platforms.
        objects += GameObject.solid("Ledge 1", 500f, 800f, 320f, 60f, assetId = DemoGames.CRATE, layer = 2)
        objects += GameObject.solid("Ledge 2", 1400f, 700f, 360f, 60f, assetId = DemoGames.CRATE, layer = 2)
        objects += GameObject.solid("Ledge 3", 1750f, 520f, 280f, 60f, assetId = DemoGames.CRATE, layer = 2)
        objects += GameObject.solid("Ledge 4", 2600f, 700f, 420f, 60f, assetId = DemoGames.CRATE, layer = 2)
        // Hazards guard the optional high route (Ledge 3) rather than the
        // corridor, so they add risk for coin hunters without ever making the
        // level unwinnable for a player who just runs for the exit.
        objects += GameObject(
            id = Ids.objectId(),
            name = "Ledge spikes",
            layer = 3,
            transform = Transform2D(x = 1750f, y = 478f, width = 240f, height = 40f),
            components = listOf(
                Component.SpriteRenderer(assetId = DemoGames.SPIKE, color = "#E05959"),
                Component.BoxCollider(solid = false, trigger = "hazard"),
                Component.Hazard(),
            ),
        )

        // Lamps: checkpoints double as light sources in the lighting pass.
        objects += GameObject(
            id = Ids.objectId(),
            name = "Lamp A",
            layer = 3,
            transform = Transform2D(x = 460f, y = groundTop - 64f, width = 56f, height = 112f),
            components = listOf(
                Component.SpriteRenderer(assetId = DemoGames.CHECKPOINT, color = "#57C7E3", rounded = true),
                Component.BoxCollider(solid = false, trigger = "checkpoint"),
                Component.Checkpoint("Room 1"),
            ),
        )
        objects += GameObject(
            id = Ids.objectId(),
            name = "Lamp B",
            layer = 3,
            transform = Transform2D(x = 2200f, y = groundTop - 64f, width = 56f, height = 112f),
            components = listOf(
                Component.SpriteRenderer(assetId = DemoGames.CHECKPOINT, color = "#57C7E3", rounded = true),
                Component.BoxCollider(solid = false, trigger = "checkpoint"),
                Component.Checkpoint("Room 3"),
            ),
        )
        // Enemies.
        // Open-ceiling corridor only: enemies under low ledges are unfair deaths.
        objects += DemoGames.walker("Guard", 1900f, groundTop - 42f, patrolWidth = 240f)
        objects += DemoGames.flyer("Bat", 1800f, 420f, patrolWidth = 380f)
        objects += DemoGames.walker("Guard B", 2450f, groundTop - 42f, patrolWidth = 200f)
        // Coins.
        // Coins on the walking line (plus two on the first ledge). The exit gate
        // needs three, and collectibles behind a low ceiling would be a soft lock.
        for (pos in listOf(500f to 830f, 620f to 830f, 1150f to 830f, 1450f to 830f, 1750f to 600f, 2650f to 830f)) {
            objects += GameObject.coin(pos.first, pos.second, assetId = DemoGames.COIN)
        }
        // Exit gate: opens once the player has 3 coins.
        val gate = GameObject(
            id = Ids.objectId(),
            name = "Exit gate",
            layer = 3,
            transform = Transform2D(x = 3020f, y = groundTop - 240f, width = 40f, height = 480f),
            components = listOf(
                Component.SpriteRenderer(assetId = DemoGames.GATE, color = "#7B5CD6", rounded = true),
                Component.BoxCollider(solid = true),
                Component.Logic(
                    listOf(
                        Component.LogicRule(
                            trigger = Component.LogicRule.TRIGGER_COINS,
                            action = Component.LogicRule.ACTION_DISABLE,
                            targetObjectId = null,
                            threshold = 3,
                        ),
                    ),
                ),
            ),
        )
        objects += gate.withComponent(
            gate.components.filterIsInstance<Component.Logic>().first().let { logic ->
                logic.copy(rules = logic.rules.map { it.copy(targetObjectId = gate.id) })
            },
        )
        objects += GameObject.player(x = 180f, y = groundTop - 72f, assetId = DemoGames.HERO)
        objects += GameObject.goal(x = 3120f, y = groundTop - 96f, assetId = DemoGames.FLAG)

        val scene = Scene(
            id = Ids.scene(),
            name = "Dungeon",
            width = width,
            height = height,
            skyTop = "#141026",
            skyBottom = "#2E2350",
            camera = SceneCamera(followPlayer = true, deadzoneX = 90f, lookAheadX = 140f, smoothTime = 0.22f),
            objects = objects,
        )
        return GameProject(
            id = Ids.project(),
            name = name,
            scenes = listOf(scene),
            assets = DemoGames.builtinAssets(),
            startSceneId = scene.id,
            settings = GameSettings(designWidth = 1920, designHeight = 1080, gravity = 2600f, lives = 3, levelTimeLimit = 180f),
            build = BuildSettings(packageId = "com.first2d.${IdSlug.from(name)}", appName = name),
            createdAt = now,
            updatedAt = now,
        )
    }

    /** A long single-path level tuned for fast, flowing movement. */
    private fun runnerProject(name: String, now: Long): GameProject {
        val width = 6400
        val height = 1080
        val groundTop = 940f
        val objects = mutableListOf<GameObject>()

        objects += GameObject.sprite("Clouds", 1600f, 220f, 2200f, 400f, assetId = DemoGames.CLOUDS, layer = 0, parallax = 0.12f)
        objects += GameObject.sprite("Hills", 3200f, 760f, 6400f, 420f, assetId = DemoGames.HILLS, layer = 0, parallax = 0.3f)
        // Ground runs separated by 220 px gaps: a standing jump at 420 px/s
        // clears ~380 px, so the gaps are comfortable but still need a jump.
        objects += GameObject.solid("Start", 800f, groundTop + 70f, 1600f, 140f, assetId = DemoGames.GRASS, layer = 2, tile = true)
        // Every segment below starts exactly 220 px after the previous ends.
        // Ground runs, 220 px gaps, each crossable with a full jump. A bunny-hop
        // bot clears ~240 px per hop, so the gaps must stay at or below 220:
        //   0..1600 | gap | 1820..3420 | gap | 3640..3880 | gap | 4100..5420 | gap | 5640..6620
        // Segment layout (each starts 220 px after the previous ends):
        //   0..1600 | gap | 1820..3420 | gap | 3640..3880 | gap | 4100..5200 | gap | 5420..6620
        objects += GameObject.solid("Runway", 2620f, groundTop + 70f, 1600f, 140f, assetId = DemoGames.GRASS, layer = 2, tile = true)
        objects += GameObject.solid("Bridge", 3760f, groundTop + 70f, 240f, 140f, assetId = DemoGames.GRASS, layer = 2, tile = true)
        objects += GameObject.solid("Trail", 4650f, groundTop + 70f, 1100f, 140f, assetId = DemoGames.GRASS, layer = 2, tile = true)
        objects += GameObject.solid("Finish", 6020f, groundTop + 70f, 1200f, 140f, assetId = DemoGames.GRASS, layer = 2, tile = true)

        // Lifts bridging the gaps.
        // Lifts sit *below* the ground line as visual scenery and optional coin
        // routes; the main path is a plain 220 px jump, which keeps the level
        // fair while the lifts still teach the mover system.
        objects += GameObject(
            id = Ids.objectId(),
            name = "Lift 1",
            layer = 2,
            transform = Transform2D(x = 1700f, y = 990f, width = 200f, height = 44f),
            components = listOf(
                Component.SpriteRenderer(assetId = DemoGames.LIFT, color = "#8A6D3B", rounded = true),
                Component.BoxCollider(solid = true),
                Component.Mover(dx = 260f, dy = 0f, durationSeconds = 2.2f, pauseSeconds = 0f),
            ),
        )
        objects += GameObject(
            id = Ids.objectId(),
            name = "Lift 2",
            layer = 2,
            transform = Transform2D(x = 2150f, y = 990f, width = 200f, height = 44f),
            components = listOf(
                Component.SpriteRenderer(assetId = DemoGames.LIFT, color = "#8A6D3B", rounded = true),
                Component.BoxCollider(solid = true),
                Component.Mover(dx = 0f, dy = -260f, durationSeconds = 1.8f, pauseSeconds = 0f),
            ),
        )
        objects += GameObject(
            id = Ids.objectId(),
            name = "Lift 3",
            layer = 2,
            transform = Transform2D(x = 2600f, y = 990f, width = 200f, height = 44f),
            components = listOf(
                Component.SpriteRenderer(assetId = DemoGames.LIFT, color = "#8A6D3B", rounded = true),
                Component.BoxCollider(solid = true),
                Component.Mover(dx = 0f, dy = -300f, durationSeconds = 2.4f, pauseSeconds = 0.3f),
            ),
        )
        // The mid platform spans the gap after the runway. Floating it *over*
        // the runway turned a bunny-hop into a head-bump trap in playtesting;
        // as a stepping stone across open air it does what the name says.
        objects += GameObject.solid("Mid platform", 3530f, 720f, 220f, 60f, assetId = DemoGames.GRASS, layer = 2, tile = true)
        objects += GameObject.solid("High platform", 4700f, 520f, 320f, 60f, assetId = DemoGames.GRASS, layer = 2, tile = true)

        // Flyers along the route, plus a couple of walkers on the ground runs.
        // Flyer lanes sit in vertical bands the bunny-hop arc cannot reach:
        // a full jump from the ground puts the head at ~504, so 560 is a
        // guaranteed collision for a hopping player.
        objects += DemoGames.flyer("Flyer 1", 2000f, 380f, patrolWidth = 460f)
        objects += DemoGames.flyer("Flyer 2", 3700f, 360f, patrolWidth = 520f)
        objects += DemoGames.flyer("Flyer 3", 5500f, 400f, patrolWidth = 380f)
        objects += DemoGames.walker("Runner", 1100f, groundTop - 42f, patrolWidth = 420f)
        objects += DemoGames.walker("Runner B", 3800f, groundTop - 42f, patrolWidth = 500f)

        // Checkpoints at the one-third and two-thirds marks.
        // Both checkpoints stand on solid ground; a checkpoint over a gap would
        // respawn the player into the void (a bug this validator found).
        for ((i, x) in listOf(1500f, 4300f).withIndex()) {
            objects += GameObject(
                id = Ids.objectId(),
                name = "Checkpoint ${i + 1}",
                layer = 3,
                transform = Transform2D(x = x, y = groundTop - 64f, width = 56f, height = 112f),
                components = listOf(
                    Component.SpriteRenderer(assetId = DemoGames.CHECKPOINT, color = "#57C7E3", rounded = true),
                    Component.BoxCollider(solid = false, trigger = "checkpoint"),
                    Component.Checkpoint("Run point ${i + 1}"),
                ),
            )
        }

        // A trail of coins above the lifts' arc.
        for (pos in listOf(
            900f to 820f, 1000f to 780f, 1100f to 820f,
            1750f to 700f, 1900f to 660f, 2100f to 700f,
            2300f to 560f, 2500f to 520f, 2700f to 560f,
            3300f to 620f, 3450f to 620f,
            4700f to 440f, 4850f to 440f,
            4900f to 780f, 5100f to 780f,
        )) {
            objects += GameObject.coin(pos.first, pos.second, assetId = DemoGames.COIN)
        }

        objects += GameObject.player(x = 200f, y = groundTop - 72f, assetId = DemoGames.HERO)
        objects += GameObject.goal(x = 6400f, y = groundTop - 96f, assetId = DemoGames.FLAG)

        val scene = Scene(
            id = Ids.scene(),
            name = "Sky Run",
            width = width,
            height = height,
            skyTop = "#2C5C8F",
            skyBottom = "#F6C48D",
            camera = SceneCamera(
                followPlayer = true,
                lookAheadX = 280f,
                deadzoneX = 120f,
                smoothTime = 0.12f,
            ),
            objects = objects,
        )
        return GameProject(
            id = Ids.project(),
            name = name,
            scenes = listOf(scene),
            assets = DemoGames.builtinAssets(),
            startSceneId = scene.id,
            settings = GameSettings(designWidth = 1920, designHeight = 1080, gravity = 2600f, lives = 5, levelTimeLimit = 240f),
            build = BuildSettings(packageId = "com.first2d.${IdSlug.from(name)}", appName = name),
            createdAt = now,
            updatedAt = now,
        )
    }

    /** Every template asset list includes the procedural art the scenes use. */
    fun assetsFor(template: GameTemplate): List<AssetInfo> =
        if (template == GameTemplate.BLANK) DemoGames.builtinAssets() else DemoGames.builtinAssets()
}

/** Turns a project name into a package-id-safe slug. */
internal object IdSlug {
    fun from(raw: String): String {
        val slug = raw.lowercase().replace(Regex("[^a-z0-9]"), "")
        return slug.ifBlank { "game" }
    }
}
