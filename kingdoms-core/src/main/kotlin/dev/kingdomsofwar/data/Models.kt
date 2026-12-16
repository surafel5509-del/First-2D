package dev.kingdomsofwar.data

import kotlin.math.max
import kotlin.math.min

enum class ResourceType(val title: String, val icon: String, val color: Int) {
    GOLD("Gold", "sprites/res_gold.png", 0xFFFFD047.toInt()),
    ELIXIR("Elixir", "sprites/res_elixir.png", 0xFFE64DFF.toInt()),
    DARK_ELIXIR("Dark Elixir", "sprites/res_dark.png", 0xFFA454FF.toInt()),
    GEMS("Gems", "sprites/res_gem.png", 0xFF33E87A.toInt()),
    BUILDER_TOKENS("Tokens", "sprites/res_token.png", 0xFF4FD1FF.toInt()),
}

enum class BuildingCategory(val title: String) {
    ECONOMY("Economy"), MILITARY("Military"), DEFENSE("Defense"), KINGDOM("Kingdom")
}

enum class BuildingType(
    val title: String,
    val category: BuildingCategory,
    val sprite: String,
    val sizeTiles: Int,
    val maxLevel: Int,
    val description: String,
    val isDefense: Boolean = false,
    val targetsAir: Boolean = false,
    val targetsGround: Boolean = true,
    val splashRadius: Float = 0f,
    val rangeTiles: Float = 0f,
    val attackInterval: Float = 1.0f,
    val isTrap: Boolean = false,
    val isWall: Boolean = false,
) {
    GOLD_MINE("Gold Mine", BuildingCategory.ECONOMY, "sprites/gold_mine.png", 2, 10,
        "Extracts gleaming Gold from deep kingdom veins."),
    GOLD_STORAGE("Gold Storage", BuildingCategory.ECONOMY, "sprites/gold_storage.png", 2, 10,
        "Safely vaults your Gold and raises storage capacity."),
    ELIXIR_COLLECTOR("Elixir Collector", BuildingCategory.ECONOMY, "sprites/elixir_collector.png", 2, 10,
        "Distills luminous Elixir straight from crystal springs."),
    ELIXIR_STORAGE("Elixir Storage", BuildingCategory.ECONOMY, "sprites/elixir_storage.png", 2, 10,
        "Stores volatile Elixir and raises army supply caps."),
    DARK_EXTRACTOR("Dark Extractor", BuildingCategory.ECONOMY, "sprites/dark_extractor.png", 2, 10,
        "Harvests rare Dark Elixir from subterranean rifts."),

    BARRACKS("Barracks", BuildingCategory.MILITARY, "sprites/barracks.png", 2, 10,
        "Trains core infantry, archers, giants, and mages."),
    ADVANCED_BARRACKS("Adv. Barracks", BuildingCategory.MILITARY, "sprites/advanced_barracks.png", 2, 10,
        "Unlocks elite dragons, healers, golems, assassins, and knights."),
    ARMY_CAMP("Army Camp", BuildingCategory.MILITARY, "sprites/army_camp.png", 3, 10,
        "Houses trained troops ready for battle deployment."),
    SPELL_FACTORY("Spell Factory", BuildingCategory.MILITARY, "sprites/spell_factory.png", 2, 10,
        "Brews tactical battle spells: Heal, Fury, Storm, and Frost."),
    TRAINING_CENTER("Training Center", BuildingCategory.MILITARY, "sprites/training_center.png", 2, 10,
        "Accelerates recruitment speed and sharpens squad readiness."),

    ARCHER_TOWER("Archer Tower", BuildingCategory.DEFENSE, "sprites/archer_tower.png", 2, 10,
        "Rapid-fire lookout striking ground and flying raiders.",
        isDefense = true, targetsAir = true, targetsGround = true, rangeTiles = 8.5f, attackInterval = 0.7f),
    CANNON("Cannon", BuildingCategory.DEFENSE, "sprites/cannon.png", 2, 10,
        "Reliable iron battery dealing solid single-target ground hits.",
        isDefense = true, targetsAir = false, targetsGround = true, rangeTiles = 7.5f, attackInterval = 1.0f),
    MORTAR("Mortar", BuildingCategory.DEFENSE, "sprites/mortar.png", 2, 10,
        "Long-range siege artillery lobbing explosive splash shells.",
        isDefense = true, targetsAir = false, targetsGround = true, splashRadius = 1.6f, rangeTiles = 10.5f, attackInterval = 2.8f),
    WIZARD_TOWER("Wizard Tower", BuildingCategory.DEFENSE, "sprites/wizard_tower.png", 2, 10,
        "Arcane spire firing splash frost-bolts at ground and air.",
        isDefense = true, targetsAir = true, targetsGround = true, splashRadius = 1.4f, rangeTiles = 7.0f, attackInterval = 1.35f),
    AIR_DEFENSE("Air Defense", BuildingCategory.DEFENSE, "sprites/air_defense.png", 2, 10,
        "High-velocity rocket rack dedicated to shredding air units.",
        isDefense = true, targetsAir = true, targetsGround = false, rangeTiles = 9.5f, attackInterval = 1.15f),
    HIDDEN_TRAP("Hidden Trap", BuildingCategory.DEFENSE, "sprites/hidden_trap.png", 1, 10,
        "Concealed explosive rune triggered when ground foes pass over.",
        isDefense = true, targetsAir = false, targetsGround = true, splashRadius = 1.6f, rangeTiles = 1.4f, attackInterval = 0.2f, isTrap = true),
    WALL("Defensive Wall", BuildingCategory.DEFENSE, "sprites/wall.png", 1, 10,
        "Heavy stone bastion blocking enemy ground troops.",
        isWall = true),

    TOWN_HALL("Town Hall", BuildingCategory.KINGDOM, "sprites/town_hall.png", 3, 10,
        "Heart of your kingdom. Upgrading unlocks new tiers and buildings."),
    CLAN_CASTLE("Clan Castle", BuildingCategory.KINGDOM, "sprites/clan_castle.png", 2, 10,
        "Unlocks clan warfare, troop donations, and alliance defense."),
    BUILDER_HUT("Builder Hut", BuildingCategory.KINGDOM, "sprites/builder_hut.png", 2, 5,
        "Provides an extra builder slot for simultaneous construction."),
    LABORATORY("Research Lab", BuildingCategory.KINGDOM, "sprites/laboratory.png", 2, 10,
        "Researches stronger troop and spell upgrades."),
}

enum class TargetPreference(val label: String) {
    ANY("Any Target"), DEFENSES("Defenses"), RESOURCES("Resources"), ALLIES("Lowest HP Ally")
}

enum class TroopType(
    val title: String,
    val sprite: String,
    val housing: Int,
    val flying: Boolean,
    val preference: TargetPreference,
    val rangeTiles: Float,
    val attackInterval: Float,
    val moveSpeed: Float,
    val splashRadius: Float,
    val trainSeconds: Float,
    val costResource: ResourceType,
    val unlockBarracks: BuildingType,
    val unlockLevel: Int,
    val description: String,
) {
    SWORDSMAN("Swordsman", "sprites/troop_swordsman.png", 1, false, TargetPreference.ANY,
        0.95f, 0.9f, 2.3f, 0f, 3f, ResourceType.ELIXIR, BuildingType.BARRACKS, 1,
        "Balanced front-line blade fighter reliable in large squads."),
    ARCHER("Archer", "sprites/troop_archer.png", 1, false, TargetPreference.ANY,
        3.8f, 0.85f, 2.6f, 0f, 4f, ResourceType.ELIXIR, BuildingType.BARRACKS, 1,
        "Quick bowwoman who peppers targets safely over walls."),
    GIANT("Giant Warrior", "sprites/troop_giant.png", 5, false, TargetPreference.DEFENSES,
        1.05f, 1.6f, 1.45f, 0f, 10f, ResourceType.ELIXIR, BuildingType.BARRACKS, 2,
        "Towering brawler who charges straight for enemy defenses."),
    MAGE("Mage", "sprites/troop_mage.png", 4, false, TargetPreference.ANY,
        3.6f, 1.35f, 2.0f, 1.15f, 9f, ResourceType.ELIXIR, BuildingType.BARRACKS, 3,
        "Arcane caster unleashing explosive elemental splash bolts."),
    HEALER("Healer", "sprites/troop_healer.png", 10, true, TargetPreference.ALLIES,
        4.4f, 1.15f, 2.15f, 1.4f, 16f, ResourceType.ELIXIR, BuildingType.ADVANCED_BARRACKS, 1,
        "Winged guardian radiating healing beams onto wounded allies."),
    DRAGON("Dragon", "sprites/troop_dragon.png", 16, true, TargetPreference.ANY,
        2.8f, 1.45f, 1.95f, 1.55f, 24f, ResourceType.ELIXIR, BuildingType.ADVANCED_BARRACKS, 2,
        "Airborne fire-breather immune to walls and ground traps."),
    GOBLIN("Goblin Raider", "sprites/troop_goblin.png", 1, false, TargetPreference.RESOURCES,
        0.9f, 0.68f, 3.65f, 0f, 3f, ResourceType.ELIXIR, BuildingType.BARRACKS, 1,
        "Blazing thief dealing double damage to resource structures."),
    GOLEM("Stone Golem", "sprites/troop_golem.png", 22, false, TargetPreference.DEFENSES,
        1.1f, 2.0f, 1.15f, 0f, 28f, ResourceType.DARK_ELIXIR, BuildingType.ADVANCED_BARRACKS, 1,
        "Immense rock colossus that unleashes a seismic slam on death."),
    ASSASSIN("Shadow Assassin", "sprites/troop_assassin.png", 6, false, TargetPreference.DEFENSES,
        0.95f, 0.65f, 3.2f, 0f, 12f, ResourceType.DARK_ELIXIR, BuildingType.ADVANCED_BARRACKS, 2,
        "Stealthed phantom invisible until its devastating opening strike."),
    ROYAL_KNIGHT("Royal Knight", "sprites/troop_knight.png", 12, false, TargetPreference.ANY,
        1.15f, 1.05f, 2.4f, 0.85f, 18f, ResourceType.DARK_ELIXIR, BuildingType.ADVANCED_BARRACKS, 3,
        "Crowned champion bearing a damage-absorbing charge shield."),
}

enum class SpellType(
    val title: String,
    val sprite: String,
    val color: Int,
    val radiusTiles: Float,
    val duration: Float,
    val costResource: ResourceType,
    val baseCost: Long,
    val description: String,
) {
    HEAL("Healing Pulse", "sprites/spell_heal.png", 0xFF2EE885.toInt(), 3.8f, 5.5f,
        ResourceType.ELIXIR, 350, "Creates a radiant zone that restores ally health."),
    FURY("Battle Fury", "sprites/spell_fury.png", 0xFFB446FF.toInt(), 3.8f, 7.0f,
        ResourceType.ELIXIR, 500, "Boosts allied attack damage (+45%) and speed (+35%)."),
    STORM("Storm Bolt", "sprites/spell_storm.png", 0xFF3BC8FF.toInt(), 2.6f, 0.6f,
        ResourceType.ELIXIR, 420, "Calls down lightning dealing heavy instant damage."),
    FROST("Frost Veil", "sprites/spell_frost.png", 0xFF47E5FF.toInt(), 3.4f, 5.0f,
        ResourceType.DARK_ELIXIR, 45, "Freezes enemy defenses solid inside the blast ring."),
}

data class BuildingLevelStats(
    val level: Int,
    val cost: Long,
    val costResource: ResourceType,
    val buildSeconds: Int,
    val maxHp: Int,
    val minTownHall: Int,
    val productionPerHour: Int = 0,
    val storageCap: Long = 0,
    val dps: Int = 0,
    val housing: Int = 0,
    val spellCap: Int = 0,
    val speedBonusPct: Int = 0,
)

data class TroopLevelStats(
    val level: Int,
    val hp: Int,
    val dps: Int,
    val trainCost: Long,
    val upgradeCost: Long,
    val upgradeResource: ResourceType,
    val upgradeSeconds: Int,
    val minLabLevel: Int,
)

data class ResourceWallet(
    val gold: Long = 2500,
    val elixir: Long = 2500,
    val darkElixir: Long = 120,
    val gems: Long = 250,
    val builderTokens: Long = 5,
) {
    operator fun get(type: ResourceType): Long = when (type) {
        ResourceType.GOLD -> gold
        ResourceType.ELIXIR -> elixir
        ResourceType.DARK_ELIXIR -> darkElixir
        ResourceType.GEMS -> gems
        ResourceType.BUILDER_TOKENS -> builderTokens
    }

    fun with(type: ResourceType, value: Long): ResourceWallet {
        val safe = value.coerceAtLeast(0L)
        return when (type) {
            ResourceType.GOLD -> copy(gold = safe)
            ResourceType.ELIXIR -> copy(elixir = safe)
            ResourceType.DARK_ELIXIR -> copy(darkElixir = safe)
            ResourceType.GEMS -> copy(gems = safe)
            ResourceType.BUILDER_TOKENS -> copy(builderTokens = safe)
        }
    }

    fun canAfford(type: ResourceType, amount: Long): Boolean = amount >= 0L && get(type) >= amount
}

data class BuildingInstance(
    val id: String,
    val type: BuildingType,
    val level: Int,
    val gridX: Int,
    val gridY: Int,
    val upgradeFinishAtMs: Long = 0L,
    val lastCollectMs: Long = 0L,
    val storedResource: Long = 0L,
    val isInitialBuild: Boolean = false,
) {
    fun isUpgrading(nowMs: Long): Boolean = upgradeFinishAtMs > nowMs
    fun remainingSeconds(nowMs: Long): Int = max(0, ((upgradeFinishAtMs - nowMs + 999L) / 1000L).toInt())
}

data class ObstacleInstance(
    val id: String,
    val kind: String, // "tree_pine", "tree_oak", "tree_golden", "rock_cluster", "bush_berry"
    val gridX: Int,
    val gridY: Int,
    val sizeTiles: Int = 1,
)

data class TrainingOrder(
    val id: String,
    val troop: TroopType,
    val count: Int,
    val startedAtMs: Long,
    val finishAtMs: Long,
)

data class AchievementDef(
    val id: String,
    val title: String,
    val description: String,
    val target: Int,
    val rewardResource: ResourceType,
    val rewardAmount: Long,
    val rewardXp: Int,
)

data class MissionDef(
    val id: String,
    val title: String,
    val description: String,
    val target: Int,
    val rewardGold: Long,
    val rewardElixir: Long,
    val rewardGems: Long,
    val rewardTokens: Long,
    val rewardXp: Int,
)

data class DailyRewardDef(
    val day: Int,
    val gold: Long,
    val elixir: Long,
    val darkElixir: Long,
    val gems: Long,
    val tokens: Long,
)

data class SeasonalMilestoneDef(
    val step: Int,
    val pointsNeeded: Int,
    val title: String,
    val resource: ResourceType,
    val amount: Long,
)

data class PlayerStats(
    val battlesWon: Int = 0,
    val battlesLost: Int = 0,
    val totalStars: Int = 0,
    val warStars: Int = 0,
    val buildingsUpgraded: Int = 0,
    val troopsTrained: Int = 0,
    val goldLooted: Long = 0L,
    val elixirLooted: Long = 0L,
    val darkLooted: Long = 0L,
    val obstaclesCleared: Int = 0,
    val wallsPlaced: Int = 0,
    val defensesDestroyed: Int = 0,
    val spellsCast: Int = 0,
    val donationsSent: Int = 0,
    val clanMessagesSent: Int = 0,
    val maxTrophies: Int = 1000,
)

data class GameSettings(
    val musicVolume: Float = 0.55f,
    val sfxVolume: Float = 0.80f,
    val musicMuted: Boolean = false,
    val sfxMuted: Boolean = false,
    val showGrid: Boolean = true,
    val highParticles: Boolean = true,
    val notifications: Boolean = true,
)

data class PlayerState(
    val playerId: String,
    val playerName: String,
    val kingdomName: String,
    val revision: Long = 1L,
    val lastSavedMs: Long = 0L,
    val lastActiveMs: Long = 0L,
    val xp: Int = 0,
    val level: Int = 1,
    val trophies: Int = 1000,
    val shieldUntilMs: Long = 0L,
    val wallet: ResourceWallet = ResourceWallet(),
    val buildings: List<BuildingInstance> = emptyList(),
    val obstacles: List<ObstacleInstance> = emptyList(),
    val army: Map<TroopType, Int> = emptyMap(),
    val spells: Map<SpellType, Int> = emptyMap(),
    val troopLevels: Map<TroopType, Int> = TroopType.entries.associateWith { 1 },
    val trainingQueue: List<TrainingOrder> = emptyList(),
    val claimedAchievements: Set<String> = emptySet(),
    val missionProgress: Map<String, Int> = emptyMap(),
    val claimedMissions: Set<String> = emptySet(),
    val missionDayKey: String = "",
    val dailyLoginStreak: Int = 0,
    val lastDailyClaimDayKey: String = "",
    val seasonPoints: Int = 0,
    val claimedSeasonSteps: Set<Int> = emptySet(),
    val stats: PlayerStats = PlayerStats(),
    val settings: GameSettings = GameSettings(),
    val clanId: String? = null,
    val clanName: String? = null,
    val clanRole: String? = null,
    val defeatedEnemyIds: Set<String> = emptySet(),
    val unlockedNotifications: List<String> = emptyList(),
) {
    val townHallLevel: Int get() = buildings.firstOrNull { it.type == BuildingType.TOWN_HALL }?.level ?: 1
    val labLevel: Int get() = buildings.filter { it.type == BuildingType.LABORATORY }.maxOfOrNull { it.level } ?: 0
    val hasClanCastle: Boolean get() = buildings.any { it.type == BuildingType.CLAN_CASTLE }
    val builderCount: Int get() = max(1, buildings.count { it.type == BuildingType.BUILDER_HUT })
    fun busyBuilders(nowMs: Long): Int = buildings.count { it.isUpgrading(nowMs) }
    fun freeBuilders(nowMs: Long): Int = max(0, builderCount - busyBuilders(nowMs))
    fun clampTroopLevel(type: TroopType): Int = min(10, max(1, troopLevels[type] ?: 1))
}

enum class EnemyDifficulty(val label: String, val color: Int, val trophyReward: Int) {
    NOVICE("Novice", 0xFF4AD97A.toInt(), 18),
    VETERAN("Veteran", 0xFF4BA8FF.toInt(), 26),
    WARLORD("Warlord", 0xFFFFAA33.toInt(), 36),
    EMPEROR("Emperor", 0xFFFF5A67.toInt(), 48),
}

data class EnemyKingdom(
    val id: String,
    val name: String,
    val commander: String,
    val difficulty: EnemyDifficulty,
    val townHallLevel: Int,
    val trophyValue: Int,
    val lootGold: Long,
    val lootElixir: Long,
    val lootDark: Long,
    val strategyNote: String,
    val buildings: List<BuildingInstance>,
    val isOnlineBase: Boolean = false,
)
