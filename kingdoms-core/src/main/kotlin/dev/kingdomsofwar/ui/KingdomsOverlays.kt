package dev.kingdomsofwar.ui

import dev.first2d.engine.core.Box
import dev.first2d.engine.render.Align
import dev.first2d.engine.render.Fit
import dev.first2d.engine.render.Weight
import dev.first2d.engine.render.image
import dev.first2d.runtime.Ui
import dev.kingdomsofwar.audio.SoundCue
import dev.kingdomsofwar.data.*
import dev.kingdomsofwar.economy.Economy
import dev.kingdomsofwar.progression.Progression
import dev.kingdomsofwar.sim.*
import kotlin.math.max
import kotlin.math.min

/**
 * Shared modal frame helper + all secondary screens:
 * Shop, Army, Clan, Profile, Settings, Achievements/Missions/Season, Leaderboards, Daily Rewards.
 */
internal fun KingdomsScreen.overlayFrame(ui: Ui, title: String, width: Float = 940f, height: Float = 540f): Box = with(ui) {
    val area = screen.centered(min(w - 30f, width), min(h - 24f, height))
    fantasyPanel(area, 18f, goldRim = true)
    s.text(title, area.x + 24f, area.y + 30f, 22f, KoWPalette.textGold, Weight.BOLD)
    fantasyButton(Box(area.right - 92f, area.y + 12f, 76f, 34f), "Close", "red", "x", 13f) {
        switchScreen(KowScreen.KINGDOM)
    }
    s.line(area.x + 14f, area.y + 56f, area.right - 14f, area.y + 56f, KoWPalette.border, 1.2f)
    return area
}

internal fun KingdomsScreen.drawShopOverlay(ui: Ui) = with(ui) {
    val area = overlayFrame(ui, "BUILDING SHOP", 960f, 540f)
    // Category tabs
    var tx = area.x + 20f
    for (cat in BuildingCategory.entries) {
        val active = shopCategory == cat
        fantasyButton(Box(tx, area.y + 66f, 134f, 36f), cat.title, if (active) "gold" else "slate", fontSize = 13f) {
            shopCategory = cat; listScroll.reset(); host.sound.playSfx(SoundCue.CLICK)
        }
        tx += 142f
    }
    val now = host.nowMs()
    s.text("Builders Free: ${state.freeBuilders(now)}/${state.builderCount}   ·   Town Hall Lv.${state.townHallLevel}",
        area.right - 22f, area.y + 84f, 12.5f, KoWPalette.textGold, Weight.BOLD, Align.RIGHT)

    val items = BuildingType.entries.filter { it.category == shopCategory }
    val body = Box(area.x + 18f, area.y + 114f, area.w - 36f, area.h - 130f)
    val cols = 4
    val gap = 12f
    val cw = (body.w - gap * (cols - 1)) / cols
    val ch = 186f
    val rows = (items.size + cols - 1) / cols
    scrollable(body, listScroll, rows * (ch + gap)) { top ->
        items.forEachIndexed { idx, type ->
            val x = body.x + (idx % cols) * (cw + gap)
            val y = top + (idx / cols) * (ch + gap)
            val c = Box(x, y, cw, ch)
            card(c, 12f)
            val owned = state.buildings.count { it.type == type }
            val maxCnt = GameData.buildingMaxCount(type, state.townHallLevel)
            val st = GameData.buildingStats(type, 1)
            val canBuild = owned < maxCnt && state.townHallLevel >= st.minTownHall
            s.image(type.sprite, Box(c.cx - 42f, c.y + 8f, 84f, 76f), Fit.CONTAIN, opacity = if (canBuild) 1f else 0.5f)
            badgeChip(Box(c.right - 56f, c.y + 8f, 48f, 18f), "$owned/$maxCnt", KoWPalette.bgDark, KoWPalette.textGold, 10f)
            label(type.title, c.x + 10f, c.y + 96f, cw - 20f, 13.5f, KoWPalette.text, Weight.BOLD)
            label("${type.sizeTiles}×${type.sizeTiles}  ·  HP ${st.maxHp}", c.x + 10f, c.y + 114f, cw - 20f, 10.5f, KoWPalette.textMuted)
            val btnLbl = if (maxCnt == 0 || state.townHallLevel < st.minTownHall) "TH Lv.${st.minTownHall}"
                else if (owned >= maxCnt) "MAX"
                else Economy.formatCompact(st.cost)
            fantasyButton(Box(c.x + 10f, c.bottom - 42f, cw - 20f, 34f), btnLbl,
                if (canBuild) "green" else "slate", if (canBuild) st.costResource.icon else null, 13f, enabled = canBuild) {
                startPlacement(type)
            }
        }
    }
}

internal fun KingdomsScreen.drawArmyOverlay(ui: Ui) = with(ui) {
    val area = overlayFrame(ui, "ARMY MANAGEMENT", 960f, 540f)
    val tabs = listOf("Troops", "Spells", "Research Lab", "Queue (${state.trainingQueue.size})")
    var tx = area.x + 20f
    tabs.forEachIndexed { idx, label ->
        fantasyButton(Box(tx, area.y + 66f, 146f, 36f), label, if (armyTab == idx) "gold" else "slate", fontSize = 13f) {
            armyTab = idx; listScroll.reset(); host.sound.playSfx(SoundCue.CLICK)
        }
        tx += 154f
    }
    val cap = Economy.armyCapacity(state)
    val used = Economy.currentArmyHousing(state)
    s.text("Housing $used/$cap   ·   Spells ${Economy.currentSpellCount(state)}/${Economy.spellCapacity(state)}",
        area.right - 22f, area.y + 84f, 12.5f, KoWPalette.textGold, Weight.BOLD, Align.RIGHT)

    val body = Box(area.x + 18f, area.y + 114f, area.w - 36f, area.h - 130f)
    val now = host.nowMs()
    when (armyTab) {
        0 -> { // Troops (10 unique cards)
            val cols = 5; val gap = 10f; val cw = (body.w - gap * (cols - 1)) / cols; val ch = 192f
            scrollable(body, listScroll, 2 * (ch + gap)) { top ->
                TroopType.entries.forEachIndexed { i, troop ->
                    val c = Box(body.x + (i % cols) * (cw + gap), top + (i / cols) * (ch + gap), cw, ch)
                    val unlocked = ArmySystem.isTroopUnlocked(state, troop)
                    val lv = state.clampTroopLevel(troop)
                    val st = GameData.troopStats(troop, lv)
                    val owned = state.army[troop] ?: 0
                    card(c, 12f)
                    s.spriteFrame(troop.sprite, 0, 0, 4, 4, Box(c.cx - 34f, c.y + 8f, 68f, 68f), opacity = if (unlocked) 1f else 0.4f)
                    badgeChip(Box(c.x + 8f, c.y + 8f, 34f, 17f), "L$lv", KoWPalette.sapphireDark, KoWPalette.text, 10f)
                    if (owned > 0) badgeChip(Box(c.right - 42f, c.y + 8f, 34f, 17f), "×$owned", KoWPalette.goldDark, KoWPalette.textGold, 10f)
                    label(troop.title, c.x + 8f, c.y + 86f, cw - 16f, 12f, KoWPalette.text, Weight.BOLD)
                    label("HP ${st.hp} · DPS ${st.dps} · ${troop.housing}sp", c.x + 8f, c.y + 104f, cw - 16f, 9.8f, KoWPalette.textMuted)
                    label(troop.preference.label, c.x + 8f, c.y + 120f, cw - 16f, 9.5f, KoWPalette.textGold)
                    if (unlocked) {
                        fantasyButton(Box(c.x + 8f, c.bottom - 58f, cw - 16f, 26f), "+1 (${st.trainCost})", "green", troop.costResource.icon, 11f) {
                            when (val r = ArmySystem.trainTroop(state, troop, 1, now)) {
                                is ActionResult.Ok -> commit(r.state, r.message, SoundCue.CLICK)
                                is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                            }
                        }
                        fantasyButton(Box(c.x + 8f, c.bottom - 28f, cw - 16f, 22f), "+5 Squad", "blue", fontSize = 10.5f) {
                            when (val r = ArmySystem.trainTroop(state, troop, 5, now)) {
                                is ActionResult.Ok -> commit(r.state, r.message, SoundCue.CLICK)
                                is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                            }
                        }
                    } else {
                        badgeChip(Box(c.x + 8f, c.bottom - 42f, cw - 16f, 28f), "${troop.unlockBarracks.title.take(10)} L${troop.unlockLevel}", KoWPalette.bgDark, KoWPalette.textMuted, 9.5f)
                    }
                }
            }
        }
        1 -> { // Spells
            val cols = 4; val gap = 12f; val cw = (body.w - gap * (cols - 1)) / cols
            SpellType.entries.forEachIndexed { i, sp ->
                val c = Box(body.x + i * (cw + gap), body.y + 12f, cw, 280f)
                card(c, 14f)
                s.image(sp.sprite, Box(c.cx - 40f, c.y + 18f, 80f, 80f), Fit.CONTAIN)
                val owned = state.spells[sp] ?: 0
                badgeChip(Box(c.right - 46f, c.y + 10f, 36f, 20f), "×$owned", KoWPalette.violet, KoWPalette.text, 11f)
                s.text(sp.title, c.cx, c.y + 118f, 16f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)
                label(sp.description, c.x + 12f, c.y + 150f, cw - 24f, 11.5f, KoWPalette.textMuted)
                s.text("Radius: ${sp.radiusTiles} tiles  ·  ${sp.duration}s", c.cx, c.y + 190f, 11.5f, KoWPalette.text, Weight.MEDIUM, Align.CENTER)
                fantasyButton(Box(c.x + 14f, c.bottom - 52f, cw - 28f, 38f), "Brew (${sp.baseCost})", "violet", sp.costResource.icon, 13f) {
                    when (val r = ArmySystem.brewSpell(state, sp)) {
                        is ActionResult.Ok -> commit(r.state, r.message, SoundCue.MAGIC)
                        is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                    }
                }
            }
        }
        2 -> { // Research Lab
            if (state.labLevel <= 0) {
                s.text("Build a Research Laboratory (Town Hall Lv.2+) to upgrade troops!", body.cx, body.cy, 16f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)
            } else {
                val cols = 5; val gap = 10f; val cw = (body.w - gap * (cols - 1)) / cols; val ch = 186f
                scrollable(body, listScroll, 2 * (ch + gap)) { top ->
                    TroopType.entries.forEachIndexed { i, troop ->
                        val c = Box(body.x + (i % cols) * (cw + gap), top + (i / cols) * (ch + gap), cw, ch)
                        val lv = state.clampTroopLevel(troop)
                        val cur = GameData.troopStats(troop, lv)
                        val nxt = if (lv < 10) GameData.troopStats(troop, lv + 1) else null
                        card(c, 12f)
                        s.spriteFrame(troop.sprite, 0, 0, 4, 4, Box(c.cx - 32f, c.y + 8f, 64f, 64f))
                        label("${troop.title} L$lv", c.x + 8f, c.y + 84f, cw - 16f, 12f, KoWPalette.textGold, Weight.BOLD)
                        if (nxt != null) {
                            label("HP ${cur.hp}→${nxt.hp}", c.x + 8f, c.y + 104f, cw - 16f, 10.5f, KoWPalette.text)
                            label("DPS ${cur.dps}→${nxt.dps}", c.x + 8f, c.y + 120f, cw - 16f, 10.5f, KoWPalette.text)
                            val ok = state.labLevel >= nxt.minLabLevel
                            fantasyButton(Box(c.x + 8f, c.bottom - 40f, cw - 16f, 30f),
                                if (ok) Economy.formatCompact(nxt.upgradeCost) else "Lab L${nxt.minLabLevel}",
                                if (ok) "blue" else "slate", if (ok) nxt.upgradeResource.icon else null, 11.5f, enabled = ok) {
                                when (val r = ArmySystem.upgradeTroop(state, troop)) {
                                    is ActionResult.Ok -> commit(r.state, r.message, SoundCue.UPGRADE)
                                    is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                                }
                            }
                        } else {
                            badgeChip(Box(c.x + 18f, c.bottom - 40f, cw - 36f, 26f), "MAX LV.10", KoWPalette.goldDark, KoWPalette.textGold, 11f)
                        }
                    }
                }
            }
        }
        else -> { // Queue
            if (state.trainingQueue.isEmpty()) {
                s.text("Training queue is empty. Queue troops in the Troops tab!", body.cx, body.cy, 15f, KoWPalette.textMuted, Weight.MEDIUM, Align.CENTER)
            } else {
                val remSec = ((state.trainingQueue.maxOf { it.finishAtMs } - now).coerceAtLeast(0L) / 1000L).toInt()
                val gemFinish = Economy.gemRushCost(remSec).coerceAtLeast(2L)
                fantasyButton(Box(body.right - 210f, body.y + 4f, 204f, 36f), "Finish All ($gemFinish Gems)", "gold", "sprites/res_gem.png", 12.5f) {
                    when (val r = ArmySystem.finishQueueNow(state, now)) {
                        is ActionResult.Ok -> commit(r.state, r.message, SoundCue.COLLECT)
                        is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                    }
                }
                val listArea = body.copy(y = body.y + 48f, h = body.h - 48f)
                scrollable(listArea, listScroll, state.trainingQueue.size * 64f) { top ->
                    state.trainingQueue.forEachIndexed { idx, o ->
                        val row = Box(listArea.x, top + idx * 62f, listArea.w, 54f)
                        card(row, 10f)
                        s.spriteFrame(o.troop.sprite, 0, 0, 4, 4, Box(row.x + 8f, row.y + 5f, 44f, 44f))
                        val rem = max(0, ((o.finishAtMs - now) / 1000L).toInt())
                        s.text("${o.count}× ${o.troop.title}", row.x + 62f, row.cy - 8f, 14f, KoWPalette.text, Weight.BOLD)
                        s.text("Ready in ${Economy.formatDuration(rem)}", row.x + 62f, row.cy + 10f, 11.5f, KoWPalette.textGold)
                        fantasyButton(Box(row.right - 96f, row.cy - 15f, 84f, 30f), "Cancel", "red", fontSize = 12f) {
                            when (val r = ArmySystem.cancelOrder(state, o.id)) {
                                is ActionResult.Ok -> commit(r.state, r.message, SoundCue.CLICK)
                                is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun KingdomsScreen.drawClanOverlay(ui: Ui) = with(ui) {
    val area = overlayFrame(ui, "CLAN HALL", 940f, 540f)
    val badgeW = s.textWidth(host.multiplayer.statusBadge, 11f, Weight.BOLD) + 22f
    badgeChip(Box(area.right - badgeW - 108f, area.y + 17f, badgeW, 24f), host.multiplayer.statusBadge,
        if (host.multiplayer.isOnline) KoWPalette.emeraldDark else 0xD9594112.toInt(),
        if (host.multiplayer.isOnline) 0xFFB8FFD2.toInt() else KoWPalette.textGold)

    val tabs = listOf("Browse / Create", "Members", "Clan Chat", "Donations", "Clan War")
    var tx = area.x + 20f
    tabs.forEachIndexed { i, title ->
        fantasyButton(Box(tx, area.y + 66f, 142f, 36f), title, if (clanTab == i) "gold" else "slate", fontSize = 12.5f) {
            clanTab = i; listScroll.reset(); host.sound.playSfx(SoundCue.CLICK)
        }
        tx += 150f
    }
    val body = Box(area.x + 18f, area.y + 114f, area.w - 36f, area.h - 130f)
    val clans = host.multiplayer.loadClans()
    if (activeClan == null && state.clanId != null) {
        activeClan = clans.firstOrNull { it.id == state.clanId }
    }

    when (clanTab) {
        0 -> {
            fantasyButton(Box(body.x, body.y, 196f, 38f), "Create New Clan", "green", "plus", 13.5f) {
                host.promptText("Clan Name", "Golden Keep") { name ->
                    host.multiplayer.createClan(state, name, "Friendly strategy guild.").fold({ clan ->
                        activeClan = clan
                        commit(state.copy(clanId = clan.id, clanName = clan.name, clanRole = "Leader"), "Created ${clan.name}!", SoundCue.UPGRADE)
                    }, { notify(it.message ?: "Could not create clan", SoundCue.ERROR) })
                }
            }
            if (activeClan != null) {
                fantasyButton(Box(body.right - 150f, body.y, 146f, 38f), "Leave Clan", "red", fontSize = 13f) {
                    host.multiplayer.leaveClan(state)
                    activeClan = null
                    commit(state.copy(clanId = null, clanName = null, clanRole = null), "Left clan.", SoundCue.CLICK)
                }
            }
            val listArea = body.copy(y = body.y + 48f, h = body.h - 48f)
            scrollable(listArea, listScroll, clans.size * 76f) { top ->
                clans.forEachIndexed { idx, c ->
                    val row = Box(listArea.x, top + idx * 74f, listArea.w, 66f)
                    card(row, 12f, selected = c.id == activeClan?.id)
                    label("${c.name}  ${c.tag}", row.x + 16f, row.y + 22f, 440f, 15f, KoWPalette.textGold, Weight.BOLD)
                    label("${c.description}   ·   ${c.members.size} members   ·   ${c.trophies} Trophies", row.x + 16f, row.y + 44f, 600f, 12f, KoWPalette.textMuted)
                    val joined = c.id == activeClan?.id
                    fantasyButton(Box(row.right - 122f, row.cy - 18f, 108f, 36f),
                        if (joined) "Joined" else "Join Clan", if (joined) "slate" else "green", fontSize = 13f, enabled = !joined) {
                        host.multiplayer.joinClan(state, c.id).fold({ updated ->
                            activeClan = updated
                            commit(state.copy(clanId = updated.id, clanName = updated.name, clanRole = "Member"), "Joined ${updated.name}!", SoundCue.COLLECT)
                        }, { notify(it.message ?: "Failed to join", SoundCue.ERROR) })
                    }
                }
            }
        }
        1 -> {
            val clan = activeClan
            if (clan == null) {
                s.text("Join or create a clan to view members.", body.cx, body.cy, 15f, KoWPalette.textMuted, Weight.MEDIUM, Align.CENTER)
            } else {
                scrollable(body, listScroll, clan.members.size * 58f) { top ->
                    clan.members.sortedByDescending { it.trophies }.forEachIndexed { i, m ->
                        val row = Box(body.x, top + i * 56f, body.w, 48f)
                        card(row, 10f, selected = m.playerId == state.playerId)
                        s.text("#${i + 1}  ${m.name}  (${m.role})", row.x + 16f, row.cy, 14f, KoWPalette.text, Weight.BOLD)
                        s.text("TH ${m.townHall}   ·   Donations ${m.donations}   ·   ${m.trophies} Trophies", row.right - 18f, row.cy, 12.5f, KoWPalette.textGold, Weight.BOLD, Align.RIGHT)
                    }
                }
            }
        }
        2 -> {
            val clan = activeClan
            if (clan == null) {
                s.text("Join a clan to chat with allies!", body.cx, body.cy, 15f, KoWPalette.textMuted, Weight.MEDIUM, Align.CENTER)
            } else {
                val msgs = host.multiplayer.chatMessages(clan.id)
                val listArea = body.copy(h = body.h - 52f)
                scrollable(listArea, listScroll, max(listArea.h, msgs.size * 50f)) { top ->
                    msgs.forEachIndexed { i, m ->
                        val row = Box(listArea.x, top + i * 48f, listArea.w, 42f)
                        card(row, 8f)
                        s.text("${m.senderName}: ", row.x + 14f, row.cy, 12.5f,
                            if (m.isSystem) KoWPalette.textGold else 0xFF75D6FF.toInt(), Weight.BOLD)
                        val offset = s.textWidth("${m.senderName}: ", 12.5f, Weight.BOLD)
                        label(m.text, row.x + 16f + offset, row.cy, row.w - offset - 28f, 12.5f, KoWPalette.text)
                    }
                }
                fantasyButton(Box(body.right - 168f, body.bottom - 42f, 164f, 38f), "Send Message", "blue", "plus", 13f) {
                    host.promptText("Clan Chat", "") { msg ->
                        host.multiplayer.sendMessage(state, clan.id, msg).fold({
                            commit(state.copy(stats = state.stats.copy(clanMessagesSent = state.stats.clanMessagesSent + 1)), "Message posted!", SoundCue.CLICK)
                        }, { notify(it.message ?: "Message failed", SoundCue.ERROR) })
                    }
                }
            }
        }
        3 -> {
            val clan = activeClan
            if (clan == null) {
                s.text("Join a clan to request and donate troops.", body.cx, body.cy, 15f, KoWPalette.textMuted, Weight.MEDIUM, Align.CENTER)
            } else {
                fantasyButton(Box(body.x, body.y, 200f, 38f), "Request Reinforcements", "green", "plus", 13f) {
                    host.multiplayer.requestTroops(state, clan.id, TroopType.GIANT).fold({
                        notify("Reinforcement request posted!", SoundCue.CLICK)
                    }, { notify(it.message ?: "Request failed", SoundCue.ERROR) })
                }
                val reqs = host.multiplayer.donations(clan.id)
                val listArea = body.copy(y = body.y + 48f, h = body.h - 48f)
                scrollable(listArea, listScroll, reqs.size * 66f) { top ->
                    reqs.forEachIndexed { i, rq ->
                        val row = Box(listArea.x, top + i * 64f, listArea.w, 56f)
                        card(row, 10f)
                        s.text("${rq.requesterName} asks for ${rq.troopHint.title} (${rq.received}/${rq.capacity})", row.x + 16f, row.cy, 14f, KoWPalette.text, Weight.BOLD)
                        fantasyButton(Box(row.right - 122f, row.cy - 16f, 110f, 32f), "Donate", "gold", fontSize = 12.5f, enabled = rq.received < rq.capacity) {
                            host.multiplayer.donateTroop(state, clan.id, rq.id).fold({
                                commit(Progression.addXp(state.copy(stats = state.stats.copy(donationsSent = state.stats.donationsSent + 1)), 12),
                                    "Donated 1 troop! (+12 XP)", SoundCue.COLLECT)
                            }, { notify(it.message ?: "Cannot donate", SoundCue.ERROR) })
                        }
                    }
                }
            }
        }
        else -> {
            val clan = activeClan
            if (clan == null) {
                s.text("Join a clan to enter Clan Wars.", body.cx, body.cy, 15f, KoWPalette.textMuted, Weight.MEDIUM, Align.CENTER)
            } else {
                val war = host.multiplayer.warStatus(clan.id)
                val panel = Box(body.cx - 260f, body.y + 30f, 520f, 250f)
                fantasyPanel(panel, 16f, goldRim = true)
                s.text("CLAN WAR", panel.cx, panel.y + 36f, 24f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)
                s.text(war.phaseLabel, panel.cx, panel.y + 66f, 13.5f, KoWPalette.textMuted, Weight.MEDIUM, Align.CENTER)
                if (war.active) {
                    s.text("${clan.name}   ${war.ourStars} ★  vs  ${war.enemyStars} ★   ${war.enemyClanName}",
                        panel.cx, panel.y + 122f, 16f, KoWPalette.text, Weight.BOLD, Align.CENTER)
                    fantasyButton(Box(panel.cx - 110f, panel.bottom - 68f, 220f, 44f), "Scout War Target", "red", "sprites/res_star.png", 14f) {
                        switchScreen(KowScreen.BATTLE_PREP)
                    }
                } else {
                    s.text("Rally your allies and declare war!", panel.cx, panel.y + 126f, 15f, KoWPalette.text, Weight.MEDIUM, Align.CENTER)
                    fantasyButton(Box(panel.cx - 110f, panel.bottom - 68f, 220f, 44f), "Start Clan War", "gold", "play", 15f) {
                        host.multiplayer.startWar(clan.id).fold({
                            notify("War started vs ${it.enemyClanName}!", SoundCue.UPGRADE)
                        }, { notify(it.message ?: "Failed", SoundCue.ERROR) })
                    }
                }
            }
        }
    }
}

internal fun KingdomsScreen.drawProfileOverlay(ui: Ui) = with(ui) {
    val area = overlayFrame(ui, "PLAYER PROFILE", 900f, 510f)
    val left = Box(area.x + 24f, area.y + 74f, 300f, area.h - 98f)
    card(left, 14f)
    s.image("icons/kow_logo.png", Box(left.cx - 46f, left.y + 16f, 92f, 92f), Fit.CONTAIN)
    s.text(state.playerName, left.cx, left.y + 128f, 22f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)
    s.text(state.kingdomName, left.cx, left.y + 154f, 13f, KoWPalette.textMuted, Weight.MEDIUM, Align.CENTER)
    s.text("Level ${state.level}  ·  ${state.xp}/${GameData.xpForLevel(state.level)} XP", left.cx, left.y + 184f, 12.5f, KoWPalette.text, Weight.BOLD, Align.CENTER)
    progressBar(Box(left.x + 24f, left.y + 200f, left.w - 48f, 12f), state.xp.toFloat() / GameData.xpForLevel(state.level), KoWPalette.emerald)
    label("ID: ${state.playerId.take(18)}…", left.x + 22f, left.y + 236f, left.w - 44f, 11f, KoWPalette.textMuted)

    fantasyButton(Box(left.x + 20f, left.y + 258f, left.w - 40f, 34f), "Edit Name", "blue", fontSize = 12.5f) {
        host.promptText("Commander Name", state.playerName) { name ->
            val clean = name.trim().take(24)
            if (clean.length >= 2) commit(state.copy(playerName = clean, kingdomName = "$clean's Realm"), "Name updated!", SoundCue.CLICK)
        }
    }
    fantasyButton(Box(left.x + 20f, left.y + 300f, left.w - 40f, 34f), "Copy Player ID", "slate", "copy", 12.5f) {
        host.copyToClipboard("Player ID", state.playerId)
        notify("Player ID copied!", SoundCue.CLICK)
    }
    fantasyButton(Box(left.x + 20f, left.y + 342f, left.w - 40f, 34f),
        if (host.multiplayer.isOnline) "Sync Cloud Save" else "Local Save (${host.multiplayer.statusBadge})",
        if (host.multiplayer.isOnline) "green" else "slate", "save", 11f) {
        flushSave()
        host.multiplayer.syncCloudSave(state).fold(
            { msg -> notify(msg, SoundCue.COLLECT) },
            { err -> notify(err.message ?: "Saved locally", SoundCue.CLICK) },
        )
    }

    val right = Box(left.right + 20f, area.y + 74f, area.right - left.right - 44f, area.h - 98f)
    val metrics = listOf(
        "Town Hall" to "Lv.${state.townHallLevel}",
        "Trophies" to "${state.trophies} (Peak ${state.stats.maxTrophies})",
        "Battles Won" to "${state.stats.battlesWon}",
        "Battles Lost" to "${state.stats.battlesLost}",
        "Total Stars" to "${state.stats.totalStars} ★",
        "Upgrades Done" to "${state.stats.buildingsUpgraded}",
        "Troops Trained" to "${state.stats.troopsTrained}",
        "Gold Looted" to Economy.formatCompact(state.stats.goldLooted),
        "Elixir Looted" to Economy.formatCompact(state.stats.elixirLooted),
        "Defenses Razed" to "${state.stats.defensesDestroyed}",
        "Spells Cast" to "${state.stats.spellsCast}",
        "Clan" to (state.clanName ?: "None"),
    )
    val cols = 2; val cw = (right.w - 12f) / cols; val ch = 58f
    metrics.forEachIndexed { idx, (k, v) ->
        val box = Box(right.x + (idx % cols) * (cw + 12f), right.y + (idx / cols) * (ch + 10f), cw, ch)
        card(box, 10f)
        s.text(k, box.x + 14f, box.y + 20f, 11.5f, KoWPalette.textMuted, Weight.MEDIUM)
        label(v, box.x + 14f, box.y + 40f, cw - 28f, 15f, KoWPalette.textGold, Weight.BOLD)
    }
}

internal fun KingdomsScreen.drawSettingsOverlay(ui: Ui) = with(ui) {
    val area = overlayFrame(ui, "SETTINGS", 760f, 500f)
    val st = state.settings
    val padX = area.x + 28f
    val rowW = area.w - 56f

    sliderRow(Box(padX, area.y + 82f, rowW, 42f), "Music Volume", st.musicVolume, st.musicMuted,
        onChange = { v -> commit(state.copy(settings = st.copy(musicVolume = v, musicMuted = false))) },
        onToggleMute = { commit(state.copy(settings = st.copy(musicMuted = !st.musicMuted))) })
    sliderRow(Box(padX, area.y + 138f, rowW, 42f), "SFX Volume", st.sfxVolume, st.sfxMuted,
        onChange = { v -> commit(state.copy(settings = st.copy(sfxVolume = v, sfxMuted = false))) },
        onToggleMute = { commit(state.copy(settings = st.copy(sfxMuted = !st.sfxMuted))) })

    // Toggle switches
    fun toggleRow(y: Float, title: String, active: Boolean, onTap: () -> Unit) {
        s.text(title, padX, y + 20f, 15f, KoWPalette.text, Weight.MEDIUM)
        fantasyButton(Box(area.right - 148f, y + 3f, 120f, 34f), if (active) "ENABLED" else "DISABLED",
            if (active) "green" else "slate", fontSize = 12f, onTap = onTap)
    }
    toggleRow(area.y + 204f, "Show Building Placement Grid", st.showGrid) {
        commit(state.copy(settings = st.copy(showGrid = !st.showGrid)), cue = SoundCue.CLICK)
    }
    toggleRow(area.y + 254f, "High-Detail Battle Particles", st.highParticles) {
        commit(state.copy(settings = st.copy(highParticles = !st.highParticles)), cue = SoundCue.CLICK)
    }
    toggleRow(area.y + 304f, "Game Notifications & Toasts", st.notifications) {
        commit(state.copy(settings = st.copy(notifications = !st.notifications)), cue = SoundCue.CLICK)
    }

    card(Box(padX, area.y + 362f, rowW, 56f), 10f)
    s.text("Multiplayer Mode: ${host.multiplayer.statusBadge}", padX + 16f, area.y + 382f, 13.5f, KoWPalette.textGold, Weight.BOLD)
    label("Saves are stored automatically with SHA-256 integrity checks. Configure Supabase for online sync.",
        padX + 16f, area.y + 402f, rowW - 32f, 11f, KoWPalette.textMuted)

    if (!showResetConfirm) {
        fantasyButton(Box(padX, area.bottom - 62f, 200f, 42f), "Reset Kingdom", "red", "trash-2", 13.5f) {
            showResetConfirm = true
        }
        fantasyButton(Box(area.right - 228f, area.bottom - 62f, 200f, 42f), "Save & Close", "gold", "save", 14f) {
            flushSave()
            notify("Progress saved!", SoundCue.COLLECT)
            switchScreen(KowScreen.KINGDOM)
        }
    } else {
        s.text("Reset ALL progress permanently?", padX, area.bottom - 41f, 14f, KoWPalette.crimson, Weight.BOLD)
        fantasyButton(Box(area.right - 248f, area.bottom - 62f, 110f, 42f), "Cancel", "slate", fontSize = 13f) { showResetConfirm = false }
        fantasyButton(Box(area.right - 128f, area.bottom - 62f, 100f, 42f), "Confirm", "red", fontSize = 13f) {
            val fresh = host.resetKingdom()
            activeClan = null
            showResetConfirm = false
            commit(fresh, "Started a fresh kingdom!", SoundCue.UPGRADE)
            switchScreen(KowScreen.KINGDOM)
        }
    }
}

internal fun KingdomsScreen.drawQuestsOverlay(ui: Ui) = with(ui) {
    val area = overlayFrame(ui, "QUESTS, ACHIEVEMENTS & EVENTS", 940f, 540f)
    val tabs = listOf("Daily Missions", "Achievements", "Event: ${GameData.SEASON_TITLE}")
    var tx = area.x + 20f
    tabs.forEachIndexed { idx, label ->
        val tw = if (idx == 2) 226f else 156f
        fantasyButton(Box(tx, area.y + 66f, tw, 36f), label, if (questsTab == idx) "gold" else "slate", fontSize = 13f) {
            questsTab = idx; listScroll.reset(); host.sound.playSfx(SoundCue.CLICK)
        }
        tx += tw + 10f
    }
    val body = Box(area.x + 18f, area.y + 114f, area.w - 36f, area.h - 130f)
    val now = host.nowMs()
    when (questsTab) {
        0 -> {
            val synced = Progression.ensureMissionDay(state, now)
            scrollable(body, listScroll, GameData.dailyMissions.size * 72f) { top ->
                GameData.dailyMissions.forEachIndexed { i, m ->
                    val row = Box(body.x, top + i * 70f, body.w, 62f)
                    card(row, 10f)
                    val prog = synced.missionProgress[m.id] ?: 0
                    val claimed = m.id in synced.claimedMissions
                    val ready = prog >= m.target && !claimed
                    label(m.title, row.x + 16f, row.y + 18f, 360f, 14.5f, KoWPalette.textGold, Weight.BOLD)
                    label("${m.description}  (+${m.rewardGold}G / +${m.rewardElixir}E / +${m.rewardGems} Gems)", row.x + 16f, row.y + 38f, 540f, 11.5f, KoWPalette.textMuted)
                    progressBar(Box(row.right - 270f, row.cy - 6f, 140f, 12f), prog.toFloat() / m.target, KoWPalette.emerald)
                    s.text("${min(prog, m.target)}/${m.target}", row.right - 200f, row.cy + 16f, 10.5f, KoWPalette.text, align = Align.CENTER)
                    fantasyButton(Box(row.right - 118f, row.cy - 17f, 104f, 34f),
                        if (claimed) "Done" else if (ready) "Claim!" else "Active",
                        if (ready) "gold" else "slate", fontSize = 12.5f, enabled = ready) {
                        when (val r = Progression.claimMission(state, m.id, now)) {
                            is ActionResult.Ok -> commit(r.state, r.message, SoundCue.STAR)
                            is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                        }
                    }
                }
            }
        }
        1 -> {
            scrollable(body, listScroll, GameData.achievements.size * 70f) { top ->
                GameData.achievements.forEachIndexed { i, ach ->
                    val row = Box(body.x, top + i * 68f, body.w, 60f)
                    card(row, 10f)
                    val prog = Progression.achievementProgress(state, ach)
                    val claimed = ach.id in state.claimedAchievements
                    val ready = prog >= ach.target && !claimed
                    label(ach.title, row.x + 16f, row.y + 18f, 380f, 14f, KoWPalette.textGold, Weight.BOLD)
                    label("${ach.description}   ·   Reward: ${ach.rewardAmount} ${ach.rewardResource.title}", row.x + 16f, row.y + 38f, 540f, 11.5f, KoWPalette.textMuted)
                    progressBar(Box(row.right - 266f, row.cy - 6f, 136f, 12f), prog.toFloat() / ach.target, KoWPalette.gold)
                    fantasyButton(Box(row.right - 118f, row.cy - 16f, 104f, 32f),
                        if (claimed) "Claimed" else if (ready) "Claim!" else "${min(prog, ach.target)}/${ach.target}",
                        if (ready) "gold" else "slate", fontSize = 12f, enabled = ready) {
                        when (val r = Progression.claimAchievement(state, ach.id)) {
                            is ActionResult.Ok -> commit(r.state, r.message, SoundCue.STAR)
                            is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                        }
                    }
                }
            }
        }
        else -> {
            s.text("Season Points: ${state.seasonPoints} / 850   ·   Earn points from Battles, Upgrades & Missions!",
                body.cx, body.y + 18f, 14f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)
            val listArea = body.copy(y = body.y + 40f, h = body.h - 40f)
            scrollable(listArea, listScroll, GameData.seasonalTrack.size * 68f) { top ->
                GameData.seasonalTrack.forEachIndexed { i, ms ->
                    val row = Box(listArea.x, top + i * 66f, listArea.w, 58f)
                    card(row, 10f, selected = state.seasonPoints >= ms.pointsNeeded)
                    s.image(ms.resource.icon, Box(row.x + 14f, row.cy - 18f, 36f, 36f), Fit.CONTAIN)
                    s.text("Tier ${ms.step}: ${ms.title}   (+${Economy.formatCompact(ms.amount)} ${ms.resource.title})",
                        row.x + 62f, row.cy - 6f, 14f, KoWPalette.text, Weight.BOLD)
                    s.text("Requires ${ms.pointsNeeded} Season Points", row.x + 62f, row.cy + 12f, 11f, KoWPalette.textMuted)
                    val claimed = ms.step in state.claimedSeasonSteps
                    val ready = state.seasonPoints >= ms.pointsNeeded && !claimed
                    fantasyButton(Box(row.right - 122f, row.cy - 16f, 108f, 32f),
                        if (claimed) "Claimed" else if (ready) "Claim!" else "${ms.pointsNeeded} pts",
                        if (ready) "gold" else "slate", fontSize = 12f, enabled = ready) {
                        when (val r = Progression.claimSeasonMilestone(state, ms.step)) {
                            is ActionResult.Ok -> commit(r.state, r.message, SoundCue.STAR)
                            is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
                        }
                    }
                }
            }
        }
    }
}

internal fun KingdomsScreen.drawLeaderboardsOverlay(ui: Ui) = with(ui) {
    val area = overlayFrame(ui, "LEADERBOARDS", 860f, 520f)
    val badgeW = s.textWidth(host.multiplayer.statusBadge, 11f, Weight.BOLD) + 22f
    badgeChip(Box(area.right - badgeW - 108f, area.y + 17f, badgeW, 24f), host.multiplayer.statusBadge,
        if (host.multiplayer.isOnline) KoWPalette.emeraldDark else 0xD9594112.toInt(),
        if (host.multiplayer.isOnline) 0xFFB8FFD2.toInt() else KoWPalette.textGold)
    fantasyButton(Box(area.x + 20f, area.y + 66f, 160f, 36f), "Top Players", if (rankTab == 0) "gold" else "slate", fontSize = 13f) {
        rankTab = 0; listScroll.reset(); host.sound.playSfx(SoundCue.CLICK)
    }
    fantasyButton(Box(area.x + 190f, area.y + 66f, 160f, 36f), "Top Clans", if (rankTab == 1) "gold" else "slate", fontSize = 13f) {
        rankTab = 1; listScroll.reset(); host.sound.playSfx(SoundCue.CLICK)
    }
    val body = Box(area.x + 20f, area.y + 114f, area.w - 40f, area.h - 132f)
    val entries = if (rankTab == 0) host.multiplayer.playerLeaderboard(state) else host.multiplayer.clanLeaderboard(activeClan)
    scrollable(body, listScroll, entries.size * 58f) { top ->
        entries.forEachIndexed { idx, e ->
            val row = Box(body.x, top + idx * 56f, body.w, 48f)
            card(row, 10f, selected = e.isSelf)
            val rankCol = when (e.rank) { 1 -> KoWPalette.gold; 2 -> 0xFFD9E2EC.toInt(); 3 -> 0xFFDF9755.toInt(); else -> KoWPalette.textMuted }
            s.text("#${e.rank}", row.x + 28f, row.cy, 16f, rankCol, Weight.BOLD, Align.CENTER)
            label(e.name + if (e.isSelf) " (YOU)" else "", row.x + 62f, row.cy - 6f, 340f, 14f, if (e.isSelf) KoWPalette.textGold else KoWPalette.text, Weight.BOLD)
            label("${e.clanName}  ·  TH ${e.townHall}", row.x + 62f, row.cy + 12f, 340f, 11f, KoWPalette.textMuted)
            s.image("sprites/res_trophy.png", Box(row.right - 34f, row.cy - 10f, 20f, 20f), Fit.CONTAIN)
            s.text("${e.trophies}", row.right - 40f, row.cy, 15f, KoWPalette.textGold, Weight.BOLD, Align.RIGHT)
        }
    }
}

internal fun KingdomsScreen.drawDailyRewardsOverlay(ui: Ui) = with(ui) {
    val area = overlayFrame(ui, "7-DAY LOGIN REWARDS", 880f, 440f)
    val now = host.nowMs()
    val canClaim = Progression.canClaimDailyReward(state, now)
    val nextDay = (state.dailyLoginStreak % GameData.dailyRewards.size) + 1
    s.text("Streak Day ${state.dailyLoginStreak} / 7   ·   ${if (canClaim) "Today's gift is ready!" else "Come back tomorrow for Day $nextDay!"}",
        area.cx, area.y + 82f, 15f, KoWPalette.textGold, Weight.BOLD, Align.CENTER)

    val gap = 10f
    val cw = (area.w - 40f - gap * 6) / 7f
    val cy = area.y + 114f
    GameData.dailyRewards.forEachIndexed { idx, r ->
        val c = Box(area.x + 20f + idx * (cw + gap), cy, cw, 206f)
        val isClaimed = r.day <= state.dailyLoginStreak && !(canClaim && state.dailyLoginStreak == 7)
        val isToday = canClaim && r.day == nextDay
        card(c, 12f, selected = isToday)
        s.text("DAY ${r.day}", c.cx, c.y + 20f, 13f, if (isToday) KoWPalette.textGold else KoWPalette.text, Weight.BOLD, Align.CENTER)
        s.image("sprites/res_gem.png", Box(c.cx - 22f, c.y + 38f, 44f, 44f), Fit.CONTAIN)
        s.text("+${r.gems} Gems", c.cx, c.y + 98f, 11.5f, 0xFF66FF99.toInt(), Weight.BOLD, Align.CENTER)
        s.text("+${Economy.formatCompact(r.gold)} G", c.cx, c.y + 120f, 10.5f, KoWPalette.text, align = Align.CENTER)
        s.text("+${Economy.formatCompact(r.elixir)} E", c.cx, c.y + 138f, 10.5f, KoWPalette.text, align = Align.CENTER)
        s.text("+${r.darkElixir} Dark", c.cx, c.y + 156f, 10.5f, 0xFFD4A6FF.toInt(), align = Align.CENTER)
        s.text("+${r.tokens} Tok", c.cx, c.y + 174f, 10.5f, 0xFF82E3FF.toInt(), align = Align.CENTER)
        if (isClaimed) badgeChip(Box(c.x + 8f, c.bottom - 22f, cw - 16f, 16f), "CLAIMED", KoWPalette.emeraldDark, 0xFFB8FFD2.toInt(), 9.5f)
        else if (isToday) badgeChip(Box(c.x + 8f, c.bottom - 22f, cw - 16f, 16f), "TODAY!", KoWPalette.gold, 0xFF2B1C00.toInt(), 9.5f)
    }
    fantasyButton(Box(area.cx - 120f, area.bottom - 72f, 240f, 48f),
        if (canClaim) "CLAIM DAY $nextDay GIFT" else "CLAIMED TODAY",
        if (canClaim) "gold" else "slate", "sparkles", 15f, enabled = canClaim) {
        when (val r = Progression.claimDailyReward(state, now)) {
            is ActionResult.Ok -> commit(r.state, r.message, SoundCue.STAR)
            is ActionResult.Fail -> notify(r.reason, SoundCue.ERROR)
        }
    }
}
