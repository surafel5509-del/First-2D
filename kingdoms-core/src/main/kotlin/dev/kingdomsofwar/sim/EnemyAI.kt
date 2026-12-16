package dev.kingdomsofwar.sim

import dev.kingdomsofwar.data.*
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Generates intelligently organized enemy kingdoms across four difficulty tiers.
 * Defenses protect the Town Hall and storages behind layered perimeter walls and traps.
 */
object EnemyAI {
    fun evaluateArmyPower(state: PlayerState): Int {
        var score = 0
        for ((troop, count) in state.army) {
            if (count <= 0) continue
            val st = GameData.troopStats(troop, state.clampTroopLevel(troop))
            score += ((st.hp / 12) + st.dps) * count
        }
        score += state.spells.values.sum() * 140
        return max(100, score)
    }

    fun recommendedDifficulty(state: PlayerState): EnemyDifficulty {
        val power = evaluateArmyPower(state)
        return when {
            power >= 2800 || state.townHallLevel >= 7 -> EnemyDifficulty.EMPEROR
            power >= 1500 || state.townHallLevel >= 5 -> EnemyDifficulty.WARLORD
            power >= 650 || state.townHallLevel >= 3 -> EnemyDifficulty.VETERAN
            else -> EnemyDifficulty.NOVICE
        }
    }

    val campaign: List<EnemyKingdom> by lazy {
        listOf(
            buildKingdom("ai_1", "Briarwood Outpost", "Baron Alder", EnemyDifficulty.NOVICE, 1, 1600, 1400, 40,
                "Unwalled eastern lane — fast Goblins & Swordsmen shine."),
            buildKingdom("ai_2", "Timberwatch Keep", "Captain Rowena", EnemyDifficulty.NOVICE, 2, 2200, 2000, 65,
                "Single wall front with twin Cannons guarding the courtyard."),
            buildKingdom("ai_3", "Mossgate Hamlet", "Warden Tarek", EnemyDifficulty.NOVICE, 2, 2800, 2600, 85,
                "Mortar covers the center; spread Archers to dodge splash shells."),
            buildKingdom("ai_4", "Copperhill Fort", "Lady Meris", EnemyDifficulty.VETERAN, 3, 3800, 3400, 120,
                "Storages tucked behind inner turrets — Giant tanks lead the way."),
            buildKingdom("ai_5", "Riverbend Bastion", "Sir Garrick", EnemyDifficulty.VETERAN, 4, 4800, 4200, 165,
                "Hidden traps flank the western gates. Watch your vanguard."),
            buildKingdom("ai_6", "Ambercrest Citadel", "Duke Orlan", EnemyDifficulty.VETERAN, 4, 5600, 5200, 210,
                "Cross-firing Archer Towers and Wizard Tower guard the keep."),
            buildKingdom("ai_7", "Ironspire Garrison", "Marshal Veda", EnemyDifficulty.WARLORD, 5, 7400, 6800, 290,
                "Double-pocket fortress; Frost Veil neutralizes the central Mortar."),
            buildKingdom("ai_8", "Stormridge Stronghold", "Lord Korvath", EnemyDifficulty.WARLORD, 6, 9200, 8400, 380,
                "Anti-air batteries shield the core — soften them before deploying Dragons."),
            buildKingdom("ai_9", "Obsidian Vault", "Archmage Syla", EnemyDifficulty.WARLORD, 7, 11800, 10800, 480,
                "Dense arcane towers surround high-value resource vaults."),
            buildKingdom("ai_10", "Sunfire Sanctum", "High Paladin Draven", EnemyDifficulty.EMPEROR, 8, 15000, 13800, 640,
                "Symmetrical imperial ring built for attrition. Pair Golems + Healers."),
            buildKingdom("ai_11", "Nightfall Spire", "Empress Nyx", EnemyDifficulty.EMPEROR, 9, 19500, 18000, 820,
                "Layered kill-zone loaded with traps, Mortars, and Air Defenses."),
            buildKingdom("ai_12", "Crown of Dawn", "Sovereign Aurelius", EnemyDifficulty.EMPEROR, 10, 26000, 24000, 1100,
                "The ultimate stronghold. Master spells, siege tanks, and timing."),
        )
    }

    fun pickOpponent(state: PlayerState, seedIndex: Int): EnemyKingdom {
        val list = campaign
        val preferred = recommendedDifficulty(state)
        val candidates = list.filter { it.difficulty.ordinal <= (preferred.ordinal + 1).coerceAtMost(3) }
        val pool = if (candidates.isNotEmpty()) candidates else list
        return pool[kotlin.math.abs(seedIndex) % pool.size]
    }

    private fun buildKingdom(
        id: String, name: String, commander: String, diff: EnemyDifficulty,
        th: Int, gold: Long, elixir: Long, dark: Long, note: String,
    ): EnemyKingdom {
        var seq = 0
        fun b(type: BuildingType, gx: Int, gy: Int, lv: Int = th) = BuildingInstance(
            id = "${id}_b${seq++}",
            type = type,
            level = lv.coerceIn(1, type.maxLevel),
            gridX = gx,
            gridY = gy,
        )
        val dLv = max(1, (th * 0.85f).roundToLong().toInt())
        val buildings = buildList {
            // Core Town Hall centered
            add(b(BuildingType.TOWN_HALL, 14, 14, th))
            // Storages sheltered right beside TH
            add(b(BuildingType.GOLD_STORAGE, 12, 13, dLv))
            add(b(BuildingType.ELIXIR_STORAGE, 17, 13, dLv))
            if (th >= 2) add(b(BuildingType.CLAN_CASTLE, 14, 17, max(1, th - 1)))
            // Economy perimeter ring
            add(b(BuildingType.GOLD_MINE, 8, 12, dLv))
            add(b(BuildingType.ELIXIR_COLLECTOR, 8, 17, dLv))
            add(b(BuildingType.GOLD_MINE, 22, 12, dLv))
            add(b(BuildingType.ELIXIR_COLLECTOR, 22, 17, dLv))
            if (th >= 3) add(b(BuildingType.DARK_EXTRACTOR, 15, 22, max(1, th - 2)))
            // Military outer
            add(b(BuildingType.BARRACKS, 10, 21, dLv))
            add(b(BuildingType.ARMY_CAMP, 19, 21, max(1, th - 1)))
            if (th >= 4) add(b(BuildingType.LABORATORY, 10, 8, dLv))
            // Defenses intelligently organized by difficulty
            add(b(BuildingType.CANNON, 11, 15, dLv))
            add(b(BuildingType.CANNON, 18, 15, dLv))
            add(b(BuildingType.ARCHER_TOWER, 14, 10, dLv))
            if (th >= 2) add(b(BuildingType.ARCHER_TOWER, 14, 20, dLv))
            if (th >= 2) add(b(BuildingType.MORTAR, 17, 17, dLv))
            if (th >= 3) add(b(BuildingType.AIR_DEFENSE, 11, 11, dLv))
            if (th >= 3) add(b(BuildingType.WIZARD_TOWER, 18, 11, dLv))
            if (th >= 4) {
                add(b(BuildingType.CANNON, 10, 18, dLv))
                add(b(BuildingType.ARCHER_TOWER, 20, 10, dLv))
                add(b(BuildingType.AIR_DEFENSE, 19, 18, dLv))
            }
            if (th >= 6) {
                add(b(BuildingType.MORTAR, 12, 11, dLv))
                add(b(BuildingType.WIZARD_TOWER, 12, 18, dLv))
                add(b(BuildingType.ARCHER_TOWER, 22, 15, dLv))
            }
            if (th >= 8) {
                add(b(BuildingType.AIR_DEFENSE, 15, 7, dLv))
                add(b(BuildingType.WIZARD_TOWER, 19, 14, dLv))
                add(b(BuildingType.CANNON, 7, 15, dLv))
            }
            // Hidden Traps guarding likely approach lanes
            add(b(BuildingType.HIDDEN_TRAP, 10, 14, dLv))
            add(b(BuildingType.HIDDEN_TRAP, 20, 14, dLv))
            if (th >= 3) {
                add(b(BuildingType.HIDDEN_TRAP, 15, 9, dLv))
                add(b(BuildingType.HIDDEN_TRAP, 15, 21, dLv))
            }
            if (th >= 6) {
                add(b(BuildingType.HIDDEN_TRAP, 9, 11, dLv))
                add(b(BuildingType.HIDDEN_TRAP, 21, 19, dLv))
            }
            // Fortified Wall Rings (Novice leaves gaps; higher tiers seal completely!)
            val wallLv = max(1, th - 1)
            for (x in 11..20) {
                if (th == 1 && x in 14..17) continue
                if (th == 2 && x == 15) continue
                add(b(BuildingType.WALL, x, 10, wallLv))
                add(b(BuildingType.WALL, x, 20, wallLv))
            }
            for (y in 11..19) {
                if (th <= 2 && y == 15) continue
                add(b(BuildingType.WALL, 11, y, wallLv))
                add(b(BuildingType.WALL, 20, y, wallLv))
            }
            // Inner citadel wall for Warlord / Emperor tiers
            if (th >= 7) {
                for (x in 13..18) {
                    add(b(BuildingType.WALL, x, 12, wallLv))
                    add(b(BuildingType.WALL, x, 18, wallLv))
                }
            }
        }
        return EnemyKingdom(id, name, commander, diff, th, diff.trophyReward, gold, elixir, dark, note, buildings)
    }
}
