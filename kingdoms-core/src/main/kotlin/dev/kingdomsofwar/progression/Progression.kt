package dev.kingdomsofwar.progression

import dev.kingdomsofwar.data.*
import dev.kingdomsofwar.economy.Economy
import dev.kingdomsofwar.sim.ActionResult
import java.time.Instant
import java.time.ZoneOffset

/**
 * Player XP, levels, achievements, daily missions, login reward streaks, and seasonal event track.
 */
object Progression {
    fun dayKey(nowMs: Long): String = Instant.ofEpochMilli(nowMs).atOffset(ZoneOffset.UTC).toLocalDate().toString()

    fun addXp(state: PlayerState, amount: Int): PlayerState {
        if (amount <= 0) return state
        var xp = state.xp + amount
        var lv = state.level
        while (lv < 100 && xp >= GameData.xpForLevel(lv)) {
            xp -= GameData.xpForLevel(lv)
            lv++
        }
        return state.copy(xp = xp, level = lv)
    }

    fun achievementProgress(state: PlayerState, def: AchievementDef): Int = when (def.id) {
        "first_win", "five_wins", "twenty_wins" -> state.stats.battlesWon
        "stars_10", "stars_30" -> state.stats.totalStars
        "builder_5", "builder_20" -> state.stats.buildingsUpgraded
        "army_50", "army_250" -> state.stats.troopsTrained
        "loot_10k" -> state.stats.goldLooted.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        "th_3", "th_6" -> state.townHallLevel
        "walls_25" -> state.stats.wallsPlaced
        "clear_5" -> state.stats.obstaclesCleared
        "clan_hero" -> state.stats.donationsSent + state.stats.clanMessagesSent
        else -> 0
    }

    fun claimAchievement(state: PlayerState, id: String): ActionResult {
        val def = GameData.achievements.firstOrNull { it.id == id } ?: return ActionResult.Fail("Unknown achievement.")
        if (id in state.claimedAchievements) return ActionResult.Fail("Already claimed.")
        val prog = achievementProgress(state, def)
        if (prog < def.target) return ActionResult.Fail("Progress $prog/${def.target}.")
        var next = Economy.addResource(state, def.rewardResource, def.rewardAmount, ignoreCap = def.rewardResource == ResourceType.GEMS || def.rewardResource == ResourceType.BUILDER_TOKENS)
        next = addXp(next, def.rewardXp)
        next = next.copy(
            claimedAchievements = next.claimedAchievements + id,
            seasonPoints = next.seasonPoints + 25,
        )
        return ActionResult.Ok(next, "Claimed ${def.title}! +${def.rewardAmount} ${def.rewardResource.title}")
    }

    fun ensureMissionDay(state: PlayerState, nowMs: Long): PlayerState {
        val today = dayKey(nowMs)
        return if (state.missionDayKey == today) state
        else state.copy(missionDayKey = today, missionProgress = emptyMap(), claimedMissions = emptySet())
    }

    fun recordMission(state: PlayerState, missionId: String, delta: Int, nowMs: Long): PlayerState {
        if (delta <= 0) return state
        val synced = ensureMissionDay(state, nowMs)
        val cur = synced.missionProgress[missionId] ?: 0
        val nextMap = synced.missionProgress.toMutableMap()
        nextMap[missionId] = cur + delta
        return synced.copy(missionProgress = nextMap)
    }

    fun claimMission(state: PlayerState, missionId: String, nowMs: Long): ActionResult {
        val synced = ensureMissionDay(state, nowMs)
        val def = GameData.dailyMissions.firstOrNull { it.id == missionId } ?: return ActionResult.Fail("Unknown mission.")
        if (missionId in synced.claimedMissions) return ActionResult.Fail("Already claimed today.")
        val prog = synced.missionProgress[missionId] ?: 0
        if (prog < def.target) return ActionResult.Fail("Progress $prog/${def.target}.")
        var next = Economy.addResource(synced, ResourceType.GOLD, def.rewardGold)
        next = Economy.addResource(next, ResourceType.ELIXIR, def.rewardElixir)
        next = Economy.addResource(next, ResourceType.GEMS, def.rewardGems, ignoreCap = true)
        next = Economy.addResource(next, ResourceType.BUILDER_TOKENS, def.rewardTokens, ignoreCap = true)
        next = addXp(next, def.rewardXp)
        next = next.copy(
            claimedMissions = next.claimedMissions + missionId,
            seasonPoints = next.seasonPoints + 35,
        )
        return ActionResult.Ok(next, "Mission reward claimed! +${def.rewardGems} Gems")
    }

    fun canClaimDailyReward(state: PlayerState, nowMs: Long): Boolean =
        state.lastDailyClaimDayKey != dayKey(nowMs)

    fun claimDailyReward(state: PlayerState, nowMs: Long): ActionResult {
        val today = dayKey(nowMs)
        if (state.lastDailyClaimDayKey == today) return ActionResult.Fail("Already claimed today's reward!")
        val nextStreak = (state.dailyLoginStreak % GameData.dailyRewards.size) + 1
        val reward = GameData.dailyRewards[nextStreak - 1]
        var next = Economy.addResource(state, ResourceType.GOLD, reward.gold)
        next = Economy.addResource(next, ResourceType.ELIXIR, reward.elixir)
        next = Economy.addResource(next, ResourceType.DARK_ELIXIR, reward.darkElixir)
        next = Economy.addResource(next, ResourceType.GEMS, reward.gems, ignoreCap = true)
        next = Economy.addResource(next, ResourceType.BUILDER_TOKENS, reward.tokens, ignoreCap = true)
        next = addXp(next, 45)
        next = next.copy(
            dailyLoginStreak = nextStreak,
            lastDailyClaimDayKey = today,
            seasonPoints = next.seasonPoints + 30,
        )
        return ActionResult.Ok(next, "Day $nextStreak bonus claimed! +${reward.gems} Gems")
    }

    fun claimSeasonMilestone(state: PlayerState, step: Int): ActionResult {
        val def = GameData.seasonalTrack.firstOrNull { it.step == step } ?: return ActionResult.Fail("Invalid milestone.")
        if (step in state.claimedSeasonSteps) return ActionResult.Fail("Already claimed.")
        if (state.seasonPoints < def.pointsNeeded) return ActionResult.Fail("Need ${def.pointsNeeded} Season Points.")
        val next = Economy.addResource(state, def.resource, def.amount, ignoreCap = def.resource == ResourceType.GEMS || def.resource == ResourceType.BUILDER_TOKENS)
            .copy(claimedSeasonSteps = state.claimedSeasonSteps + step)
        return ActionResult.Ok(next, "Unlocked ${def.title}! +${def.amount} ${def.resource.title}")
    }
}
