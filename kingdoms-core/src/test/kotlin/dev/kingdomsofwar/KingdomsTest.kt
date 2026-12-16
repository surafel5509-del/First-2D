package dev.kingdomsofwar.ui

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Point
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Surface
import dev.first2d.engine.render.Weight
import dev.first2d.projects.ProjectJson
import dev.kingdomsofwar.audio.GameSoundEngine
import dev.kingdomsofwar.audio.MusicTrack
import dev.kingdomsofwar.audio.SoundCue
import dev.kingdomsofwar.data.*
import dev.kingdomsofwar.economy.Economy
import dev.kingdomsofwar.net.BackendConfig
import dev.kingdomsofwar.net.LocalDevMultiplayerService
import dev.kingdomsofwar.net.MultiplayerService
import dev.kingdomsofwar.net.RateLimiter
import dev.kingdomsofwar.progression.Progression
import dev.kingdomsofwar.save.SaveSystem
import dev.kingdomsofwar.sim.*
import dev.kingdomsofwar.world.KingdomMap
import dev.kingdomsofwar.world.MapCamera
import java.awt.*
import java.awt.geom.AffineTransform
import java.awt.geom.Ellipse2D
import java.awt.geom.Line2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.util.ArrayDeque
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.*

class KingdomsTest {

    private val repoRoot: File by lazy {
        var dir = File("").absoluteFile
        while (dir.parentFile != null && !File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile
        }
        dir
    }

    private val assetsDir: File by lazy {
        System.getProperty("assets")?.let { File(it) } ?: File(repoRoot, "kingdoms/src/main/assets")
    }

    @Test
    fun gameDataJsonLoadsAndCoversAllBuildingsAndTroopsAtTenLevels() {
        val jsonFile = File(assetsDir, "game_data.json")
        assertTrue(jsonFile.exists(), "Expected game_data.json in assets")
        jsonFile.inputStream().use { GameData.loadJson(it) }

        assertEquals(21, BuildingType.entries.size)
        for (b in BuildingType.entries) {
            val expectedMax = if (b == BuildingType.BUILDER_HUT) 5 else 10
            assertEquals(expectedMax, b.maxLevel, "Building $b max level")
            for (lv in 1..b.maxLevel) {
                val stats = GameData.buildingStats(b, lv)
                assertTrue(stats.maxHp > 0, "$b lv $lv HP")
                assertTrue(stats.cost > 0, "$b lv $lv cost")
            }
        }
        assertEquals(10, TroopType.entries.size)
        for (t in TroopType.entries) {
            for (lv in 1..10) {
                val stats = GameData.troopStats(t, lv)
                assertTrue(stats.hp > 0 && stats.dps > 0, "$t lv $lv stats")
            }
        }
        assertEquals(4, SpellType.entries.size)
    }

    @Test
    fun first2dProjectJsonDecodesCleanly() {
        val file = File(repoRoot, "projects/kingdoms-of-war/kingdoms_of_war.json")
        assertTrue(file.exists(), "Expected First2D project JSON")
        val project = ProjectJson.decode(file.readText())
        assertEquals("Kingdoms of War", project.name)
        assertEquals("com.kingdomsofwar.game", project.config?.packageId)
        assertTrue(project.scenes.isNotEmpty())
        assertTrue(project.scene.objects.size >= 5)
    }

    @Test
    fun assetsBundleContainsAllSpritesIconsAndAudio() {
        for (b in BuildingType.entries) {
            assertTrue(File(assetsDir, b.sprite).exists(), "Missing building sprite: ${b.sprite}")
        }
        for (t in TroopType.entries) {
            assertTrue(File(assetsDir, t.sprite).exists(), "Missing troop sprite: ${t.sprite}")
        }
        for (s in SpellType.entries) {
            assertTrue(File(assetsDir, s.sprite).exists(), "Missing spell sprite: ${s.sprite}")
        }
        for (r in ResourceType.entries) {
            assertTrue(File(assetsDir, r.icon).exists(), "Missing resource icon: ${r.icon}")
        }
        for (m in MusicTrack.entries) {
            assertTrue(File(assetsDir, m.assetPath).exists(), "Missing music track: ${m.assetPath}")
        }
        for (c in SoundCue.entries) {
            assertTrue(File(assetsDir, c.assetPath).exists(), "Missing SFX: ${c.assetPath}")
        }
        assertTrue(File(assetsDir, "art/kow_banner.jpg").exists())
        assertTrue(File(assetsDir, "icons/kow_logo.png").exists())
    }

    @Test
    fun economyCapsProductionValidationAndSpendWork() {
        val now = 1_000_000L
        val state = BuildingSystem.createStarterKingdom(nowMs = now)
        val gCap = Economy.storageCap(state, ResourceType.GOLD)
        assertTrue(gCap >= 4500L)

        // Spending more than available fails cleanly
        assertNull(Economy.spend(state, ResourceType.GOLD, gCap + 10_000L))

        // Valid spend deducts exactly
        val after = Economy.spend(state, ResourceType.GOLD, 500L)
        assertNotNull(after)
        assertEquals(state.wallet.gold - 500L, after.wallet.gold)

        // Collector accumulates over 2 hours
        val ticked = Economy.tickCollectors(after, now + 2 * 3_600_000L)
        val goldMine = ticked.buildings.first { it.type == BuildingType.GOLD_MINE }
        assertTrue(goldMine.storedResource > 0L, "Gold mine should generate resources")

        // Collecting moves resources into balance up to cap
        val (collectedState, gained) = Economy.collectFrom(ticked, goldMine.id, now + 2 * 3_600_000L)
        assertTrue(gained > 0L)
        assertTrue(collectedState.wallet.gold <= gCap)
    }

    @Test
    fun buildingPlacementMoveUpgradeRushAndRemove() {
        val now = 10_000L
        var state = BuildingSystem.createStarterKingdom(nowMs = now)
            .let { it.copy(wallet = it.wallet.copy(gold = 8000L, elixir = 8000L, gems = 500L)) }

        // Find a valid 2x2 tile for a second Gold Storage (TH2 allows 2, starter has 1)
        var placed: ActionResult? = null
        outer@ for (tx in 6..24) for (ty in 6..24) {
            if (KingdomMap.canPlace(BuildingType.GOLD_STORAGE, tx, ty, state.buildings, state.obstacles)) {
                val r = BuildingSystem.place(state, BuildingType.GOLD_STORAGE, tx, ty, now)
                if (r is ActionResult.Ok) { placed = r; break@outer }
            }
        }
        assertTrue(placed is ActionResult.Ok, "Should place a Gold Storage on valid tile")
        state = placed.state
        val newStorage = state.buildings.first { it.isUpgrading(now) }

        // Rush with gems completes immediately
        val rushed = BuildingSystem.rushWithGems(state, newStorage.id, now)
        assertTrue(rushed is ActionResult.Ok)
        state = rushed.state
        assertFalse(state.buildings.first { it.id == newStorage.id }.isUpgrading(now))

        // Start upgrade to Lv.2
        val up = BuildingSystem.startUpgrade(state, newStorage.id, now)
        assertTrue(up is ActionResult.Ok)
        state = up.state
        val (fin, doneList) = BuildingSystem.finishCompleted(state, now + 3_600_000L)
        assertTrue(doneList.isNotEmpty())
        assertEquals(2, fin.buildings.first { it.id == newStorage.id }.level)

        // Move building to another valid spot
        var moved = false
        outer2@ for (tx in 6..24) for (ty in 6..24) {
            if (KingdomMap.canPlace(BuildingType.GOLD_STORAGE, tx, ty, fin.buildings, fin.obstacles, ignoreBuildingId = newStorage.id)) {
                val mr = BuildingSystem.move(fin, newStorage.id, tx, ty)
                assertTrue(mr is ActionResult.Ok)
                moved = true
                break@outer2
            }
        }
        assertTrue(moved)

        // Remove non-Town-Hall building refunds resources
        val rem = BuildingSystem.removeBuilding(fin, newStorage.id)
        assertTrue(rem is ActionResult.Ok)
        assertNull(rem.state.buildings.find { it.id == newStorage.id })

        // Cannot remove Town Hall
        val th = state.buildings.first { it.type == BuildingType.TOWN_HALL }
        assertTrue(BuildingSystem.removeBuilding(state, th.id) is ActionResult.Fail)
    }

    @Test
    fun armyTrainingSpellsAndDismissWork() {
        val now = 20_000L
        var state = BuildingSystem.createStarterKingdom(nowMs = now)
        state = state.copy(wallet = state.wallet.copy(elixir = 5000L))
        val q = ArmySystem.trainTroop(state, TroopType.ARCHER, 4, now)
        assertTrue(q is ActionResult.Ok)
        state = q.state
        assertEquals(1, state.trainingQueue.size)

        val (done, trained) = ArmySystem.advanceTraining(state, now + 180_000L)
        assertTrue(trained >= 4)
        assertTrue(done.trainingQueue.isEmpty())
        assertTrue((done.army[TroopType.ARCHER] ?: 0) >= 4)

        // Add a Spell Factory so spell capacity >= 3
        var withSf = done
        for (tx in 6..24) for (ty in 6..24) {
            if (KingdomMap.canPlace(BuildingType.SPELL_FACTORY, tx, ty, withSf.buildings, withSf.obstacles)) {
                val sf = BuildingInstance("sf_test", BuildingType.SPELL_FACTORY, 1, tx, ty)
                withSf = withSf.copy(buildings = withSf.buildings + sf)
                break
            }
        }
        val sp = ArmySystem.brewSpell(withSf, SpellType.STORM)
        assertTrue(sp is ActionResult.Ok)
        assertTrue((sp.state.spells[SpellType.STORM] ?: 0) >= 1)

        // Dismiss removes cleanly
        val dis = ArmySystem.dismissTroop(done, TroopType.ARCHER)
        assertTrue(dis is ActionResult.Ok)
    }

    @Test
    fun fullBattleSimulationResolvesAllTenTroopsSpellsStarsAndRewards() {
        val now = 30_000L
        val state = BuildingSystem.createStarterKingdom(nowMs = now).copy(
            army = TroopType.entries.associateWith { 3 },
            spells = SpellType.entries.associateWith { 2 },
        )
        assertEquals(12, EnemyAI.campaign.size)
        val enemy = EnemyAI.campaign.first()
        val battle = BattleEngine(
            enemy = enemy,
            playerArmy = state.army,
            playerSpells = state.spells,
            troopLevels = state.troopLevels,
            labLevel = 1,
        )

        // Deploy all 10 troop types around the open perimeter
        var deployed = 0
        for ((idx, troop) in TroopType.entries.withIndex()) {
            battle.selectTroop(troop)
            val tx = (2 + (idx * 2) % 26).toFloat()
            val ty = 29.5f
            if (battle.deployAt(Point(tx * KingdomMap.TILE, ty * KingdomMap.TILE)) == null) deployed++
        }
        assertTrue(deployed >= 8, "Expected troops to deploy cleanly, got $deployed")

        // Cast Storm Bolt and Battle Fury spells
        battle.selectSpell(SpellType.STORM)
        val th = enemy.buildings.first { it.type == BuildingType.TOWN_HALL }
        assertNull(battle.deployAt(KingdomMap.buildingCenterWorld(th)))
        battle.selectSpell(SpellType.FURY)
        assertNull(battle.deployAt(Point(15f * KingdomMap.TILE, 24f * KingdomMap.TILE)))

        // Step 120 seconds at 30 Hz
        repeat(120 * 30) {
            battle.step(1f / 30f)
        }
        if (battle.phase != BattlePhase.ENDED) battle.endBattle()
        val summary = battle.summary
        assertNotNull(summary)
        assertTrue(summary.troopsDeployed >= 8)
        assertTrue(summary.spellsCast >= 2)
        assertTrue(summary.stars in 0..3)

        val after = BattleEngine.applyResult(state, battle, now + 120_000L)
        assertEquals(state.stats.battlesWon + state.stats.battlesLost + 1, after.stats.battlesWon + after.stats.battlesLost)
    }

    @Test
    fun progressionAchievementsMissionsDailyAndSeasonWork() {
        val now = 1_765_900_000_000L
        var state = BuildingSystem.createStarterKingdom(nowMs = now).copy(
            stats = PlayerStats(battlesWon = 1, totalStars = 4, buildingsUpgraded = 5, troopsTrained = 12)
        )
        val firstAch = GameData.achievements.first { Progression.achievementProgress(state, it) >= it.target }
        val achRes = Progression.claimAchievement(state, firstAch.id)
        assertTrue(achRes is ActionResult.Ok)
        state = achRes.state
        // Duplicate claim rejected
        assertTrue(Progression.claimAchievement(state, firstAch.id) is ActionResult.Fail)

        // Daily login reward
        val dRes = Progression.claimDailyReward(state, now)
        assertTrue(dRes is ActionResult.Ok)
        state = dRes.state
        assertTrue(Progression.claimDailyReward(state, now) is ActionResult.Fail)

        // Season milestone
        state = state.copy(seasonPoints = 250)
        assertTrue(Progression.claimSeasonMilestone(state, 1) is ActionResult.Ok)
    }

    @Test
    fun saveSystemValidatesSha256DetectsTamperingAndRecoversBackup() {
        val dir = Files.createTempDirectory("kow-save-test").toFile()
        val file = File(dir, "save.json")
        val state = BuildingSystem.createStarterKingdom(nowMs = 50_000L).copy(playerName = "SirTest")
        assertTrue(SaveSystem.saveToFile(file, state))
        assertTrue(file.exists())

        val loaded = SaveSystem.loadFromFile(file, 50_000L)
        assertTrue(loaded.integrityOk)
        assertEquals("SirTest", loaded.state.playerName)

        // Tamper with JSON balance inside the escaped payload string
        val raw = file.readText()
        val tampered = raw.replace("\\\"gold\\\":4500", "\\\"gold\\\":99999999")
        assertNotEquals(raw, tampered, "Expected tamper replace to mutate gold balance")
        assertFalse(SaveSystem.decode(tampered).integrityOk, "Tampered save must fail SHA-256 checksum")

        // Write tampered primary file with no backup — loader must reject it safely
        file.writeText(tampered)
        val rejected = SaveSystem.loadFromFile(file, 50_000L)
        assertNotEquals(99999999L, rejected.state.wallet.gold, "Loader must never accept tampered balance")

        // Save valid state twice so .bak exists, then corrupt primary file and confirm backup recovery
        assertTrue(SaveSystem.saveToFile(file, state))
        assertTrue(SaveSystem.saveToFile(file, state.copy(playerName = "SirLatest")))
        file.writeText("{corrupted-json")
        val recovered = SaveSystem.loadFromFile(file, 50_000L)
        assertTrue(recovered.fromBackup, "Corrupted save must recover from backup")
        assertEquals("SirTest", recovered.state.playerName)
        dir.deleteRecursively()
    }

    @Test
    fun localDevMultiplayerClanChatDonationsWarAndRateLimiter() {
        val cfg = BackendConfig("", "")
        assertFalse(cfg.isOnlineConfigured)

        val mp = LocalDevMultiplayerService()
        assertFalse(mp.isOnline)
        assertTrue(mp.statusBadge.contains("LOCAL DEV"))

        val p = BuildingSystem.createStarterKingdom(nowMs = 60_000L)
        assertTrue(mp.loadClans().size >= 3)
        val created = mp.createClan(p, "Iron Falcons", "Test clan").getOrThrow()
        assertTrue(created.name.contains("Iron Falcons"))
        assertTrue(mp.sendMessage(p, created.id, "Ready for war!").isSuccess)
        assertTrue(mp.chatMessages(created.id).any { it.text.contains("Ready for war!") })
        assertTrue(mp.requestTroops(p, created.id, TroopType.DRAGON).isSuccess)
        assertTrue(mp.startWar(created.id).isSuccess)
        assertTrue(mp.playerLeaderboard(p).isNotEmpty())
        assertTrue(mp.clanLeaderboard(created).isNotEmpty())

        val limiter = RateLimiter(maxCalls = 2, windowMs = 10_000L)
        assertTrue(limiter.allow(0L))
        assertTrue(limiter.allow(100L))
        assertFalse(limiter.allow(200L))
        assertTrue(limiter.allow(11_000L))
    }

    @Test
    fun mapCameraPanZoomAndClampWork() {
        val cam = MapCamera()
        cam.viewport = Box(0f, 0f, 1120f, 630f)
        cam.snapTo(Point(700f, 700f), 1.0f)
        cam.zoomAt(Point(560f, 315f), 1.5f)
        cam.step(0.5f)
        assertTrue(cam.zoom in 0.72f..2.4f)
        val wp = cam.screenToWorld(Point(560f, 315f))
        val sp = cam.worldToScreen(wp)
        assertTrue(abs(sp.x - 560f) < 2f)
        assertTrue(abs(sp.y - 315f) < 2f)
    }

    @Test
    fun renderVisualVerificationScreenshots() {
        val outDir = System.getProperty("screenshotDir")?.let { File(it) }
            ?: File(repoRoot, "kingdoms-core/build/screenshots")
        outDir.mkdirs()

        val w = 1120
        val h = 630
        val host = DummyHost()
        val now = System.currentTimeMillis()
        val richState = BuildingSystem.createStarterKingdom(nowMs = now).copy(
            playerName = "Commander Kael",
            kingdomName = "Aether Citadel",
            trophies = 1480,
            xp = 210,
            level = 4,
            wallet = ResourceWallet(gold = 12800, elixir = 11400, darkElixir = 640, gems = 490, builderTokens = 9),
            army = mapOf(
                TroopType.SWORDSMAN to 8,
                TroopType.ARCHER to 10,
                TroopType.GIANT to 3,
                TroopType.MAGE to 4,
                TroopType.HEALER to 1,
                TroopType.DRAGON to 2,
                TroopType.GOBLIN to 6,
                TroopType.GOLEM to 1,
                TroopType.ASSASSIN to 2,
                TroopType.ROYAL_KNIGHT to 2,
            ),
            spells = mapOf(
                SpellType.STORM to 2,
                SpellType.HEAL to 2,
                SpellType.FURY to 1,
                SpellType.FROST to 1,
            ),
            stats = PlayerStats(battlesWon = 11, battlesLost = 3, totalStars = 28, buildingsUpgraded = 19, troopsTrained = 140),
            seasonPoints = 320,
        )

        val screen = KingdomsScreen(richState, host)
        fun snap(name: String) {
            val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
            val g = img.createGraphics()
            val surf = Java2DSurface(g, assetsDir)
            screen.render(surf, w.toFloat(), h.toFloat())
            g.dispose()
            ImageIO.write(img, "png", File(outDir, "$name.png"))
        }

        // 1. Loading screen
        screen.advanceTimeForTest(0.55f)
        snap("01_loading")

        // 2. Main Menu
        screen.advanceTimeForTest(1.5f)
        snap("02_menu")

        // 3. Kingdom View with Town Hall selected
        screen.switchScreen(KowScreen.KINGDOM)
        screen.selectedBuildingId = richState.buildings.firstOrNull { it.type == BuildingType.TOWN_HALL }?.id
        screen.advanceTimeForTest(0.5f)
        snap("03_kingdom")

        // 4. Shop overlay
        screen.switchScreen(KowScreen.SHOP)
        snap("04_shop")

        // 5. Army overlay
        screen.switchScreen(KowScreen.ARMY)
        snap("05_army")

        // 6. Battle Prep screen
        screen.switchScreen(KowScreen.BATTLE_PREP)
        snap("06_battle_prep")

        // 7. Live Battle mid-siege with Dragons, Giants, Mages, Spells & Explosions!
        screen.startBattle()
        screen.activeBattle?.let { b ->
            listOf(
                TroopType.GIANT to Point(12f * KingdomMap.TILE, 28f * KingdomMap.TILE),
                TroopType.GIANT to Point(19f * KingdomMap.TILE, 28f * KingdomMap.TILE),
                TroopType.DRAGON to Point(10f * KingdomMap.TILE, 26f * KingdomMap.TILE),
                TroopType.DRAGON to Point(21f * KingdomMap.TILE, 26f * KingdomMap.TILE),
                TroopType.MAGE to Point(14f * KingdomMap.TILE, 29f * KingdomMap.TILE),
                TroopType.MAGE to Point(17f * KingdomMap.TILE, 29f * KingdomMap.TILE),
                TroopType.ARCHER to Point(15.5f * KingdomMap.TILE, 29.5f * KingdomMap.TILE),
                TroopType.ROYAL_KNIGHT to Point(16f * KingdomMap.TILE, 28.5f * KingdomMap.TILE),
                TroopType.HEALER to Point(13f * KingdomMap.TILE, 29f * KingdomMap.TILE),
            ).forEach { (t, pt) ->
                b.selectTroop(t)
                b.deployAt(pt)
            }
            b.selectSpell(SpellType.FURY)
            b.deployAt(Point(15.5f * KingdomMap.TILE, 23f * KingdomMap.TILE))
            b.selectSpell(SpellType.STORM)
            val th = b.enemy.buildings.first { it.type == BuildingType.TOWN_HALL }
            b.deployAt(KingdomMap.buildingCenterWorld(th))
        }
        screen.advanceTimeForTest(4.0f)
        snap("07_battle_live")

        // 8. Clan Hall (Local Dev Mode)
        screen.switchScreen(KowScreen.CLAN)
        snap("08_clan")

        // 9. Profile
        screen.switchScreen(KowScreen.PROFILE)
        snap("09_profile")

        // 10. Settings
        screen.switchScreen(KowScreen.SETTINGS)
        snap("10_settings")

        // 11. Daily Rewards
        screen.switchScreen(KowScreen.DAILY_REWARDS)
        snap("11_daily_rewards")

        // 12. Leaderboards
        screen.switchScreen(KowScreen.LEADERBOARDS)
        snap("12_leaderboards")

        assertTrue(File(outDir, "07_battle_live.png").length() > 10_000L, "Battle screenshot should be rich PNG")
    }

    private class DummyHost : KingdomsHost {
        override val sound: GameSoundEngine = object : GameSoundEngine {
            override fun playMusic(track: MusicTrack) = Unit
            override fun playSfx(cue: SoundCue) = Unit
            override fun updateVolumes(musicVol: Float, sfxVol: Float, musicMuted: Boolean, sfxMuted: Boolean) = Unit
            override fun pause() = Unit
            override fun resume() = Unit
            override fun stopAll() = Unit
        }
        override val multiplayer: MultiplayerService = LocalDevMultiplayerService()
        override fun redraw() = Unit
        override fun saveState(state: PlayerState) = Unit
        override fun resetKingdom(): PlayerState = BuildingSystem.createStarterKingdom()
        override fun promptText(title: String, initial: String, onAccept: (String) -> Unit) = Unit
        override fun copyToClipboard(label: String, text: String) = Unit
    }

    /** Java2D Surface backed by the actual Inter fonts and Android asset PNG/JPG files. */
    private class Java2DSurface(private val g: Graphics2D, private val assets: File) : Surface {
        private val states = ArrayDeque<Pair<AffineTransform, Shape?>>()
        private val images = mutableMapOf<String, BufferedImage?>()
        private val fonts = mutableMapOf<Int, Font>()

        init {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            for (w in listOf(480, 650, 750)) {
                val f = File(assets, "fonts/Inter-$w.ttf")
                if (f.exists()) fonts[w] = Font.createFont(Font.TRUETYPE_FONT, f)
            }
        }

        private fun img(key: String): BufferedImage? {
            if (images.containsKey(key)) return images[key]
            val f = File(assets, key)
            val loaded = if (f.exists()) ImageIO.read(f) else null
            images[key] = loaded
            return loaded
        }

        private fun awtFont(size: Float, weight: Weight): Font =
            (fonts[weight.value] ?: fonts[480] ?: Font("SansSerif", Font.PLAIN, 12)).deriveFont(size)

        override fun save() { states.push(g.transform to g.clip) }
        override fun scale(factor: Float) { g.scale(factor.toDouble(), factor.toDouble()) }
        override fun restore() {
            val (t, c) = states.pop()
            g.transform = t
            g.clip = c
        }
        override fun clip(box: Box, radius: Float) {
            val shape: Shape = if (radius > 0f) RoundRectangle2D.Float(box.x, box.y, box.w, box.h, radius * 2, radius * 2)
            else java.awt.geom.Rectangle2D.Float(box.x, box.y, box.w, box.h)
            g.clip(shape)
        }
        override fun rotate(degrees: Float, cx: Float, cy: Float) {
            g.rotate(Math.toRadians(degrees.toDouble()), cx.toDouble(), cy.toDouble())
        }
        override fun rect(box: Box, color: Int, radius: Float, stroke: Float) {
            g.color = Color(color, true)
            val shape: Shape = if (radius > 0f) RoundRectangle2D.Float(box.x, box.y, box.w, box.h, radius * 2, radius * 2)
            else java.awt.geom.Rectangle2D.Float(box.x, box.y, box.w, box.h)
            if (stroke > 0f) {
                g.stroke = BasicStroke(stroke)
                g.draw(shape)
            } else g.fill(shape)
        }
        override fun oval(box: Box, color: Int, stroke: Float) {
            g.color = Color(color, true)
            val shape = Ellipse2D.Float(box.x, box.y, box.w, box.h)
            if (stroke > 0f) {
                g.stroke = BasicStroke(stroke)
                g.draw(shape)
            } else g.fill(shape)
        }
        override fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int, stroke: Float) {
            g.color = Color(color, true)
            g.stroke = BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.draw(Line2D.Float(x1, y1, x2, y2))
        }
        override fun fade(box: Box, left: Int, right: Int) {
            g.paint = GradientPaint(box.x, box.y, Color(left, true), box.right, box.y, Color(right, true))
            g.fill(java.awt.geom.Rectangle2D.Float(box.x, box.y, box.w, box.h))
        }
        override fun textWidth(text: String, size: Float, weight: Weight): Float =
            g.getFontMetrics(awtFont(size, weight)).stringWidth(text).toFloat()
        override fun text(text: String, x: Float, cy: Float, size: Float, color: Int, weight: Weight, align: Align) {
            val f = awtFont(size, weight)
            g.font = f
            g.color = Color(color, true)
            val fm = g.fontMetrics
            val w = fm.stringWidth(text).toFloat()
            val px = when (align) { Align.LEFT -> x; Align.CENTER -> x - w / 2f; Align.RIGHT -> x - w }
            val py = cy + (fm.ascent - fm.descent) / 2f
            g.drawString(text, px, py)
        }
        override fun imageBounds(key: String): Box? = img(key)?.let { Box(0f, 0f, it.width.toFloat(), it.height.toFloat()) }
        override fun blit(key: String, source: Box, dest: Box, opacity: Float, tint: Int?, smooth: Boolean) {
            val im = img(key) ?: return
            val prevComp = g.composite
            g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, opacity.coerceIn(0f, 1f))
            g.drawImage(
                im,
                dest.x.toInt(), dest.y.toInt(), dest.right.toInt(), dest.bottom.toInt(),
                source.x.toInt(), source.y.toInt(), source.right.toInt(), source.bottom.toInt(),
                null,
            )
            g.composite = prevComp
        }
    }
}
