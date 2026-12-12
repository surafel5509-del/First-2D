package com.first2d.core.demo

import com.first2d.core.model.AssetInfo
import com.first2d.core.model.AssetKind
import com.first2d.core.model.BuildSettings
import com.first2d.core.model.Component
import com.first2d.core.model.GameObject
import com.first2d.core.model.GameProject
import com.first2d.core.model.GameSettings
import com.first2d.core.model.Ids
import com.first2d.core.model.Scene
import com.first2d.core.model.SceneCamera
import com.first2d.core.model.Transform2D
import com.first2d.core.model.Vec2

/**
 * Built-in starter content.
 *
 * First2D ships one small, complete game ("Sunny Meadows") so a new user can
 * press Play within seconds, see real engine behaviour, and then take it apart.
 * The art is procedural (see the renderer's `BuiltinArt`), which keeps the APK
 * tiny and gives every install the same dependable visuals.
 *
 * Builtin asset ids are stable strings so the renderer can paint them.
 */
object DemoGames {
    const val HERO = "builtin:hero"
    const val COIN = "builtin:coin"
    const val GRASS = "builtin:grass"
    const val FLAG = "builtin:flag"
    const val CRATE = "builtin:crate"
    const val HILLS = "builtin:hills"
    const val CLOUDS = "builtin:clouds"
    const val WALKER = "builtin:walker"
    const val FLYER = "builtin:flyer"
    const val SPIKE = "builtin:spike"
    const val CHECKPOINT = "builtin:checkpoint"
    const val GATE = "builtin:gate"
    const val LIFT = "builtin:lift"
    const val HERO_SHEET = "builtin:hero_sheet"

    fun builtinAssets(): List<AssetInfo> = listOf(
        AssetInfo(COIN, "coin.png", AssetKind.IMAGE, COIN, 48, 48),
        AssetInfo(HERO, "hero.png", AssetKind.IMAGE, HERO, 88, 132),
        AssetInfo(GRASS, "grass_tile.png", AssetKind.IMAGE, GRASS, 128, 128),
        AssetInfo(FLAG, "flag.png", AssetKind.IMAGE, FLAG, 96, 160),
        AssetInfo(CRATE, "crate.png", AssetKind.IMAGE, CRATE, 96, 96),
        AssetInfo(HILLS, "hills.png", AssetKind.IMAGE, HILLS, 640, 260),
        AssetInfo(CLOUDS, "clouds.png", AssetKind.IMAGE, CLOUDS, 400, 160),
        AssetInfo(WALKER, "walker.png", AssetKind.IMAGE, WALKER, 84, 84),
        AssetInfo(FLYER, "flyer.png", AssetKind.IMAGE, FLYER, 80, 80),
        AssetInfo(SPIKE, "spike.png", AssetKind.IMAGE, SPIKE, 160, 56),
        AssetInfo(CHECKPOINT, "checkpoint.png", AssetKind.IMAGE, CHECKPOINT, 64, 128),
        AssetInfo(GATE, "gate.png", AssetKind.IMAGE, GATE, 96, 220),
        AssetInfo(LIFT, "lift.png", AssetKind.IMAGE, LIFT, 256, 48),
        AssetInfo(HERO_SHEET, "hero_sheet.png", AssetKind.IMAGE, HERO_SHEET, 352, 264),
    )

    fun starterProject(name: String = "Sunny Meadows", now: Long = System.currentTimeMillis()): GameProject {
        val meadow = meadowScene()
        val ridge = ridgeScene()
        val project = GameProject(
            id = Ids.project(),
            name = name,
            scenes = listOf(meadow, ridge),
            assets = builtinAssets(),
            startSceneId = meadow.id,
            settings = GameSettings(designWidth = 1920, designHeight = 1080, gravity = 2600f),
            build = BuildSettings(
                packageId = "com.first2d.player.demo",
                appName = name,
            ),
            createdAt = now,
            updatedAt = now,
        )
        // Scene one's flag leads to scene two; scene two's flag ends the run.
        return project.copy(
            scenes = listOf(
                linkGoal(meadow, ridge.id),
                linkGoal(ridge, null),
            ),
        )
    }

    /** Empty-but-playable scene for "New project" — ground, player, goal. */
    fun blankScene(name: String = "Scene 1"): Scene {
        val width = 2560
        val height = 1080
        val groundY = 1000f
        return Scene(
            id = Ids.scene(),
            name = name,
            width = width,
            height = height,
            camera = SceneCamera(followPlayer = true),
            objects = listOf(
                GameObject.solid(
                    name = "Ground",
                    x = width / 2f,
                    y = groundY + 64f,
                    width = width.toFloat(),
                    height = 128f,
                    assetId = GRASS,
                    color = "#4B8B4A",
                    layer = 2,
                    tile = true,
                ),
                GameObject.player(x = 280f, y = groundY - 70f, assetId = HERO),
                GameObject.coin(x = 820f, y = groundY - 140f, assetId = COIN),
                GameObject.coin(x = 980f, y = groundY - 220f, assetId = COIN),
                GameObject.coin(x = 1140f, y = groundY - 140f, assetId = COIN),
                GameObject.goal(x = width - 320f, y = groundY - 96f, assetId = FLAG),
            ),
        )
    }

    private fun meadowScene(): Scene {
        val width = 3400
        val height = 1080
        val groundTop = 952f
        val groundCenter = groundTop + 120f
        val objects = mutableListOf<GameObject>()

        // Far background (parallax < 1 draws slower than the camera).
        objects += GameObject.sprite(
            "Clouds", 900f, 220f, 1500f, 420f,
            assetId = CLOUDS, layer = 0, parallax = 0.15f,
        )
        objects += GameObject.sprite(
            "Hills", 1700f, 760f, 3400f, 420f,
            assetId = HILLS, layer = 0, parallax = 0.35f,
        )

        // Terrain.
        objects += GameObject.solid(
            "Ground", width / 2f, groundCenter, width.toFloat(), 240f,
            assetId = GRASS, layer = 2, tile = true,
        )
        // Heights follow the jump arc: a standing jump peaks ~267 px
        // (v^2 / 2g with the default 1180 px/s and 2600 px/s^2). Low platforms
        // also clear the player's head (820 px) so running along the ground is
        // never blocked by geometry meant to be jumped onto.
        objects += GameObject.solid(
            "Platform A", 700f, 760f, 420f, 88f,
            assetId = GRASS, layer = 2, tile = true,
        )
        objects += GameObject.solid(
            "Platform B", 1180f, 630f, 320f, 88f,
            assetId = GRASS, layer = 2, tile = true,
        )
        objects += GameObject.solid(
            "Platform C", 1580f, 770f, 360f, 88f,
            assetId = GRASS, layer = 2, tile = true,
        )
        objects += GameObject.solid(
            "Platform D", 2200f, 640f, 300f, 88f,
            assetId = GRASS, layer = 2, tile = true,
        )
        objects += GameObject.solid(
            "Crate", 2580f, groundTop - 48f, 96f, 96f,
            assetId = CRATE, layer = 3,
        )

        // Gameplay furniture: a lift, patrolling enemies, spikes, a checkpoint
        // and a gate that opens once every coin is collected.
        objects += GameObject(
            id = Ids.objectId(),
            name = "Lift",
            layer = 2,
            transform = Transform2D(x = 2000f, y = 900f, width = 256f, height = 48f),
            components = listOf(
                Component.SpriteRenderer(assetId = LIFT, color = "#8A6D3B", rounded = true),
                Component.BoxCollider(solid = true),
                Component.Mover(dx = 0f, dy = -300f, durationSeconds = 2.2f, pauseSeconds = 0.5f),
            ),
        )
        objects += GameObject(
            id = Ids.objectId(),
            name = "Spikes",
            layer = 3,
            transform = Transform2D(x = 1900f, y = groundTop - 28f, width = 160f, height = 56f),
            components = listOf(
                Component.SpriteRenderer(assetId = SPIKE, color = "#E05959"),
                Component.BoxCollider(solid = false, trigger = "hazard"),
                Component.Hazard(damage = 1),
            ),
        )
        objects += walker("Walker", 900f, groundTop - 42f, patrolWidth = 380f)
        objects += walker("Walker B", 2350f, groundTop - 42f, patrolWidth = 300f)
        objects += flyer("Flyer", 1500f, 520f, patrolWidth = 420f)
        objects += GameObject(
            id = Ids.objectId(),
            name = "Checkpoint",
            layer = 3,
            transform = Transform2D(x = 1150f, y = groundTop - 64f, width = 56f, height = 112f),
            components = listOf(
                Component.SpriteRenderer(assetId = CHECKPOINT, color = "#57C7E3", rounded = true),
                Component.BoxCollider(solid = false, trigger = "checkpoint"),
                Component.Checkpoint(label = "Meadow gate"),
            ),
        )
        // Gate: a solid bar that disappears when every coin is collected.
        objects += GameObject(
            id = Ids.objectId(),
            name = "Coin Gate",
            layer = 3,
            transform = Transform2D(x = 2760f, y = groundTop - 380f, width = 40f, height = 760f),
            components = listOf(
                Component.SpriteRenderer(assetId = GATE, color = "#7B5CD6", rounded = true),
                Component.BoxCollider(solid = true),
                Component.Logic(
                    rules = listOf(
                        Component.LogicRule(
                            trigger = Component.LogicRule.TRIGGER_COINS,
                            action = Component.LogicRule.ACTION_DISABLE,
                            targetObjectId = null, // bound to itself below
                            threshold = 3,
                        ),
                    ),
                ),
            ),
        )

        // Pickups.
        objects += GameObject.coin(760f, 590f, assetId = COIN)
        objects += GameObject.coin(1180f, 560f, assetId = COIN)
        objects += GameObject.coin(1300f, 560f, assetId = COIN)
        objects += GameObject.coin(1640f, 580f, assetId = COIN)
        objects += GameObject.coin(1800f, 620f, assetId = COIN)
        objects += GameObject.coin(2250f, 560f, assetId = COIN)

        // Player and exit.
        objects += GameObject.player(x = 260f, y = groundTop - 72f, assetId = HERO)
        objects += GameObject.goal(x = width - 260f, y = groundTop - 96f, assetId = FLAG)

        // Self-binding gate: the rule target is the gate object itself.
        val gateIndex = objects.indexOfFirst { it.name == "Coin Gate" }
        if (gateIndex >= 0) {
            val gate = objects[gateIndex]
            val logic = gate.components.filterIsInstance<Component.Logic>().first()
            objects[gateIndex] = gate.withComponent(
                logic.copy(rules = logic.rules.map { it.copy(targetObjectId = gate.id) }),
            )
        }

        // The goal in scene one leads to scene two; link is set below.
        return Scene(
            id = Ids.scene(),
            name = "Meadow",
            width = width,
            height = height,
            skyTop = "#5AC8F5",
            skyBottom = "#D6F1FF",
            camera = SceneCamera(followPlayer = true),
            objects = objects,
        )
    }

    private fun ridgeScene(): Scene {
        val width = 3000
        val height = 1080
        val groundTop = 900f
        val objects = mutableListOf<GameObject>()

        objects += GameObject.sprite(
            "Clouds", 1200f, 260f, 1400f, 400f,
            assetId = CLOUDS, layer = 0, parallax = 0.12f,
        )
        objects += GameObject.sprite(
            "Hills", 1500f, 700f, 3000f, 420f,
            assetId = HILLS, layer = 0, parallax = 0.3f,
        )
        objects += GameObject.solid(
            "Ground", width / 2f, groundTop + 150f, width.toFloat(), 300f,
            assetId = GRASS, layer = 2, tile = true,
        )
        objects += GameObject.solid(
            "Step 1", 640f, 780f, 300f, 80f, assetId = GRASS, layer = 2, tile = true,
        )
        objects += GameObject.solid(
            "Step 2", 1060f, 640f, 300f, 80f, assetId = GRASS, layer = 2, tile = true,
        )
        objects += GameObject.solid(
            "Step 3", 1500f, 500f, 300f, 80f, assetId = GRASS, layer = 2, tile = true,
        )
        objects += GameObject.solid(
            "Step 4", 1980f, 640f, 300f, 80f, assetId = GRASS, layer = 2, tile = true,
        )
        // A grass walkway back to finish the run: the steps climb away from the
        // flag, so a bridge makes the route intentional instead of a dead end.
        objects += GameObject.solid(
            "Walkway", 1700f, 760f, 700f, 80f, assetId = GRASS, layer = 2, tile = true,
        )
        objects += GameObject(
            id = Ids.objectId(),
            name = "Lift",
            layer = 2,
            transform = Transform2D(x = 820f, y = 820f, width = 220f, height = 40f),
            components = listOf(
                Component.SpriteRenderer(assetId = LIFT, color = "#8A6D3B", rounded = true),
                Component.BoxCollider(solid = true),
                Component.Mover(dx = 0f, dy = -260f, durationSeconds = 2.6f, pauseSeconds = 0.6f),
            ),
        )
        objects += GameObject(
            id = Ids.objectId(),
            name = "Spikes",
            layer = 3,
            transform = Transform2D(x = 1260f, y = groundTop - 28f, width = 200f, height = 56f),
            components = listOf(
                Component.SpriteRenderer(assetId = SPIKE, color = "#E05959"),
                Component.BoxCollider(solid = false, trigger = "hazard"),
                Component.Hazard(damage = 1),
            ),
        )
        objects += flyer("Flyer", 1460f, 520f, patrolWidth = 400f)
        objects += GameObject(
            id = Ids.objectId(),
            name = "Checkpoint",
            layer = 3,
            transform = Transform2D(x = 780f, y = 700f, width = 56f, height = 112f),
            components = listOf(
                Component.SpriteRenderer(assetId = CHECKPOINT, color = "#57C7E3", rounded = true),
                Component.BoxCollider(solid = false, trigger = "checkpoint"),
                Component.Checkpoint(label = "Ridge steps"),
            ),
        )
        objects += GameObject.coin(700f, 680f, assetId = COIN)
        objects += GameObject.coin(1120f, 540f, assetId = COIN)
        objects += GameObject.coin(1560f, 400f, assetId = COIN)
        objects += GameObject.coin(2040f, 540f, assetId = COIN)
        objects += GameObject.player(x = 220f, y = groundTop - 72f, assetId = HERO)
        // The flag sits on the walkway, which is reachable from the ground
        // steps and backs onto the level start.
        objects += GameObject.goal(x = 1260f, y = 640f, assetId = FLAG)

        return Scene(
            id = Ids.scene(),
            name = "Ridge",
            width = width,
            height = height,
            skyTop = "#6D5BD0",
            skyBottom = "#F7C9A3",
            camera = SceneCamera(followPlayer = true),
            objects = objects,
        )
    }

    /** A patrolling walker enemy sized for the demo art. */
    fun walker(name: String, x: Float, y: Float, patrolWidth: Float = 320f): GameObject = GameObject(
        id = Ids.objectId(),
        name = name,
        layer = 4,
        transform = Transform2D(x = x, y = y, width = 84f, height = 84f),
        components = listOf(
            Component.SpriteRenderer(assetId = WALKER, color = "#B65BD4", rounded = true),
            Component.BoxCollider(solid = false, trigger = "enemy"),
            Component.Enemy(speed = 120f, patrolWidth = patrolWidth),
        ),
    )

    /** A flying enemy that hovers along a sine path. */
    fun flyer(name: String, x: Float, y: Float, patrolWidth: Float = 360f): GameObject = GameObject(
        id = Ids.objectId(),
        name = name,
        layer = 4,
        transform = Transform2D(x = x, y = y, width = 80f, height = 80f),
        components = listOf(
            Component.SpriteRenderer(assetId = FLYER, color = "#6C8CF5", rounded = true),
            Component.BoxCollider(solid = false, trigger = "enemy"),
            Component.Enemy(speed = 0f, patrolWidth = patrolWidth, flying = true, patrolHeight = 110f),
        ),
    )

    /**
     * Points every goal in [scene] at [nextSceneId] (null ends the run). The
     * scene-level link is kept as well so scene duplication keeps working.
     */
    fun linkGoal(scene: Scene, nextSceneId: String?): Scene = scene.copy(
        nextSceneId = nextSceneId,
        objects = scene.objects.map { obj ->
            val goal = obj.goal()
            if (goal != null) obj.withComponent(goal.copy(nextSceneId = nextSceneId)) else obj
        },
    )

    private fun GameObject.goal() = components.filterIsInstance<Component.Goal>().firstOrNull()
}
