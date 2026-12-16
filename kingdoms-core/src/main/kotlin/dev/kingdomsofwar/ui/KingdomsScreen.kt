package dev.kingdomsofwar.ui

import dev.first2d.engine.core.Box
import dev.first2d.engine.core.Game
import dev.first2d.engine.core.Point
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Fit
import dev.first2d.engine.render.Weight
import dev.first2d.engine.render.clipped
import dev.first2d.engine.render.image
import dev.first2d.runtime.CanvasScreen
import dev.first2d.runtime.Drag
import dev.first2d.runtime.Scroll
import dev.first2d.runtime.Ui
import dev.kingdomsofwar.audio.GameSoundEngine
import dev.kingdomsofwar.audio.MusicTrack
import dev.kingdomsofwar.audio.SoundCue
import dev.kingdomsofwar.data.*
import dev.kingdomsofwar.economy.Economy
import dev.kingdomsofwar.net.*
import dev.kingdomsofwar.progression.Progression
import dev.kingdomsofwar.sim.*
import dev.kingdomsofwar.world.KingdomMap
import dev.kingdomsofwar.world.MapCamera
import kotlin.math.max
import kotlin.math.min

enum class KowScreen {
    LOADING, MENU, KINGDOM, SHOP, ARMY, BATTLE_PREP, BATTLE,
    CLAN, PROFILE, SETTINGS, ACHIEVEMENTS, LEADERBOARDS, DAILY_REWARDS
}

interface KingdomsHost {
    fun redraw()
    fun saveState(state: PlayerState)
    fun resetKingdom(): PlayerState
    fun promptText(title: String, initial: String, onAccept: (String) -> Unit)
    fun copyToClipboard(label: String, text: String)
    val sound: GameSoundEngine
    val multiplayer: MultiplayerService
    fun nowMs(): Long = System.currentTimeMillis()
}

/**
 * Full landscape mobile strategy game screen built strictly on First2D's CanvasScreen & Surface.
 * Coordinates all 14 polished screens, camera input, autosave, economy ticks, audio, and battles.
 */
class KingdomsScreen(
    initialState: PlayerState,
    internal val host: KingdomsHost,
) : CanvasScreen({ _ -> host.redraw() }) {

    internal var state: PlayerState = initialState
        private set
    internal var screen: KowScreen = KowScreen.LOADING
    internal var previousScreen: KowScreen = KowScreen.KINGDOM

    internal val camera = MapCamera()
    internal var timeSeconds = 0f
    private var lastFrameNanos = 0L
    private var loadProgress = 0f
    private var tickAccumulator = 0f
    private var dirtySave = false
    private var saveTimer = 0f

    // Map interaction state
    internal var selectedBuildingId: String? = null
    internal var movingBuildingId: String? = null
    internal var placingType: BuildingType? = null
    internal var ghostGrid: Pair<Int, Int>? = null
    private var lastDragPoint: Point? = null

    // UI tabs & scroll state
    internal var shopCategory = BuildingCategory.ECONOMY
    internal var armyTab = 0 // 0=Troops, 1=Spells, 2=Research, 3=Queue
    internal var clanTab = 0 // 0=Browse, 1=Members, 2=Chat, 3=Donations, 4=War
    internal var questsTab = 0 // 0=Missions, 1=Achievements, 2=Season
    internal var rankTab = 0 // 0=Players, 1=Clans
    internal var showResetConfirm = false
    internal var showBattleSummary = false
    internal val listScroll = Scroll()

    // Battle state
    internal var enemyIndex = 0
    internal var scoutedEnemy: EnemyKingdom = EnemyAI.pickOpponent(state, 0)
    internal var activeBattle: BattleEngine? = null
    private var battleResultApplied = false
    internal var activeClan: ClanInfo? = null

    // Notifications / toast
    internal var toastText = ""
    private var toastTimer = 0f

    override val game: Game? = null
    override val running: Boolean = true

    init {
        state = Economy.tickCollectors(state, host.nowMs())
        state = Progression.ensureMissionDay(state, host.nowMs())
        camera.snapTo(Point(KingdomMap.WORLD_W / 2f, KingdomMap.WORLD_H / 2f), 1.15f)
        host.sound.updateVolumes(state.settings.musicVolume, state.settings.sfxVolume, state.settings.musicMuted, state.settings.sfxMuted)
        host.sound.playMusic(MusicTrack.MENU)
        state.clanId?.let { cid -> activeClan = host.multiplayer.loadClans().firstOrNull { it.id == cid } }
    }

    internal fun notify(msg: String, cue: SoundCue? = null) {
        toastText = msg.take(88)
        toastTimer = 3.0f
        if (cue != null) host.sound.playSfx(cue)
        host.redraw()
    }

    internal fun commit(newState: PlayerState, msg: String = "", cue: SoundCue? = null) {
        state = newState.copy(revision = state.revision + 1L, lastSavedMs = host.nowMs(), lastActiveMs = host.nowMs())
        dirtySave = true
        host.sound.updateVolumes(state.settings.musicVolume, state.settings.sfxVolume, state.settings.musicMuted, state.settings.sfxMuted)
        if (msg.isNotBlank()) notify(msg, cue)
        else if (cue != null) host.sound.playSfx(cue)
    }

    fun flushSave() {
        if (dirtySave) {
            dirtySave = false
            saveTimer = 0f
            host.saveState(state)
        }
    }

    override fun pause() {
        flushSave()
        host.sound.pause()
        super.pause()
    }

    fun resumeGame() {
        val now = host.nowMs()
        state = Economy.tickCollectors(state, now)
        state = Progression.ensureMissionDay(state, now)
        lastFrameNanos = 0L
        host.sound.resume()
    }

    override fun back(): Boolean {
        return when (screen) {
            KowScreen.LOADING, KowScreen.MENU -> false
            KowScreen.KINGDOM -> {
                if (placingType != null || movingBuildingId != null) {
                    placingType = null; movingBuildingId = null; ghostGrid = null
                    host.redraw(); true
                } else if (selectedBuildingId != null) {
                    selectedBuildingId = null
                    host.redraw(); true
                } else {
                    flushSave()
                    switchScreen(KowScreen.MENU)
                    true
                }
            }
            KowScreen.BATTLE -> {
                if (showBattleSummary) {
                    exitBattle()
                } else {
                    activeBattle?.endBattle()
                    finalizeBattleIfEnded()
                }
                true
            }
            else -> {
                showResetConfirm = false
                switchScreen(KowScreen.KINGDOM)
                true
            }
        }
    }

    internal fun switchScreen(target: KowScreen) {
        controls.cancel()
        previousScreen = screen
        screen = target
        listScroll.reset()
        showResetConfirm = false
        val music = when (target) {
            KowScreen.LOADING, KowScreen.MENU -> MusicTrack.MENU
            KowScreen.BATTLE, KowScreen.BATTLE_PREP -> MusicTrack.BATTLE
            else -> MusicTrack.KINGDOM
        }
        host.sound.playMusic(music)
        host.sound.playSfx(SoundCue.CLICK)
        if (target == KowScreen.BATTLE_PREP) {
            scoutedEnemy = EnemyAI.pickOpponent(state, enemyIndex)
        }
        host.redraw()
    }

    fun stepSimulation(dt: Float) {
        val clamped = dt.coerceIn(0f, 0.05f)
        timeSeconds += clamped
        if (toastTimer > 0f) toastTimer = max(0f, toastTimer - clamped)

        if (screen == KowScreen.LOADING) {
            loadProgress = min(1f, loadProgress + clamped * 0.9f)
            if (loadProgress >= 1f) switchScreen(KowScreen.MENU)
        }

        camera.step(clamped)

        if (screen == KowScreen.BATTLE) {
            val b = activeBattle
            if (b != null) {
                b.step(clamped)
                if (b.phase == BattlePhase.ENDED && !battleResultApplied) {
                    finalizeBattleIfEnded()
                }
            }
        }

        // Periodic economy, construction, and training ticks (every 1s)
        tickAccumulator += clamped
        if (tickAccumulator >= 1.0f) {
            tickAccumulator = 0f
            val now = host.nowMs()
            var next = Economy.tickCollectors(state, now)
            val (afterBuild, finishedMsgs) = BuildingSystem.finishCompleted(next, now)
            next = afterBuild
            val (afterTrain, trainedCount) = ArmySystem.advanceTraining(next, now)
            next = afterTrain
            if (next != state) {
                state = next
                dirtySave = true
                if (finishedMsgs.isNotEmpty()) notify(finishedMsgs.first(), SoundCue.UPGRADE)
                else if (trainedCount > 0) notify("+$trainedCount troops ready in camp!", SoundCue.COLLECT)
            }
        }

        // Debounced autosave every 6 seconds if dirty
        if (dirtySave) {
            saveTimer += clamped
            if (saveTimer >= 6.0f) flushSave()
        }
    }

    fun advanceTimeForTest(seconds: Float, stepDt: Float = 1f / 30f) {
        var rem = seconds
        while (rem > 0f) {
            val d = min(rem, stepDt)
            stepSimulation(d)
            rem -= d
        }
    }

    override fun zoom(x: Float, y: Float, factor: Float): Boolean {
        if (screen != KowScreen.KINGDOM && screen != KowScreen.BATTLE && screen != KowScreen.BATTLE_PREP) return false
        camera.zoomAt(Point(x / scale, y / scale), factor)
        host.redraw()
        return true
    }

    internal fun startPlacement(type: BuildingType) {
        placingType = type
        movingBuildingId = null
        selectedBuildingId = null
        val center = KingdomMap.worldToGrid(camera.focus.x, camera.focus.y)
        ghostGrid = center.first.coerceIn(KingdomMap.BUILD_MIN, KingdomMap.BUILD_MAX - type.sizeTiles + 1) to
            center.second.coerceIn(KingdomMap.BUILD_MIN, KingdomMap.BUILD_MAX - type.sizeTiles + 1)
        switchScreen(KowScreen.KINGDOM)
        notify("Tap or drag to place ${type.title}")
    }

    internal fun startMove(building: BuildingInstance) {
        movingBuildingId = building.id
        placingType = null
        selectedBuildingId = null
        ghostGrid = building.gridX to building.gridY
        notify("Drag & confirm new spot for ${building.type.title}")
    }

    internal fun startBattle() {
        val totalTroops = state.army.values.sum()
        if (totalTroops <= 0) {
            notify("Train troops before attacking!", SoundCue.ERROR)
            switchScreen(KowScreen.ARMY)
            return
        }
        battleResultApplied = false
        showBattleSummary = false
        activeBattle = BattleEngine(
            enemy = scoutedEnemy,
            playerArmy = state.army,
            playerSpells = state.spells,
            troopLevels = state.troopLevels,
            labLevel = max(1, state.labLevel),
            onSound = { host.sound.playSfx(it) },
            onShake = { camera.shake(it) },
        )
        camera.snapTo(Point(KingdomMap.WORLD_W / 2f, KingdomMap.WORLD_H / 2f), 0.92f)
        switchScreen(KowScreen.BATTLE)
        notify("Tap green border grass to deploy troops!")
    }

    internal fun finalizeBattleIfEnded() {
        val b = activeBattle ?: return
        if (b.phase != BattlePhase.ENDED || battleResultApplied) return
        battleResultApplied = true
        val next = BattleEngine.applyResult(state, b, host.nowMs())
        commit(next)
        flushSave()
        showBattleSummary = true
        host.redraw()
    }

    internal fun exitBattle() {
        activeBattle = null
        showBattleSummary = false
        battleResultApplied = false
        enemyIndex++
        scoutedEnemy = EnemyAI.pickOpponent(state, enemyIndex)
        switchScreen(KowScreen.KINGDOM)
    }

    override fun draw(ui: Ui) {
        val nowNanos = System.nanoTime()
        if (lastFrameNanos > 0L) {
            val dt = ((nowNanos - lastFrameNanos) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
            stepSimulation(dt)
        }
        lastFrameNanos = nowNanos

        camera.viewport = ui.screen
        when (screen) {
            KowScreen.LOADING -> drawLoading(ui)
            KowScreen.MENU -> drawMenu(ui)
            KowScreen.KINGDOM -> drawKingdom(ui)
            KowScreen.SHOP -> { drawKingdomBackdrop(ui); drawShopOverlay(ui) }
            KowScreen.ARMY -> { drawKingdomBackdrop(ui); drawArmyOverlay(ui) }
            KowScreen.BATTLE_PREP -> drawBattlePrep(ui)
            KowScreen.BATTLE -> drawBattle(ui)
            KowScreen.CLAN -> { drawKingdomBackdrop(ui); drawClanOverlay(ui) }
            KowScreen.PROFILE -> { drawKingdomBackdrop(ui); drawProfileOverlay(ui) }
            KowScreen.SETTINGS -> { drawKingdomBackdrop(ui); drawSettingsOverlay(ui) }
            KowScreen.ACHIEVEMENTS -> { drawKingdomBackdrop(ui); drawQuestsOverlay(ui) }
            KowScreen.LEADERBOARDS -> { drawKingdomBackdrop(ui); drawLeaderboardsOverlay(ui) }
            KowScreen.DAILY_REWARDS -> { drawKingdomBackdrop(ui); drawDailyRewardsOverlay(ui) }
        }

        // Global toast notification banner
        if (toastTimer > 0f && toastText.isNotEmpty() && screen != KowScreen.LOADING) {
            val tw = min(ui.w - 40f, ui.s.textWidth(toastText, 14f, Weight.BOLD) + 46f)
            val box = Box(ui.w / 2f - tw / 2f, if (screen == KowScreen.BATTLE) 74f else 66f, tw, 36f)
            ui.s.rect(box, 0xE6141E2B.toInt(), 18f)
            ui.s.rect(box.inset(0.8f), KoWPalette.goldBorder, 18f, 1.4f)
            ui.s.text(toastText, box.cx, box.cy, 13.5f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)
        }
    }

    private fun drawLoading(ui: Ui) = with(ui) {
        s.image("art/kow_banner.jpg", screen, Fit.COVER)
        s.rect(screen, 0x7A0C1219.toInt())
        val logoSize = 112f
        s.image("icons/kow_logo.png", Box(w / 2f - logoSize / 2f, h * 0.22f, logoSize, logoSize), Fit.CONTAIN)
        s.text("KINGDOMS OF WAR", w / 2f, h * 0.22f + logoSize + 34f, 40f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)
        s.text("FORGE YOUR REALM  ·  CONQUER THE LAND", w / 2f, h * 0.22f + logoSize + 66f, 14f, KoWPalette.text, Weight.MEDIUM, Align.CENTER)
        val bar = Box(w / 2f - 190f, h * 0.72f, 380f, 18f)
        progressBar(bar, loadProgress, KoWPalette.gold, 0xD00A1017.toInt(), 9f)
        val tip = when {
            loadProgress < 0.35f -> "Loading kingdom terrain & buildings…"
            loadProgress < 0.7f -> "Preparing troops & battle engines…"
            else -> "Entering ${state.kingdomName}…"
        }
        s.text(tip, w / 2f, bar.bottom + 22f, 13f, KoWPalette.text, Weight.MEDIUM, Align.CENTER)
    }

    private fun drawMenu(ui: Ui) = with(ui) {
        s.image("art/kow_banner.jpg", screen, Fit.COVER)
        s.rect(screen, 0x620D141E.toInt())
        // Top backend status pill
        val badgeW = s.textWidth(host.multiplayer.statusBadge, 11.5f, Weight.BOLD) + 26f
        badgeChip(Box(w - badgeW - 18f, 16f, badgeW, 28f), host.multiplayer.statusBadge,
            if (host.multiplayer.isOnline) KoWPalette.emeraldDark else 0xD9594112.toInt(),
            if (host.multiplayer.isOnline) 0xFFB8FFD2.toInt() else KoWPalette.textGold)

        // Left hero title + crest
        val logoSize = if (compact) 84f else 112f
        s.image("icons/kow_logo.png", Box(w / 2f - logoSize / 2f, h * 0.14f, logoSize, logoSize), Fit.CONTAIN)
        s.text("KINGDOMS OF WAR", w / 2f, h * 0.14f + logoSize + 36f, if (compact) 36f else 48f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)
        s.text("Real-Time Fantasy Strategy  ·  Built on First2D", w / 2f, h * 0.14f + logoSize + 70f, 15f, KoWPalette.text, Weight.MEDIUM, Align.CENTER)

        val playBtn = Box(w / 2f - 135f, h * 0.62f, 270f, 58f)
        fantasyButton(playBtn, "ENTER KINGDOM", "gold", "play", 19f) {
            switchScreen(KowScreen.KINGDOM)
        }
        val subY = playBtn.bottom + 18f
        fantasyButton(Box(w / 2f - 208f, subY, 130f, 42f), "Profile", "slate", "earth", 14f) { switchScreen(KowScreen.PROFILE) }
        fantasyButton(Box(w / 2f - 65f, subY, 130f, 42f), "Rankings", "slate", "sprites/res_trophy.png", 14f) { switchScreen(KowScreen.LEADERBOARDS) }
        fantasyButton(Box(w / 2f + 78f, subY, 130f, 42f), "Settings", "slate", "settings", 14f) { switchScreen(KowScreen.SETTINGS) }

        s.text("Town Hall Lv.${state.townHallLevel}  ·  ${state.trophies} Trophies  ·  Player ${state.playerName}",
            w / 2f, h - 24f, 13f, 0xFFE2E8F0.toInt(), Weight.MEDIUM, Align.CENTER)
    }

    private fun drawKingdomBackdrop(ui: Ui) {
        val now = host.nowMs()
        ui.s.clipped(ui.screen) {
            WorldRenderer.drawHomeKingdom(ui.s, camera, state, null, null, null, null, timeSeconds, now, state.settings.showGrid)
        }
        ui.s.rect(ui.screen, 0x7A0C131C.toInt())
    }

    private fun drawKingdom(ui: Ui) = with(ui) {
        val now = host.nowMs()
        val ghostType = placingType ?: movingBuildingId?.let { id -> state.buildings.firstOrNull { it.id == id }?.type }
        s.clipped(screen) {
            WorldRenderer.drawHomeKingdom(
                s, camera, state, selectedBuildingId, movingBuildingId,
                ghostType, ghostGrid, timeSeconds, now, state.settings.showGrid,
            )
        }

        // Map hit area (drag to pan OR drag ghost; tap to select/collect/place!)
        controls.hit(
            screen,
            "Kingdom Map",
            drag = { _, cur, phase ->
                if (phase == Drag.MOVE) {
                    if (ghostType != null) {
                        val wPos = camera.screenToWorld(cur)
                        val (gx, gy) = KingdomMap.worldToGrid(wPos.x, wPos.y)
                        ghostGrid = gx.coerceIn(KingdomMap.BUILD_MIN, KingdomMap.BUILD_MAX - ghostType.sizeTiles + 1) to
                            gy.coerceIn(KingdomMap.BUILD_MIN, KingdomMap.BUILD_MAX - ghostType.sizeTiles + 1)
                    } else {
                        val prev = lastDragPoint ?: cur
                        camera.panByScreen(cur.x - prev.x, cur.y - prev.y)
                    }
                    lastDragPoint = cur
                } else {
                    lastDragPoint = null
                }
            },
            tap = { pt -> handleKingdomTap(pt, now) },
        )

        drawKingdomHud(ui, now)

        // Ghost placement / move confirmation bar
        if (ghostType != null && ghostGrid != null) {
            val (gx, gy) = ghostGrid!!
            val bar = Box(w / 2f - 190f, h - 78f, 380f, 58f)
            fantasyPanel(bar, 14f, goldRim = true)
            val valid = KingdomMap.canPlace(ghostType, gx, gy, state.buildings, state.obstacles, movingBuildingId)
            fantasyButton(Box(bar.x + 12f, bar.y + 9f, 110f, 40f), "Cancel", "red", "x", 14f) {
                placingType = null; movingBuildingId = null; ghostGrid = null
            }
            label(ghostType.title, bar.x + 132f, bar.cy, 118f, 13.5f, KoWPalette.text, Weight.BOLD)
            fantasyButton(Box(bar.right - 122f, bar.y + 9f, 110f, 40f), "Confirm", "green", "check", 14f, enabled = valid) {
                val res = if (movingBuildingId != null) {
                    BuildingSystem.move(state, movingBuildingId!!, gx, gy)
                } else {
                    BuildingSystem.place(state, ghostType, gx, gy, now)
                }
                when (res) {
                    is ActionResult.Ok -> {
                        commit(res.state, res.message, SoundCue.BUILD)
                        placingType = null; movingBuildingId = null; ghostGrid = null
                    }
                    is ActionResult.Fail -> notify(res.reason, SoundCue.ERROR)
                }
            }
            return@with
        }

        // Selected building info panel at bottom center
        val selected = selectedBuildingId?.let { id -> state.buildings.firstOrNull { it.id == id } }
        if (selected != null) {
            drawSelectedBuildingBar(ui, selected, now)
            return@with
        }

        // Normal bottom dock navigation
        drawBottomDock(ui)
    }

    private fun handleKingdomTap(pt: Point, nowMs: Long) {
        val wp = camera.screenToWorld(pt)
        val (gx, gy) = KingdomMap.worldToGrid(wp.x, wp.y)
        val ghostType = placingType ?: movingBuildingId?.let { id -> state.buildings.firstOrNull { it.id == id }?.type }
        if (ghostType != null) {
            ghostGrid = gx.coerceIn(KingdomMap.BUILD_MIN, KingdomMap.BUILD_MAX - ghostType.sizeTiles + 1) to
                gy.coerceIn(KingdomMap.BUILD_MIN, KingdomMap.BUILD_MAX - ghostType.sizeTiles + 1)
            host.sound.playSfx(SoundCue.CLICK)
            return
        }
        val b = KingdomMap.buildingAt(gx, gy, state.buildings)
        if (b != null) {
            // If collector has harvestable resources, first tap collects them!
            if (Economy.producedResource(b) != null && b.storedResource >= 10L && !b.isUpgrading(nowMs)) {
                val (next, gained) = Economy.collectFrom(state, b.id, nowMs)
                if (gained > 0L) {
                    commit(next, "+${Economy.formatCompact(gained)} ${Economy.producedResource(b)!!.title}!", SoundCue.COLLECT)
                    selectedBuildingId = b.id
                    return
                }
            }
            selectedBuildingId = b.id
            host.sound.playSfx(SoundCue.CLICK)
            return
        }
        val obs = KingdomMap.obstacleAt(gx, gy, state.obstacles)
        if (obs != null) {
            when (val res = BuildingSystem.clearObstacle(state, obs.id)) {
                is ActionResult.Ok -> commit(res.state, res.message, SoundCue.COLLECT)
                is ActionResult.Fail -> notify(res.reason, SoundCue.ERROR)
            }
            return
        }
        selectedBuildingId = null
    }

    private fun drawKingdomHud(ui: Ui, nowMs: Long) = with(ui) {
        // Left profile/level/trophy cluster
        val prof = Box(12f, 10f, 168f, 46f)
        s.rect(prof, KoWPalette.glass, 12f)
        s.rect(prof.inset(0.6f), KoWPalette.goldBorder, 12f, 1.2f)
        s.image("icons/kow_logo.png", Box(prof.x + 6f, prof.cy - 17f, 34f, 34f), Fit.CONTAIN)
        label(state.playerName, prof.x + 46f, prof.y + 15f, 114f, 13.5f, KoWPalette.text, Weight.BOLD)
        s.text("Lv.${state.level}  ·  ${state.trophies} Trophies", prof.x + 46f, prof.y + 33f, 11f, KoWPalette.textGold, Weight.MEDIUM)
        controls.hit(prof, "Profile") { switchScreen(KowScreen.PROFILE) }

        // Builders & mode badge
        val bld = Box(188f, 10f, 92f, 46f)
        s.rect(bld, KoWPalette.glass, 12f)
        s.rect(bld.inset(0.6f), 0x44FFFFFF, 12f, 1f)
        s.text("Builders", bld.cx, bld.y + 14f, 10.5f, KoWPalette.textMuted, Weight.MEDIUM, Align.CENTER)
        s.text("${state.freeBuilders(nowMs)}/${state.builderCount}", bld.cx, bld.y + 32f, 15f, KoWPalette.text, Weight.BOLD, Align.CENTER)
        controls.hit(bld, "Builders") { shopCategory = BuildingCategory.KINGDOM; switchScreen(KowScreen.SHOP) }

        // Top-right 5 Resource pills
        val pillW = if (compact) 96f else 112f
        val gap = 6f
        val totalResW = pillW * 5 + gap * 4
        var rx = w - totalResW - 12f
        val entries = listOf(
            ResourceType.GOLD, ResourceType.ELIXIR, ResourceType.DARK_ELIXIR,
            ResourceType.GEMS, ResourceType.BUILDER_TOKENS,
        )
        for (res in entries) {
            val valNum = state.wallet[res]
            val cap = Economy.storageCap(state, res).coerceAtLeast(1L)
            resourcePill(Box(rx, 10f, pillW, 40f), res.icon, Economy.formatCompact(valNum),
                if (res == ResourceType.GEMS || res == ResourceType.BUILDER_TOKENS) 1f else valNum.toFloat() / cap,
                res.color) {
                val (next, totals) = Economy.collectAll(state, nowMs)
                if (totals.isNotEmpty()) {
                    val summary = totals.entries.joinToString("  ") { "+${Economy.formatCompact(it.value)} ${it.key.title}" }
                    commit(next, summary, SoundCue.COLLECT)
                } else {
                    notify("${res.title}: ${valNum} / ${Economy.formatCompact(cap)}")
                }
            }
            rx += pillW + gap
        }

        // Right-edge quick zoom / collect / daily buttons
        val rightX = w - 58f
        fantasyButton(Box(rightX, 66f, 46f, 38f), "+", "slate", fontSize = 19f) { camera.zoomAt(camera.viewport.center, 1.25f) }
        fantasyButton(Box(rightX, 110f, 46f, 38f), "−", "slate", fontSize = 19f) { camera.zoomAt(camera.viewport.center, 0.8f) }
        val collectable = state.buildings.sumOf { if (Economy.producedResource(it) != null) it.storedResource else 0L }
        if (collectable >= 10L) {
            fantasyButton(Box(w - 134f, 156f, 122f, 36f), "Collect All", "gold", "sprites/res_gold.png", 12f) {
                val (next, totals) = Economy.collectAll(state, nowMs)
                val msg = totals.entries.joinToString(" ") { "+${Economy.formatCompact(it.value)} ${it.key.title}" }
                commit(next, msg.ifBlank { "Collected!" }, SoundCue.COLLECT)
            }
        }
        val dailyReady = Progression.canClaimDailyReward(state, nowMs)
        fantasyButton(Box(12f, 66f, 116f, 36f), if (dailyReady) "Gift Ready!" else "Daily Gift",
            if (dailyReady) "gold" else "slate", "sparkles", 12f) { switchScreen(KowScreen.DAILY_REWARDS) }
    }

    private fun drawBottomDock(ui: Ui) = with(ui) {
        val barH = 66f
        val dockY = h - barH - 10f
        // Left BIG Attack button
        val atk = Box(12f, dockY - 4f, 134f, barH + 4f)
        fantasyButton(atk, "ATTACK!", "red", "sprites/res_star.png", 17f) { switchScreen(KowScreen.BATTLE_PREP) }

        // Center quick tabs
        val tabs = listOf(
            Triple("Army", "sprites/troop_swordsman.png", KowScreen.ARMY),
            Triple("Quests", "sparkles", KowScreen.ACHIEVEMENTS),
            Triple("Clan", "shield-check", KowScreen.CLAN),
            Triple("Ranks", "sprites/res_trophy.png", KowScreen.LEADERBOARDS),
            Triple("Settings", "settings", KowScreen.SETTINGS),
        )
        val tabW = if (compact) 84f else 98f
        val totalW = tabs.size * tabW + (tabs.size - 1) * 8f
        var tx = (w - totalW) / 2f
        for ((title, ic, dest) in tabs) {
            val box = Box(tx, dockY + 8f, tabW, barH - 8f)
            fantasyPanel(box, 12f)
            if (ic.startsWith("sprites/")) {
                if (ic.contains("troop_")) s.spriteFrame(ic, 0, 0, 4, 4, Box(box.cx - 15f, box.y + 4f, 30f, 30f))
                else s.image(ic, Box(box.cx - 13f, box.y + 5f, 26f, 26f), Fit.CONTAIN)
            } else {
                icon(ic, Box(box.cx - 13f, box.y + 5f, 26f, 26f), KoWPalette.textGold, 22f)
            }
            s.text(title, box.cx, box.bottom - 12f, 11.5f, KoWPalette.text, Weight.BOLD, Align.CENTER)
            feedback(box, 12f)
            controls.hit(box, title) { switchScreen(dest) }
            tx += tabW + 8f
        }

        // Right BIG Shop button
        val shop = Box(w - 146f, dockY - 4f, 134f, barH + 4f)
        fantasyButton(shop, "SHOP", "green", "plus", 17f) { switchScreen(KowScreen.SHOP) }
    }

    private fun drawSelectedBuildingBar(ui: Ui, b: BuildingInstance, nowMs: Long) = with(ui) {
        val barW = min(w - 32f, 760f)
        val box = Box(w / 2f - barW / 2f, h - 122f, barW, 110f)
        fantasyPanel(box, 16f, goldRim = true)
        s.image(b.type.sprite, Box(box.x + 12f, box.y + 12f, 84f, 84f), Fit.CONTAIN)
        val stats = GameData.buildingStats(b.type, b.level)
        val nextStats = if (b.level < b.type.maxLevel) GameData.buildingStats(b.type, b.level + 1) else null
        label("${b.type.title}  ·  Lv.${b.level}/${b.type.maxLevel}", box.x + 108f, box.y + 24f, 290f, 18f, KoWPalette.textGold, Weight.BOLD)
        val statLine = buildString {
            append("HP ${stats.maxHp}")
            if (nextStats != null) append(" → ${nextStats.maxHp}")
            if (stats.dps > 0) append("   ·   DPS ${stats.dps}" + (if (nextStats != null) " → ${nextStats.dps}" else ""))
            if (stats.productionPerHour > 0) append("   ·   ${stats.productionPerHour}/h" + (if (nextStats != null) " → ${nextStats.productionPerHour}/h" else ""))
            if (stats.storageCap > 0) append("   ·   Cap ${Economy.formatCompact(stats.storageCap)}")
            if (stats.housing > 0) append("   ·   Housing ${stats.housing}")
        }
        label(statLine, box.x + 108f, box.y + 46f, 360f, 12.5f, KoWPalette.text, Weight.MEDIUM)
        label(b.type.description, box.x + 108f, box.y + 66f, 360f, 11.5f, KoWPalette.textMuted)

        val btnY = box.bottom - 38f
        var bx = box.x + 108f
        if (Economy.producedResource(b) != null && b.storedResource > 0L) {
            fantasyButton(Box(bx, btnY, 96f, 30f), "Collect", "gold", fontSize = 12f) {
                val (next, gained) = Economy.collectFrom(state, b.id, nowMs)
                if (gained > 0L) commit(next, "+${Economy.formatCompact(gained)} collected!", SoundCue.COLLECT)
            }
            bx += 104f
        }
        fantasyButton(Box(bx, btnY, 76f, 30f), "Move", "blue", fontSize = 12f) { startMove(b) }
        bx += 84f
        if (b.type != BuildingType.TOWN_HALL) {
            fantasyButton(Box(bx, btnY, 82f, 30f), "Remove", "red", fontSize = 12f) {
                when (val res = BuildingSystem.removeBuilding(state, b.id)) {
                    is ActionResult.Ok -> { selectedBuildingId = null; commit(res.state, res.message, SoundCue.CLICK) }
                    is ActionResult.Fail -> notify(res.reason, SoundCue.ERROR)
                }
            }
        }

        // Right upgrade/rush action column
        val rightCol = Box(box.right - 228f, box.y + 12f, 214f, 86f)
        if (b.isUpgrading(nowMs)) {
            val rem = b.remainingSeconds(nowMs)
            s.text("Upgrading: ${Economy.formatDuration(rem)}", rightCol.cx, rightCol.y + 10f, 12.5f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)
            val gems = Economy.gemRushCost(rem)
            fantasyButton(Box(rightCol.x, rightCol.y + 26f, 102f, 28f), "$gems Gems", "green", "sprites/res_gem.png", 11.5f) {
                when (val r = BuildingSystem.rushWithGems(state, b.id, nowMs)) {
                    is ActionResult.Ok -> commit(r.state, r.message, SoundCue.UPGRADE)
                    is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                }
            }
            fantasyButton(Box(rightCol.x + 110f, rightCol.y + 26f, 104f, 28f), "1 Token", "violet", "sprites/res_token.png", 11.5f) {
                when (val r = BuildingSystem.rushWithToken(state, b.id, nowMs)) {
                    is ActionResult.Ok -> commit(r.state, r.message, SoundCue.UPGRADE)
                    is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                }
            }
            fantasyButton(Box(rightCol.x, rightCol.y + 58f, 214f, 26f), "Cancel (50% Refund)", "slate", fontSize = 11f) {
                when (val r = BuildingSystem.cancelUpgrade(state, b.id, nowMs)) {
                    is ActionResult.Ok -> commit(r.state, r.message, SoundCue.CLICK)
                    is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                }
            }
        } else if (nextStats != null) {
            val lbl = "Upgrade Lv.${b.level + 1}"
            fantasyButton(Box(rightCol.x, rightCol.y + 8f, 214f, 38f), lbl, "green", nextStats.costResource.icon, 14f) {
                when (val r = BuildingSystem.startUpgrade(state, b.id, nowMs)) {
                    is ActionResult.Ok -> commit(r.state, r.message, SoundCue.UPGRADE)
                    is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                }
            }
            s.text("${Economy.formatCompact(nextStats.cost)} ${nextStats.costResource.title}  ·  ${Economy.formatDuration(nextStats.buildSeconds)}",
                rightCol.cx, rightCol.y + 62f, 11.5f, KoWPalette.text, Weight.MEDIUM, Align.CENTER)
            if (b.type != BuildingType.TOWN_HALL && state.townHallLevel < nextStats.minTownHall) {
                s.text("Requires Town Hall Lv.${nextStats.minTownHall}", rightCol.cx, rightCol.y + 78f, 10.5f, KoWPalette.crimson, Weight.BOLD, Align.CENTER)
            }
        } else {
            badgeChip(Box(rightCol.x + 28f, rightCol.cy - 16f, 158f, 32f), "MAX LEVEL", KoWPalette.goldDark, KoWPalette.textGold, 13f)
        }
        // Close button
        tool(Box(box.right - 30f, box.y - 16f, 32f, 32f), "x", "Close", color = KoWPalette.text, size = 18f) {
            selectedBuildingId = null
        }
    }

    private fun drawBattlePrep(ui: Ui) = with(ui) {
        val e = scoutedEnemy
        val preview = e.buildings
        s.clipped(screen) {
            WorldRenderer.drawTerrain(s, camera, timeSeconds, false)
            for (b in preview.sortedBy { it.gridY + it.type.sizeTiles }) {
                if (b.type.isTrap) continue
                val sz = b.type.sizeTiles * KingdomMap.TILE
                val foot = camera.worldRectToScreen(b.gridX * KingdomMap.TILE, b.gridY * KingdomMap.TILE, sz, sz)
                s.image(b.type.sprite, Box(foot.x - foot.w * 0.1f, foot.y - foot.h * 0.24f, foot.w * 1.2f, foot.h * 1.2f), Fit.CONTAIN)
            }
        }
        s.rect(screen, 0x550C131C.toInt())

        // Enemy Scout Card
        val cardBox = Box(18f, 18f, 340f, 240f)
        fantasyPanel(cardBox, 16f, goldRim = true)
        badgeChip(Box(cardBox.x + 16f, cardBox.y + 14f, 92f, 24f), e.difficulty.label.uppercase(), e.difficulty.color, 0xFF101820.toInt(), 11f)
        s.text("TH Lv.${e.townHallLevel}", cardBox.right - 16f, cardBox.y + 26f, 13f, KoWPalette.textGold, Weight.BOLD, Align.RIGHT)
        label(e.name, cardBox.x + 16f, cardBox.y + 58f, cardBox.w - 32f, 20f, KoWPalette.text, Weight.BOLD)
        label("Commander: ${e.commander}", cardBox.x + 16f, cardBox.y + 80f, cardBox.w - 32f, 13f, KoWPalette.textMuted)
        label(e.strategyNote, cardBox.x + 16f, cardBox.y + 106f, cardBox.w - 32f, 11.5f, KoWPalette.text)
        s.text("AVAILABLE LOOT", cardBox.x + 16f, cardBox.y + 136f, 11f, KoWPalette.textGold, Weight.BOLD)
        resourcePill(Box(cardBox.x + 16f, cardBox.y + 150f, 98f, 34f), ResourceType.GOLD.icon, Economy.formatCompact(e.lootGold), 1f, ResourceType.GOLD.color)
        resourcePill(Box(cardBox.x + 120f, cardBox.y + 150f, 98f, 34f), ResourceType.ELIXIR.icon, Economy.formatCompact(e.lootElixir), 1f, ResourceType.ELIXIR.color)
        resourcePill(Box(cardBox.x + 224f, cardBox.y + 150f, 98f, 34f), ResourceType.DARK_ELIXIR.icon, Economy.formatCompact(e.lootDark), 1f, ResourceType.DARK_ELIXIR.color)
        val power = EnemyAI.evaluateArmyPower(state)
        s.text("Trophies: +${e.trophyValue}   ·   Army Power: $power", cardBox.x + 16f, cardBox.y + 206f, 12.5f, KoWPalette.text, Weight.MEDIUM)
        if (e.id in state.defeatedEnemyIds) {
            badgeChip(Box(cardBox.x + 16f, cardBox.y + 216f, 112f, 18f), "CONQUERED", KoWPalette.emeraldDark, 0xFFB8FFD2.toInt(), 9.5f)
        }

        // Bottom controls
        fantasyButton(Box(18f, h - 72f, 140f, 52f), "Return", "slate", "arrow-left", 15f) { switchScreen(KowScreen.KINGDOM) }
        fantasyButton(Box(w - 324f, h - 72f, 148f, 52f), "Next Base", "blue", "chevron-right", 15f) {
            enemyIndex++
            scoutedEnemy = EnemyAI.pickOpponent(state, enemyIndex)
            host.sound.playSfx(SoundCue.CLICK)
        }
        fantasyButton(Box(w - 164f, h - 76f, 146f, 58f), "ATTACK!", "red", "sprites/res_star.png", 17f) {
            startBattle()
        }
    }

    private fun drawBattle(ui: Ui) = with(ui) {
        val b = activeBattle ?: run { switchScreen(KowScreen.KINGDOM); return }
        s.clipped(screen) { WorldRenderer.drawBattle(s, camera, b, timeSeconds) }

        if (!showBattleSummary) {
            controls.hit(
                screen,
                "Battlefield",
                drag = { _, cur, phase ->
                    if (phase == Drag.MOVE) {
                        val prev = lastDragPoint ?: cur
                        camera.panByScreen(cur.x - prev.x, cur.y - prev.y)
                        lastDragPoint = cur
                    } else lastDragPoint = null
                },
                tap = { pt ->
                    val err = b.deployAt(camera.screenToWorld(pt))
                    if (err != null) notify(err)
                },
            )
        }

        // Top HUD: Timer, Destruction %, Stars, Loot
        val topLeft = Box(12f, 10f, 224f, 56f)
        fantasyPanel(topLeft, 12f)
        label(b.enemy.name, topLeft.x + 12f, topLeft.y + 16f, topLeft.w - 24f, 12.5f, KoWPalette.textGold, Weight.BOLD)
        s.text("${Economy.formatCompact(b.goldLooted)} G  ·  ${Economy.formatCompact(b.elixirLooted)} E  ·  ${b.darkLooted} D",
            topLeft.x + 12f, topLeft.y + 38f, 11.5f, KoWPalette.text, Weight.MEDIUM)

        val topMid = Box(w / 2f - 120f, 10f, 240f, 56f)
        fantasyPanel(topMid, 12f, goldRim = true)
        starStrip(topMid.cx, topMid.y + 18f, b.stars, 22f, 6f)
        val mm = (b.timeRemaining / 60).toInt()
        val ss = (b.timeRemaining % 60).toInt()
        val clock = "%d:%02d".format(mm, ss)
        s.text("${b.destructionPct}%   ·   $clock", topMid.cx, topMid.y + 42f, 13.5f, KoWPalette.text, Weight.BOLD, Align.CENTER)

        if (!showBattleSummary) {
            fantasyButton(Box(w - 134f, 12f, 122f, 44f), "End Battle", "red", "x", 13.5f) {
                b.endBattle()
                finalizeBattleIfEnded()
            }
            // Bottom deployment tray
            val trayH = 84f
            val tray = Box(12f, h - trayH - 10f, w - 24f, trayH)
            fantasyPanel(tray, 14f)
            var dx = tray.x + 10f
            for (troop in TroopType.entries) {
                val count = b.availableTroops[troop] ?: 0
                if (count <= 0) continue
                val cell = Box(dx, tray.y + 8f, 70f, 68f)
                val sel = b.selectedTroop == troop && b.selectedSpell == null
                card(cell, 10f, selected = sel)
                s.spriteFrame(troop.sprite, 0, 0, 4, 4, Box(cell.cx - 22f, cell.y + 2f, 44f, 44f))
                badgeChip(Box(cell.right - 26f, cell.y + 3f, 23f, 16f), "×$count", KoWPalette.goldDark, KoWPalette.textGold, 10f)
                s.text(troop.title.split(" ").first(), cell.cx, cell.bottom - 10f, 9.5f, KoWPalette.text, Weight.BOLD, Align.CENTER)
                controls.hit(cell, troop.title) { b.selectTroop(troop); host.sound.playSfx(SoundCue.CLICK) }
                dx += 76f
            }
            for (spell in SpellType.entries) {
                val count = b.availableSpells[spell] ?: 0
                if (count <= 0) continue
                val cell = Box(dx, tray.y + 8f, 70f, 68f)
                val sel = b.selectedSpell == spell
                card(cell, 10f, selected = sel)
                s.image(spell.sprite, Box(cell.cx - 20f, cell.y + 6f, 40f, 40f), Fit.CONTAIN)
                badgeChip(Box(cell.right - 26f, cell.y + 3f, 23f, 16f), "×$count", KoWPalette.violet, KoWPalette.text, 10f)
                s.text(spell.title.split(" ").first(), cell.cx, cell.bottom - 10f, 9.5f, KoWPalette.text, Weight.BOLD, Align.CENTER)
                controls.hit(cell, spell.title) { b.selectSpell(spell); host.sound.playSfx(SoundCue.CLICK) }
                dx += 76f
            }
            if (b.availableTroops.isEmpty() && b.availableSpells.isEmpty()) {
                s.text("All units deployed — watch the siege unfold!", tray.cx, tray.cy, 15f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)
            }
        }

        // Victory / Defeat modal summary
        if (showBattleSummary) {
            val sum = b.summary ?: return
            s.rect(screen, 0xA8090E16.toInt())
            val area = Box(w / 2f - 250f, h / 2f - 190f, 500f, 380f)
            fantasyPanel(area, 20f, goldRim = true)
            s.text(if (sum.victory) "VICTORY!" else "DEFEAT", area.cx, area.y + 38f, 32f,
                if (sum.victory) KoWPalette.textGold else KoWPalette.crimson, Weight.BOLD, Align.CENTER)
            starStrip(area.cx, area.y + 86f, sum.stars, 42f, 12f)
            s.text("${sum.destructionPct}% Destroyed   ·   ${sum.durationSeconds}s   ·   ${if (sum.trophyDelta >= 0) "+" else ""}${sum.trophyDelta} Trophies",
                area.cx, area.y + 128f, 15f, KoWPalette.text, Weight.BOLD, Align.CENTER)

            val rY = area.y + 158f
            resourcePill(Box(area.x + 28f, rY, 136f, 40f), ResourceType.GOLD.icon, "+${Economy.formatCompact(sum.goldLooted)}", 1f, ResourceType.GOLD.color)
            resourcePill(Box(area.x + 182f, rY, 136f, 40f), ResourceType.ELIXIR.icon, "+${Economy.formatCompact(sum.elixirLooted)}", 1f, ResourceType.ELIXIR.color)
            resourcePill(Box(area.x + 336f, rY, 136f, 40f), ResourceType.DARK_ELIXIR.icon, "+${sum.darkLooted}", 1f, ResourceType.DARK_ELIXIR.color)

            s.text("Troops Deployed: ${sum.troopsDeployed}   ·   Lost: ${sum.troopsLost}   ·   Defenses Destroyed: ${sum.defensesDestroyed}",
                area.cx, area.y + 232f, 12.5f, KoWPalette.textMuted, Weight.MEDIUM, Align.CENTER)
            s.text("Spells Cast: ${sum.spellsCast}   ·   Enemy: ${sum.enemyName}",
                area.cx, area.y + 256f, 12.5f, KoWPalette.textMuted, Weight.MEDIUM, Align.CENTER)

            fantasyButton(Box(area.x + 34f, area.bottom - 72f, 196f, 48f), "Return Home", "blue", "house", 15f) { exitBattle() }
            fantasyButton(Box(area.right - 230f, area.bottom - 72f, 196f, 48f), "Next Battle", "gold", "play", 15f) {
                activeBattle = null; showBattleSummary = false; battleResultApplied = false
                enemyIndex++; switchScreen(KowScreen.BATTLE_PREP)
            }
        }
    }
}
