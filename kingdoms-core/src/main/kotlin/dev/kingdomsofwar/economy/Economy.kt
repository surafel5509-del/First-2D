package dev.kingdomsofwar.economy

import dev.kingdomsofwar.data.*
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Validated resource & economy engine.
 * Every spend, reward, cap, production tick, and gem rush checks bounds and prevents negative/overflow exploits.
 */
object Economy {
    fun storageCap(state: PlayerState, type: ResourceType): Long = when (type) {
        ResourceType.GEMS -> 999_999L
        ResourceType.BUILDER_TOKENS -> 9_999L
        ResourceType.DARK_ELIXIR -> {
            val thBonus = 400L * state.townHallLevel
            val extractorSum = state.buildings.filter { it.type == BuildingType.DARK_EXTRACTOR }
                .sumOf { 250L * it.level }
            thBonus + extractorSum
        }
        ResourceType.GOLD -> {
            val base = GameData.buildingStats(BuildingType.TOWN_HALL, state.townHallLevel).storageCap
            val storages = state.buildings.filter { it.type == BuildingType.GOLD_STORAGE }
                .sumOf { GameData.buildingStats(BuildingType.GOLD_STORAGE, it.level).storageCap }
            base + storages
        }
        ResourceType.ELIXIR -> {
            val base = GameData.buildingStats(BuildingType.TOWN_HALL, state.townHallLevel).storageCap
            val storages = state.buildings.filter { it.type == BuildingType.ELIXIR_STORAGE }
                .sumOf { GameData.buildingStats(BuildingType.ELIXIR_STORAGE, it.level).storageCap }
            base + storages
        }
    }

    fun armyCapacity(state: PlayerState): Int {
        val camps = state.buildings.filter { it.type == BuildingType.ARMY_CAMP }
            .sumOf { GameData.buildingStats(BuildingType.ARMY_CAMP, it.level).housing }
        return max(20, camps)
    }

    fun spellCapacity(state: PlayerState): Int =
        state.buildings.filter { it.type == BuildingType.SPELL_FACTORY }
            .maxOfOrNull { GameData.buildingStats(BuildingType.SPELL_FACTORY, it.level).spellCap } ?: 0

    fun currentArmyHousing(state: PlayerState): Int =
        state.army.entries.sumOf { (t, count) -> t.housing * max(0, count) } +
            state.trainingQueue.sumOf { it.troop.housing * max(0, it.count) }

    fun currentSpellCount(state: PlayerState): Int = state.spells.values.sumOf { max(0, it) }

    fun trainingSpeedMultiplier(state: PlayerState): Float {
        val centerBonus = state.buildings.filter { it.type == BuildingType.TRAINING_CENTER }
            .maxOfOrNull { GameData.buildingStats(BuildingType.TRAINING_CENTER, it.level).speedBonusPct } ?: 0
        val barracksBonus = state.buildings.filter { it.type == BuildingType.BARRACKS || it.type == BuildingType.ADVANCED_BARRACKS }
            .sumOf { GameData.buildingStats(it.type, it.level).speedBonusPct } / 2
        return (1f + (centerBonus + barracksBonus) / 100f).coerceIn(1f, 3.5f)
    }

    fun productionPerHour(building: BuildingInstance): Int = when (building.type) {
        BuildingType.GOLD_MINE, BuildingType.ELIXIR_COLLECTOR, BuildingType.DARK_EXTRACTOR ->
            GameData.buildingStats(building.type, building.level).productionPerHour
        else -> 0
    }

    fun producedResource(building: BuildingInstance): ResourceType? = when (building.type) {
        BuildingType.GOLD_MINE -> ResourceType.GOLD
        BuildingType.ELIXIR_COLLECTOR -> ResourceType.ELIXIR
        BuildingType.DARK_EXTRACTOR -> ResourceType.DARK_ELIXIR
        else -> null
    }

    fun collectorCapacity(building: BuildingInstance): Long {
        val rate = productionPerHour(building)
        if (rate <= 0) return 0L
        return rate.toLong() * 6L // 6 hours max hold
    }

    /** Advances production stored inside mines/collectors (clamped to 24h delta to prevent clock exploits). */
    fun tickCollectors(state: PlayerState, nowMs: Long): PlayerState {
        var changed = false
        val updated = state.buildings.map { b ->
            val rate = productionPerHour(b)
            if (rate <= 0 || b.isUpgrading(nowMs)) return@map b
            val last = if (b.lastCollectMs <= 0L) nowMs else b.lastCollectMs
            val elapsedMs = (nowMs - last).coerceIn(0L, 86_400_000L)
            if (elapsedMs < 1_000L) return@map b
            val gained = (rate.toDouble() * elapsedMs / 3_600_000.0).toLong()
            if (gained <= 0L) return@map b
            val cap = collectorCapacity(b)
            val next = min(cap, b.storedResource + gained)
            if (next != b.storedResource) {
                changed = true
                b.copy(storedResource = next, lastCollectMs = nowMs)
            } else b.copy(lastCollectMs = nowMs)
        }
        return if (changed) state.copy(buildings = updated) else state
    }

    fun canSpend(state: PlayerState, type: ResourceType, amount: Long): Boolean =
        amount >= 0L && state.wallet.canAfford(type, amount)

    fun spend(state: PlayerState, type: ResourceType, amount: Long): PlayerState? {
        if (!canSpend(state, type, amount)) return null
        val next = state.wallet[type] - amount
        if (next < 0L) return null
        return state.copy(wallet = state.wallet.with(type, next))
    }

    fun addResource(state: PlayerState, type: ResourceType, amount: Long, ignoreCap: Boolean = false): PlayerState {
        if (amount <= 0L) return state
        val cap = if (ignoreCap) 9_999_999L else storageCap(state, type)
        val current = state.wallet[type]
        val safeSum = if (Long.MAX_VALUE - current < amount) cap else min(cap, current + amount)
        return state.copy(wallet = state.wallet.with(type, max(current, safeSum)))
    }

    fun collectFrom(state: PlayerState, buildingId: String, nowMs: Long): Pair<PlayerState, Long> {
        val ticked = tickCollectors(state, nowMs)
        val b = ticked.buildings.firstOrNull { it.id == buildingId } ?: return ticked to 0L
        val res = producedResource(b) ?: return ticked to 0L
        if (b.storedResource <= 0L) return ticked to 0L
        val cap = storageCap(ticked, res)
        val room = max(0L, cap - ticked.wallet[res])
        val taken = min(room, b.storedResource)
        if (taken <= 0L) return ticked to 0L
        val newWallet = ticked.wallet.with(res, ticked.wallet[res] + taken)
        val updated = ticked.buildings.map {
            if (it.id == b.id) it.copy(storedResource = it.storedResource - taken, lastCollectMs = nowMs) else it
        }
        return ticked.copy(wallet = newWallet, buildings = updated) to taken
    }

    fun collectAll(state: PlayerState, nowMs: Long): Pair<PlayerState, Map<ResourceType, Long>> {
        var cur = tickCollectors(state, nowMs)
        val totals = mutableMapOf<ResourceType, Long>()
        for (b in cur.buildings.toList()) {
            val res = producedResource(b) ?: continue
            val (next, gained) = collectFrom(cur, b.id, nowMs)
            cur = next
            if (gained > 0L) totals[res] = (totals[res] ?: 0L) + gained
        }
        return cur to totals
    }

    fun gemRushCost(remainingSeconds: Int): Long {
        if (remainingSeconds <= 0) return 0L
        return max(1L, ceil(remainingSeconds / 18.0).toLong()).coerceAtMost(500L)
    }

    fun tokenRushSeconds(): Int = 300 // 1 Builder Token shaves 5 minutes off any construction!

    fun formatCompact(value: Long): String = when {
        value >= 1_000_000L -> String.format("%.1fM", value / 1_000_000.0)
        value >= 10_000L -> String.format("%.1fK", value / 1_000.0)
        else -> value.toString()
    }

    fun formatDuration(seconds: Int): String {
        if (seconds <= 0) return "Instant"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> "${h}h ${m}m"
            m > 0 -> "${m}m ${s}s"
            else -> "${s}s"
        }
    }
}
