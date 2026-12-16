package dev.kingdomsofwar.sim

import dev.kingdomsofwar.data.*
import dev.kingdomsofwar.economy.Economy
import dev.kingdomsofwar.progression.Progression
import dev.kingdomsofwar.world.KingdomMap
import java.util.UUID
import kotlin.math.max

sealed interface ActionResult {
    data class Ok(val state: PlayerState, val message: String = "", val building: BuildingInstance? = null) : ActionResult
    data class Fail(val reason: String) : ActionResult
}

/** Complete construction, relocation, upgrade, cancel, rush, and obstacle-clearing rules. */
object BuildingSystem {
    fun createStarterKingdom(
        playerId: String = UUID.randomUUID().toString(),
        playerName: String = "Commander",
        nowMs: Long = System.currentTimeMillis(),
    ): PlayerState {
        fun b(type: BuildingType, gx: Int, gy: Int, level: Int = 1) = BuildingInstance(
            id = UUID.randomUUID().toString(),
            type = type,
            level = level,
            gridX = gx,
            gridY = gy,
            lastCollectMs = nowMs,
        )
        val buildings = buildList {
            // Core Town Hall & courtyard
            add(b(BuildingType.TOWN_HALL, 14, 14, 2))
            add(b(BuildingType.CLAN_CASTLE, 18, 14, 1))
            add(b(BuildingType.BUILDER_HUT, 11, 14, 1))
            add(b(BuildingType.BUILDER_HUT, 11, 17, 1))
            add(b(BuildingType.LABORATORY, 18, 17, 1))
            // Economy
            add(b(BuildingType.GOLD_MINE, 9, 11, 2))
            add(b(BuildingType.GOLD_MINE, 21, 11, 1))
            add(b(BuildingType.GOLD_STORAGE, 13, 10, 1))
            add(b(BuildingType.ELIXIR_COLLECTOR, 9, 19, 2))
            add(b(BuildingType.ELIXIR_COLLECTOR, 21, 19, 1))
            add(b(BuildingType.ELIXIR_STORAGE, 17, 10, 1))
            add(b(BuildingType.DARK_EXTRACTOR, 15, 22, 1))
            // Military
            add(b(BuildingType.BARRACKS, 11, 20, 2))
            add(b(BuildingType.ARMY_CAMP, 20, 21, 3))
            add(b(BuildingType.TRAINING_CENTER, 19, 9, 1))
            // Defenses
            add(b(BuildingType.CANNON, 12, 12, 1))
            add(b(BuildingType.CANNON, 18, 12, 1))
            add(b(BuildingType.ARCHER_TOWER, 12, 18, 1))
            add(b(BuildingType.ARCHER_TOWER, 18, 19, 1))
            add(b(BuildingType.MORTAR, 15, 11, 1))
            add(b(BuildingType.AIR_DEFENSE, 15, 18, 1))
            add(b(BuildingType.HIDDEN_TRAP, 10, 15, 1))
            add(b(BuildingType.HIDDEN_TRAP, 20, 15, 1))
            // Neat perimeter wall ring with gate openings
            for (x in 11..20) {
                if (x !in 15..16) {
                    add(b(BuildingType.WALL, x, 9, 1))
                    add(b(BuildingType.WALL, x, 21, 1))
                }
            }
            for (y in 10..20) {
                if (y != 15) {
                    add(b(BuildingType.WALL, 10, y, 1))
                    add(b(BuildingType.WALL, 21, y, 1))
                }
            }
        }
        val obstacles = listOf(
            ObstacleInstance(UUID.randomUUID().toString(), "tree_pine", 5, 5),
            ObstacleInstance(UUID.randomUUID().toString(), "tree_oak", 6, 8),
            ObstacleInstance(UUID.randomUUID().toString(), "tree_golden", 25, 6),
            ObstacleInstance(UUID.randomUUID().toString(), "tree_pine", 26, 10),
            ObstacleInstance(UUID.randomUUID().toString(), "rock_cluster", 5, 24),
            ObstacleInstance(UUID.randomUUID().toString(), "bush_berry", 24, 24),
            ObstacleInstance(UUID.randomUUID().toString(), "tree_oak", 7, 26),
            ObstacleInstance(UUID.randomUUID().toString(), "tree_golden", 26, 18),
        )
        return PlayerState(
            playerId = playerId,
            playerName = playerName,
            kingdomName = "$playerName's Realm",
            lastSavedMs = nowMs,
            lastActiveMs = nowMs,
            wallet = ResourceWallet(gold = 4500, elixir = 4500, darkElixir = 180, gems = 320, builderTokens = 6),
            buildings = buildings,
            obstacles = obstacles,
            army = mapOf(
                TroopType.SWORDSMAN to 8,
                TroopType.ARCHER to 6,
                TroopType.GIANT to 2,
                TroopType.MAGE to 1,
                TroopType.GOBLIN to 4,
            ),
            spells = mapOf(
                SpellType.HEAL to 1,
                SpellType.STORM to 1,
            ),
            troopLevels = TroopType.entries.associateWith { 1 },
            missionDayKey = Progression.dayKey(nowMs),
            stats = PlayerStats(wallsPlaced = buildings.count { it.type == BuildingType.WALL }),
        )
    }

    fun place(state: PlayerState, type: BuildingType, gx: Int, gy: Int, nowMs: Long): ActionResult {
        val currentCount = state.buildings.count { it.type == type }
        val maxCount = GameData.buildingMaxCount(type, state.townHallLevel)
        if (currentCount >= maxCount) {
            return ActionResult.Fail(if (maxCount == 0) "Upgrade Town Hall to unlock ${type.title}." else "Max ${type.title} count ($maxCount) reached.")
        }
        val stats = GameData.buildingStats(type, 1)
        if (state.townHallLevel < stats.minTownHall) {
            return ActionResult.Fail("Requires Town Hall Lv.${stats.minTownHall}.")
        }
        if (!KingdomMap.canPlace(type, gx, gy, state.buildings, state.obstacles)) {
            return ActionResult.Fail("Choose clear, buildable ground.")
        }
        if (type != BuildingType.WALL && type != BuildingType.BUILDER_HUT && state.freeBuilders(nowMs) <= 0) {
            return ActionResult.Fail("All builders are busy! Rush or add a Builder Hut.")
        }
        val paid = Economy.spend(state, stats.costResource, stats.cost)
            ?: return ActionResult.Fail("Need ${Economy.formatCompact(stats.cost)} ${stats.costResource.title}.")
        val buildMs = if (type.isWall || type == BuildingType.BUILDER_HUT) 0L else stats.buildSeconds * 1000L
        val placed = BuildingInstance(
            id = UUID.randomUUID().toString(),
            type = type,
            level = 1,
            gridX = gx,
            gridY = gy,
            upgradeFinishAtMs = if (buildMs > 0L) nowMs + buildMs else 0L,
            lastCollectMs = nowMs,
            isInitialBuild = buildMs > 0L,
        )
        var next = paid.copy(buildings = paid.buildings + placed)
        if (type == BuildingType.WALL) {
            next = next.copy(stats = next.stats.copy(wallsPlaced = next.stats.wallsPlaced + 1))
        }
        next = Progression.addXp(next, if (type.isWall) 4 else 22)
        return ActionResult.Ok(next, "${type.title} constructed!", placed)
    }

    fun move(state: PlayerState, buildingId: String, gx: Int, gy: Int): ActionResult {
        val target = state.buildings.firstOrNull { it.id == buildingId }
            ?: return ActionResult.Fail("Building not found.")
        if (!KingdomMap.canPlace(target.type, gx, gy, state.buildings, state.obstacles, ignoreBuildingId = buildingId)) {
            return ActionResult.Fail("Cannot move there — tile blocked.")
        }
        val updated = state.buildings.map {
            if (it.id == buildingId) it.copy(gridX = gx, gridY = gy) else it
        }
        return ActionResult.Ok(state.copy(buildings = updated), "Moved ${target.type.title}.")
    }

    fun startUpgrade(state: PlayerState, buildingId: String, nowMs: Long): ActionResult {
        val target = state.buildings.firstOrNull { it.id == buildingId }
            ?: return ActionResult.Fail("Building not found.")
        if (target.isUpgrading(nowMs)) return ActionResult.Fail("${target.type.title} is already upgrading.")
        if (target.level >= target.type.maxLevel) return ActionResult.Fail("Already at max level (${target.type.maxLevel}).")
        val nextStats = GameData.buildingStats(target.type, target.level + 1)
        if (target.type != BuildingType.TOWN_HALL && state.townHallLevel < nextStats.minTownHall) {
            return ActionResult.Fail("Requires Town Hall Lv.${nextStats.minTownHall}.")
        }
        if (target.type != BuildingType.WALL && state.freeBuilders(nowMs) <= 0) {
            return ActionResult.Fail("No free builders available.")
        }
        val paid = Economy.spend(state, nextStats.costResource, nextStats.cost)
            ?: return ActionResult.Fail("Need ${Economy.formatCompact(nextStats.cost)} ${nextStats.costResource.title}.")
        val instant = target.type.isWall || nextStats.buildSeconds <= 0
        val updatedBuilding = if (instant) {
            target.copy(level = target.level + 1, upgradeFinishAtMs = 0L)
        } else {
            target.copy(upgradeFinishAtMs = nowMs + nextStats.buildSeconds * 1000L)
        }
        var next = paid.copy(buildings = paid.buildings.map { if (it.id == target.id) updatedBuilding else it })
        next = Progression.recordMission(next, "m_upgrade_1", 1, nowMs)
        if (instant) {
            next = next.copy(stats = next.stats.copy(buildingsUpgraded = next.stats.buildingsUpgraded + 1))
            next = Progression.addXp(next, 12 + target.level * 6)
        }
        val msg = if (instant) "${target.type.title} upgraded to Lv.${updatedBuilding.level}!"
            else "Upgrading ${target.type.title} to Lv.${target.level + 1}."
        return ActionResult.Ok(next, msg, updatedBuilding)
    }

    /** Completes finished upgrades and awards XP + achievement progress. */
    fun finishCompleted(state: PlayerState, nowMs: Long): Pair<PlayerState, List<String>> {
        val completed = mutableListOf<String>()
        var xpGain = 0
        var count = 0
        val updated = state.buildings.map { b ->
            if (b.upgradeFinishAtMs in 1..nowMs) {
                val nextLv = if (b.isInitialBuild) b.level else (b.level + 1).coerceAtMost(b.type.maxLevel)
                completed += if (b.isInitialBuild) "${b.type.title} construction complete!" else "${b.type.title} reached Lv.$nextLv!"
                xpGain += 24 + nextLv * 14
                count++
                b.copy(level = nextLv, upgradeFinishAtMs = 0L, lastCollectMs = nowMs, isInitialBuild = false)
            } else b
        }
        if (count == 0) return state to emptyList()
        var next = state.copy(
            buildings = updated,
            stats = state.stats.copy(buildingsUpgraded = state.stats.buildingsUpgraded + count),
        )
        next = Progression.addXp(next, xpGain)
        next = next.copy(seasonPoints = next.seasonPoints + count * 12)
        return next to completed
    }

    fun rushWithGems(state: PlayerState, buildingId: String, nowMs: Long): ActionResult {
        val target = state.buildings.firstOrNull { it.id == buildingId }
            ?: return ActionResult.Fail("Building not found.")
        if (!target.isUpgrading(nowMs)) return ActionResult.Fail("Building is not upgrading.")
        val cost = Economy.gemRushCost(target.remainingSeconds(nowMs))
        val paid = Economy.spend(state, ResourceType.GEMS, cost)
            ?: return ActionResult.Fail("Need $cost Gems.")
        val nextLv = if (target.isInitialBuild) target.level else (target.level + 1).coerceAtMost(target.type.maxLevel)
        val finished = target.copy(level = nextLv, upgradeFinishAtMs = 0L, lastCollectMs = nowMs, isInitialBuild = false)
        var next = paid.copy(
            buildings = paid.buildings.map { if (it.id == target.id) finished else it },
            stats = paid.stats.copy(buildingsUpgraded = paid.stats.buildingsUpgraded + 1),
        )
        next = Progression.addXp(next, 24 + finished.level * 14)
        return ActionResult.Ok(next, "Finished ${target.type.title} Lv.${finished.level}!", finished)
    }

    fun rushWithToken(state: PlayerState, buildingId: String, nowMs: Long): ActionResult {
        val target = state.buildings.firstOrNull { it.id == buildingId }
            ?: return ActionResult.Fail("Building not found.")
        if (!target.isUpgrading(nowMs)) return ActionResult.Fail("Building is not upgrading.")
        val paid = Economy.spend(state, ResourceType.BUILDER_TOKENS, 1L)
            ?: return ActionResult.Fail("No Builder Tokens left.")
        val shaveMs = Economy.tokenRushSeconds() * 1000L
        val nextFinish = target.upgradeFinishAtMs - shaveMs
        val updated = if (nextFinish <= nowMs) {
            val nextLv = if (target.isInitialBuild) target.level else (target.level + 1).coerceAtMost(target.type.maxLevel)
            target.copy(level = nextLv, upgradeFinishAtMs = 0L, lastCollectMs = nowMs, isInitialBuild = false)
        } else {
            target.copy(upgradeFinishAtMs = nextFinish)
        }
        var next = paid.copy(buildings = paid.buildings.map { if (it.id == target.id) updated else it })
        if (!updated.isUpgrading(nowMs)) {
            next = next.copy(stats = next.stats.copy(buildingsUpgraded = next.stats.buildingsUpgraded + 1))
            next = Progression.addXp(next, 24 + updated.level * 14)
        }
        return ActionResult.Ok(next, if (updated.isUpgrading(nowMs)) "Saved 5 min with Builder Token!" else "${target.type.title} complete!", updated)
    }

    fun cancelUpgrade(state: PlayerState, buildingId: String, nowMs: Long): ActionResult {
        val target = state.buildings.firstOrNull { it.id == buildingId }
            ?: return ActionResult.Fail("Building not found.")
        if (!target.isUpgrading(nowMs)) return ActionResult.Fail("Nothing to cancel.")
        val nextStats = GameData.buildingStats(target.type, (target.level + 1).coerceAtMost(target.type.maxLevel))
        val refund = nextStats.cost / 2L
        var next = Economy.addResource(state, nextStats.costResource, refund)
        next = next.copy(buildings = next.buildings.map {
            if (it.id == target.id) it.copy(upgradeFinishAtMs = 0L) else it
        })
        return ActionResult.Ok(next, "Cancelled. Refunded ${Economy.formatCompact(refund)} ${nextStats.costResource.title}.")
    }

    fun removeBuilding(state: PlayerState, buildingId: String): ActionResult {
        val target = state.buildings.firstOrNull { it.id == buildingId }
            ?: return ActionResult.Fail("Building not found.")
        if (target.type == BuildingType.TOWN_HALL) return ActionResult.Fail("Cannot remove Town Hall.")
        if (target.type == BuildingType.BUILDER_HUT && state.builderCount <= 1) {
            return ActionResult.Fail("Keep at least one Builder Hut.")
        }
        val stats = GameData.buildingStats(target.type, target.level)
        val refund = if (stats.costResource == ResourceType.GEMS) 0L else max(10L, stats.cost / 3L)
        var next = state.copy(buildings = state.buildings.filterNot { it.id == target.id })
        if (refund > 0L) next = Economy.addResource(next, stats.costResource, refund)
        return ActionResult.Ok(next, "Removed ${target.type.title}." + if (refund > 0) " (+${Economy.formatCompact(refund)} ${stats.costResource.title})" else "")
    }

    fun clearObstacle(state: PlayerState, obstacleId: String): ActionResult {
        val obs = state.obstacles.firstOrNull { it.id == obstacleId }
            ?: return ActionResult.Fail("Obstacle not found.")
        val cost = if (obs.kind.contains("rock")) 250L else 120L
        val paid = Economy.spend(state, ResourceType.GOLD, cost)
            ?: return ActionResult.Fail("Need $cost Gold to clear.")
        val gemReward = if (obs.kind.contains("golden")) 8L else 4L
        var next = Economy.addResource(paid, ResourceType.GEMS, gemReward, ignoreCap = true)
        next = next.copy(
            obstacles = next.obstacles.filterNot { it.id == obstacleId },
            stats = next.stats.copy(obstaclesCleared = next.stats.obstaclesCleared + 1),
        )
        next = Progression.addXp(next, 14)
        return ActionResult.Ok(next, "Cleared! Found +$gemReward Gems.")
    }
}
