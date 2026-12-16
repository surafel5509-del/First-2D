package dev.kingdomsofwar.sim

import dev.kingdomsofwar.data.*
import dev.kingdomsofwar.economy.Economy
import dev.kingdomsofwar.progression.Progression
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Army training queues, Barracks unlock checks, Spell brewing, and Research Lab troop upgrades.
 */
object ArmySystem {
    fun isTroopUnlocked(state: PlayerState, troop: TroopType): Boolean {
        val maxLv = state.buildings.filter { it.type == troop.unlockBarracks }.maxOfOrNull { it.level } ?: 0
        return maxLv >= troop.unlockLevel
    }

    fun trainTroop(state: PlayerState, troop: TroopType, count: Int, nowMs: Long): ActionResult {
        if (count <= 0 || count > 20) return ActionResult.Fail("Choose between 1 and 20 troops.")
        if (!isTroopUnlocked(state, troop)) {
            return ActionResult.Fail("Requires ${troop.unlockBarracks.title} Lv.${troop.unlockLevel}.")
        }
        val cap = Economy.armyCapacity(state)
        val used = Economy.currentArmyHousing(state)
        if (used + troop.housing * count > cap) {
            return ActionResult.Fail("Army Camps full ($used/$cap). Upgrade Army Camp!")
        }
        val lv = state.clampTroopLevel(troop)
        val stats = GameData.troopStats(troop, lv)
        val totalCost = stats.trainCost * count
        val paid = Economy.spend(state, troop.costResource, totalCost)
            ?: return ActionResult.Fail("Need ${Economy.formatCompact(totalCost)} ${troop.costResource.title}.")
        val mult = Economy.trainingSpeedMultiplier(paid)
        val durationMs = max(1200L, (troop.trainSeconds * count * 1000L / mult).roundToLong())
        val queueStart = max(nowMs, paid.trainingQueue.maxOfOrNull { it.finishAtMs } ?: nowMs)
        val order = TrainingOrder(
            id = UUID.randomUUID().toString(),
            troop = troop,
            count = count,
            startedAtMs = queueStart,
            finishAtMs = queueStart + durationMs,
        )
        var next = paid.copy(trainingQueue = paid.trainingQueue + order)
        next = Progression.recordMission(next, "m_train_12", count, nowMs)
        return ActionResult.Ok(next, "Queued ${count}× ${troop.title}.")
    }

    fun cancelOrder(state: PlayerState, orderId: String): ActionResult {
        val order = state.trainingQueue.firstOrNull { it.id == orderId }
            ?: return ActionResult.Fail("Order not found.")
        val stats = GameData.troopStats(order.troop, state.clampTroopLevel(order.troop))
        val refund = stats.trainCost * order.count
        var next = Economy.addResource(state, order.troop.costResource, refund)
        next = next.copy(trainingQueue = next.trainingQueue.filterNot { it.id == orderId })
        return ActionResult.Ok(next, "Refunded ${order.count}× ${order.troop.title}.")
    }

    fun finishQueueNow(state: PlayerState, nowMs: Long): ActionResult {
        if (state.trainingQueue.isEmpty()) return ActionResult.Fail("Training queue is empty.")
        val remainingSec = ((state.trainingQueue.maxOf { it.finishAtMs } - nowMs).coerceAtLeast(0L) / 1000L).toInt()
        val gemCost = Economy.gemRushCost(remainingSec).coerceAtLeast(2L)
        val paid = Economy.spend(state, ResourceType.GEMS, gemCost)
            ?: return ActionResult.Fail("Need $gemCost Gems.")
        var army = paid.army.toMutableMap()
        var trained = 0
        for (o in paid.trainingQueue) {
            army[o.troop] = (army[o.troop] ?: 0) + o.count
            trained += o.count
        }
        val next = paid.copy(
            army = army,
            trainingQueue = emptyList(),
            stats = paid.stats.copy(troopsTrained = paid.stats.troopsTrained + trained),
        )
        return ActionResult.Ok(next, "Army ready! (+$trained troops)")
    }

    fun advanceTraining(state: PlayerState, nowMs: Long): Pair<PlayerState, Int> {
        if (state.trainingQueue.isEmpty()) return state to 0
        val ready = state.trainingQueue.filter { it.finishAtMs <= nowMs }
        if (ready.isEmpty()) return state to 0
        val pending = state.trainingQueue.filter { it.finishAtMs > nowMs }
        val army = state.army.toMutableMap()
        var trained = 0
        for (o in ready) {
            army[o.troop] = (army[o.troop] ?: 0) + o.count
            trained += o.count
        }
        return state.copy(
            army = army,
            trainingQueue = pending,
            stats = state.stats.copy(troopsTrained = state.stats.troopsTrained + trained),
        ) to trained
    }

    fun brewSpell(state: PlayerState, spell: SpellType): ActionResult {
        val cap = Economy.spellCapacity(state)
        if (cap <= 0) return ActionResult.Fail("Build a Spell Factory (TH Lv.3) first.")
        val used = Economy.currentSpellCount(state)
        if (used >= cap) return ActionResult.Fail("Spell Factory full ($used/$cap).")
        val paid = Economy.spend(state, spell.costResource, spell.baseCost)
            ?: return ActionResult.Fail("Need ${spell.baseCost} ${spell.costResource.title}.")
        val spells = paid.spells.toMutableMap()
        spells[spell] = (spells[spell] ?: 0) + 1
        return ActionResult.Ok(paid.copy(spells = spells), "Brewed ${spell.title}!")
    }

    fun upgradeTroop(state: PlayerState, troop: TroopType): ActionResult {
        if (state.labLevel <= 0) return ActionResult.Fail("Build a Research Lab first.")
        val curLv = state.clampTroopLevel(troop)
        if (curLv >= 10) return ActionResult.Fail("${troop.title} is already max level!")
        val nextStats = GameData.troopStats(troop, curLv + 1)
        if (state.labLevel < nextStats.minLabLevel) {
            return ActionResult.Fail("Requires Research Lab Lv.${nextStats.minLabLevel}.")
        }
        val paid = Economy.spend(state, nextStats.upgradeResource, nextStats.upgradeCost)
            ?: return ActionResult.Fail("Need ${Economy.formatCompact(nextStats.upgradeCost)} ${nextStats.upgradeResource.title}.")
        val levels = paid.troopLevels.toMutableMap()
        levels[troop] = curLv + 1
        var next = paid.copy(troopLevels = levels)
        next = Progression.addXp(next, 40 + curLv * 18)
        return ActionResult.Ok(next, "${troop.title} upgraded to Lv.${curLv + 1}!")
    }

    fun dismissTroop(state: PlayerState, troop: TroopType): ActionResult {
        val cur = state.army[troop] ?: 0
        if (cur <= 0) return ActionResult.Fail("No ${troop.title} in camp.")
        val army = state.army.toMutableMap()
        if (cur == 1) army.remove(troop) else army[troop] = cur - 1
        return ActionResult.Ok(state.copy(army = army), "Dismissed 1 ${troop.title}.")
    }
}
