package dev.kingdomsofwar.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Central game balance and progression tables.
 * Loads validated overrides from JSON (assets/game_data.json) with deterministic built-in defaults
 * so both Android runtime and headless JVM tests share identical, tamper-resistant curves.
 */
object GameData {
    private var buildingTables: Map<BuildingType, List<BuildingLevelStats>> = buildDefaultBuildings()
    private var troopTables: Map<TroopType, List<TroopLevelStats>> = buildDefaultTroops()

    @Volatile
    var loadedFromJson: Boolean = false
        private set

    fun buildingStats(type: BuildingType, level: Int): BuildingLevelStats {
        val table = buildingTables.getValue(type)
        return table[level.coerceIn(1, table.size) - 1]
    }

    fun buildingMaxCount(type: BuildingType, townHallLevel: Int): Int {
        val th = townHallLevel.coerceIn(1, 10)
        return when (type) {
            BuildingType.TOWN_HALL -> 1
            BuildingType.CLAN_CASTLE -> 1
            BuildingType.LABORATORY -> if (th >= 2) 1 else 0
            BuildingType.SPELL_FACTORY -> if (th >= 3) 1 else 0
            BuildingType.ADVANCED_BARRACKS -> if (th >= 3) 1 else 0
            BuildingType.TRAINING_CENTER -> if (th >= 2) 1 else 0
            BuildingType.DARK_EXTRACTOR -> if (th >= 4) 2 else if (th >= 2) 1 else 0
            BuildingType.BUILDER_HUT -> 5
            BuildingType.GOLD_MINE -> (2 + (th - 1) / 2).coerceAtMost(6)
            BuildingType.ELIXIR_COLLECTOR -> (2 + (th - 1) / 2).coerceAtMost(6)
            BuildingType.GOLD_STORAGE -> (1 + (th + 1) / 3).coerceAtMost(4)
            BuildingType.ELIXIR_STORAGE -> (1 + (th + 1) / 3).coerceAtMost(4)
            BuildingType.BARRACKS -> (1 + th / 3).coerceAtMost(4)
            BuildingType.ARMY_CAMP -> (1 + th / 3).coerceAtMost(4)
            BuildingType.CANNON -> (2 + (th - 1) / 2).coerceAtMost(6)
            BuildingType.ARCHER_TOWER -> (1 + th / 2).coerceAtMost(6)
            BuildingType.MORTAR -> if (th >= 2) (1 + th / 3).coerceAtMost(4) else 0
            BuildingType.WIZARD_TOWER -> if (th >= 3) (1 + (th - 1) / 3).coerceAtMost(4) else 0
            BuildingType.AIR_DEFENSE -> if (th >= 2) (1 + th / 3).coerceAtMost(4) else 0
            BuildingType.HIDDEN_TRAP -> (2 + th).coerceAtMost(12)
            BuildingType.WALL -> (16 + th * 14).coerceAtMost(150)
        }
    }

    fun troopStats(type: TroopType, level: Int): TroopLevelStats {
        val table = troopTables.getValue(type)
        return table[level.coerceIn(1, table.size) - 1]
    }

    fun spellPower(type: SpellType, labLevel: Int): Float {
        val scale = 1f + (labLevel.coerceAtLeast(1) - 1) * 0.14f
        return when (type) {
            SpellType.HEAL -> 62f * scale      // HP per second
            SpellType.FURY -> 1.45f            // DPS multiplier
            SpellType.STORM -> 280f * scale    // instant burst damage
            SpellType.FROST -> 1f              // freezes defenses
        }
    }

    fun xpForLevel(level: Int): Int = 80 + (level - 1) * 65 + ((level - 1) * (level - 1)) * 12

    fun loadJson(stream: InputStream) {
        val text = stream.bufferedReader().use { it.readText() }
        val root = JSONObject(text)
        require(root.getInt("version") >= 1) { "Unsupported game_data version" }
        val bOverride = mutableMapOf<BuildingType, List<BuildingLevelStats>>()
        val bObj = root.optJSONObject("buildings")
        if (bObj != null) {
            for (type in BuildingType.entries) {
                val arr = bObj.optJSONArray(type.name) ?: continue
                val list = ArrayList<BuildingLevelStats>(arr.length())
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    list += BuildingLevelStats(
                        level = item.getInt("level"),
                        cost = item.getLong("cost").coerceAtLeast(0L),
                        costResource = ResourceType.valueOf(item.getString("costResource")),
                        buildSeconds = item.getInt("buildSeconds").coerceAtLeast(0),
                        maxHp = item.getInt("maxHp").coerceAtLeast(10),
                        minTownHall = item.getInt("minTownHall").coerceIn(1, 10),
                        productionPerHour = item.optInt("productionPerHour", 0),
                        storageCap = item.optLong("storageCap", 0L),
                        dps = item.optInt("dps", 0),
                        housing = item.optInt("housing", 0),
                        spellCap = item.optInt("spellCap", 0),
                        speedBonusPct = item.optInt("speedBonusPct", 0),
                    )
                }
                if (list.isNotEmpty()) bOverride[type] = list
            }
        }
        if (bOverride.isNotEmpty()) {
            buildingTables = buildingTables + bOverride
        }
        val tOverride = mutableMapOf<TroopType, List<TroopLevelStats>>()
        val tObj = root.optJSONObject("troops")
        if (tObj != null) {
            for (type in TroopType.entries) {
                val arr = tObj.optJSONArray(type.name) ?: continue
                val list = ArrayList<TroopLevelStats>(arr.length())
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    list += TroopLevelStats(
                        level = item.getInt("level"),
                        hp = item.getInt("hp").coerceAtLeast(10),
                        dps = item.getInt("dps").coerceAtLeast(1),
                        trainCost = item.getLong("trainCost").coerceAtLeast(1L),
                        upgradeCost = item.getLong("upgradeCost").coerceAtLeast(10L),
                        upgradeResource = ResourceType.valueOf(item.getString("upgradeResource")),
                        upgradeSeconds = item.getInt("upgradeSeconds").coerceAtLeast(1),
                        minLabLevel = item.getInt("minLabLevel").coerceIn(1, 10),
                    )
                }
                if (list.isNotEmpty()) tOverride[type] = list
            }
        }
        if (tOverride.isNotEmpty()) {
            troopTables = troopTables + tOverride
        }
        loadedFromJson = true
    }

    fun exportJson(): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("title", "Kingdoms of War")
        val bObj = JSONObject()
        for ((type, levels) in buildingTables) {
            val arr = JSONArray()
            for (s in levels) {
                arr.put(JSONObject().apply {
                    put("level", s.level)
                    put("cost", s.cost)
                    put("costResource", s.costResource.name)
                    put("buildSeconds", s.buildSeconds)
                    put("maxHp", s.maxHp)
                    put("minTownHall", s.minTownHall)
                    if (s.productionPerHour > 0) put("productionPerHour", s.productionPerHour)
                    if (s.storageCap > 0) put("storageCap", s.storageCap)
                    if (s.dps > 0) put("dps", s.dps)
                    if (s.housing > 0) put("housing", s.housing)
                    if (s.spellCap > 0) put("spellCap", s.spellCap)
                    if (s.speedBonusPct > 0) put("speedBonusPct", s.speedBonusPct)
                })
            }
            bObj.put(type.name, arr)
        }
        root.put("buildings", bObj)
        val tObj = JSONObject()
        for ((type, levels) in troopTables) {
            val arr = JSONArray()
            for (s in levels) {
                arr.put(JSONObject().apply {
                    put("level", s.level)
                    put("hp", s.hp)
                    put("dps", s.dps)
                    put("trainCost", s.trainCost)
                    put("upgradeCost", s.upgradeCost)
                    put("upgradeResource", s.upgradeResource.name)
                    put("upgradeSeconds", s.upgradeSeconds)
                    put("minLabLevel", s.minLabLevel)
                })
            }
            tObj.put(type.name, arr)
        }
        root.put("troops", tObj)
        return root.toString(2)
    }

    val achievements: List<AchievementDef> = listOf(
        AchievementDef("first_win", "First Conquest", "Win 1 battle against an enemy kingdom.", 1, ResourceType.GEMS, 25, 60),
        AchievementDef("five_wins", "Rising Warlord", "Win 5 battles.", 5, ResourceType.GEMS, 60, 140),
        AchievementDef("twenty_wins", "Conqueror of Realms", "Win 20 battles.", 20, ResourceType.GEMS, 150, 320),
        AchievementDef("stars_10", "Star Seeker", "Earn 10 total battle stars.", 10, ResourceType.BUILDER_TOKENS, 3, 100),
        AchievementDef("stars_30", "Radiant Banner", "Earn 30 total battle stars.", 30, ResourceType.GEMS, 120, 260),
        AchievementDef("builder_5", "Royal Architect", "Complete 5 building upgrades.", 5, ResourceType.BUILDER_TOKENS, 2, 90),
        AchievementDef("builder_20", "Grand Mason", "Complete 20 building upgrades.", 20, ResourceType.GEMS, 90, 240),
        AchievementDef("army_50", "Muster the Host", "Train 50 troops across your barracks.", 50, ResourceType.ELIXIR, 2500, 110),
        AchievementDef("army_250", "Legion Commander", "Train 250 troops.", 250, ResourceType.GEMS, 100, 280),
        AchievementDef("loot_10k", "Treasury Raider", "Plunder 10,000 Gold in battles.", 10_000, ResourceType.GOLD, 3000, 120),
        AchievementDef("th_3", "Stone Citadel", "Upgrade Town Hall to level 3.", 3, ResourceType.GEMS, 50, 150),
        AchievementDef("th_6", "Iron Sovereign", "Upgrade Town Hall to level 6.", 6, ResourceType.GEMS, 150, 350),
        AchievementDef("walls_25", "Fortified Border", "Place 25 defensive wall segments.", 25, ResourceType.GOLD, 2200, 100),
        AchievementDef("clear_5", "Woodland Warden", "Clear 5 forest obstacles.", 5, ResourceType.GEMS, 30, 80),
        AchievementDef("clan_hero", "Oathbound Ally", "Donate troops or post in Clan Chat 3 times.", 3, ResourceType.BUILDER_TOKENS, 3, 120),
    )

    val dailyMissions: List<MissionDef> = listOf(
        MissionDef("m_win_1", "Daily Skirmish", "Win 1 battle today.", 1, 900, 900, 15, 1, 60),
        MissionDef("m_stars_3", "Flawless Strike", "Earn 3 stars in battles today.", 3, 1400, 1200, 20, 1, 90),
        MissionDef("m_train_12", "Call to Arms", "Train 12 troops.", 12, 600, 800, 10, 0, 50),
        MissionDef("m_upgrade_1", "Kingdom Growth", "Start or finish 1 building upgrade.", 1, 800, 800, 10, 1, 70),
        MissionDef("m_def_4", "Siege Breaker", "Destroy 4 enemy defenses in battle.", 4, 1000, 1000, 15, 0, 80),
        MissionDef("m_spell_2", "Arcane Tactician", "Cast 2 spells during battle.", 2, 750, 950, 12, 1, 65),
    )

    val dailyRewards: List<DailyRewardDef> = listOf(
        DailyRewardDef(1, 1000, 1000, 20, 15, 1),
        DailyRewardDef(2, 1400, 1400, 35, 20, 1),
        DailyRewardDef(3, 1800, 1800, 50, 25, 2),
        DailyRewardDef(4, 2400, 2400, 75, 35, 2),
        DailyRewardDef(5, 3000, 3000, 100, 45, 3),
        DailyRewardDef(6, 4000, 4000, 140, 60, 3),
        DailyRewardDef(7, 6500, 6500, 220, 120, 5),
    )

    const val SEASON_TITLE = "Crimson Solstice"
    val seasonalTrack: List<SeasonalMilestoneDef> = listOf(
        SeasonalMilestoneDef(1, 50, "Vanguard Chest", ResourceType.GOLD, 2500),
        SeasonalMilestoneDef(2, 120, "Arcane Flask", ResourceType.ELIXIR, 2500),
        SeasonalMilestoneDef(3, 220, "Builder Satchel", ResourceType.BUILDER_TOKENS, 3),
        SeasonalMilestoneDef(4, 340, "Shadow Essence", ResourceType.DARK_ELIXIR, 180),
        SeasonalMilestoneDef(5, 480, "Solstice Emerald", ResourceType.GEMS, 100),
        SeasonalMilestoneDef(6, 650, "Royal War Hoard", ResourceType.GOLD, 8000),
        SeasonalMilestoneDef(7, 850, "Emperor's Seal", ResourceType.GEMS, 200),
    )

    private fun buildDefaultBuildings(): Map<BuildingType, List<BuildingLevelStats>> {
        val map = LinkedHashMap<BuildingType, List<BuildingLevelStats>>()
        for (type in BuildingType.entries) {
            val levels = (1..type.maxLevel).map { lv ->
                val thReq = if (type == BuildingType.TOWN_HALL) lv else ((lv + 1) / 2).coerceIn(1, 10)
                val curve = 1.62.pow(lv - 1)
                val hpCurve = 1.28.pow(lv - 1)
                val timeSec = when {
                    type == BuildingType.WALL -> 0
                    type == BuildingType.BUILDER_HUT -> 0
                    lv == 1 -> 12
                    else -> (18 * 1.48.pow(lv - 1)).roundToInt().coerceAtMost(7200)
                }
                when (type) {
                    BuildingType.GOLD_MINE -> BuildingLevelStats(lv, (180 * curve).roundToLong(), ResourceType.ELIXIR,
                        timeSec, (260 * hpCurve).roundToInt(), thReq, productionPerHour = (260 * 1.38.pow(lv - 1)).roundToInt())
                    BuildingType.ELIXIR_COLLECTOR -> BuildingLevelStats(lv, (180 * curve).roundToLong(), ResourceType.GOLD,
                        timeSec, (260 * hpCurve).roundToInt(), thReq, productionPerHour = (260 * 1.38.pow(lv - 1)).roundToInt())
                    BuildingType.DARK_EXTRACTOR -> BuildingLevelStats(lv, (420 * curve).roundToLong(), ResourceType.ELIXIR,
                        timeSec, (340 * hpCurve).roundToInt(), (thReq + 1).coerceAtMost(10),
                        productionPerHour = (24 * 1.34.pow(lv - 1)).roundToInt())
                    BuildingType.GOLD_STORAGE -> BuildingLevelStats(lv, (220 * curve).roundToLong(), ResourceType.ELIXIR,
                        timeSec, (480 * hpCurve).roundToInt(), thReq, storageCap = (3500 * 1.65.pow(lv - 1)).roundToLong())
                    BuildingType.ELIXIR_STORAGE -> BuildingLevelStats(lv, (220 * curve).roundToLong(), ResourceType.GOLD,
                        timeSec, (480 * hpCurve).roundToInt(), thReq, storageCap = (3500 * 1.65.pow(lv - 1)).roundToLong())
                    BuildingType.BARRACKS -> BuildingLevelStats(lv, (260 * curve).roundToLong(), ResourceType.ELIXIR,
                        timeSec, (320 * hpCurve).roundToInt(), thReq, speedBonusPct = (lv - 1) * 8)
                    BuildingType.ADVANCED_BARRACKS -> BuildingLevelStats(lv, (520 * curve).roundToLong(), ResourceType.ELIXIR,
                        timeSec, (380 * hpCurve).roundToInt(), (thReq + 1).coerceAtMost(10), speedBonusPct = (lv - 1) * 8)
                    BuildingType.ARMY_CAMP -> BuildingLevelStats(lv, (280 * curve).roundToLong(), ResourceType.ELIXIR,
                        timeSec, (300 * hpCurve).roundToInt(), thReq, housing = 20 + (lv - 1) * 8)
                    BuildingType.SPELL_FACTORY -> BuildingLevelStats(lv, (460 * curve).roundToLong(), ResourceType.ELIXIR,
                        timeSec, (340 * hpCurve).roundToInt(), (thReq + 1).coerceAtMost(10), spellCap = 2 + (lv + 1) / 2)
                    BuildingType.TRAINING_CENTER -> BuildingLevelStats(lv, (340 * curve).roundToLong(), ResourceType.GOLD,
                        timeSec, (360 * hpCurve).roundToInt(), thReq, speedBonusPct = 10 + (lv - 1) * 7)
                    BuildingType.ARCHER_TOWER -> BuildingLevelStats(lv, (240 * curve).roundToLong(), ResourceType.GOLD,
                        timeSec, (380 * hpCurve).roundToInt(), thReq, dps = (20 * 1.24.pow(lv - 1)).roundToInt())
                    BuildingType.CANNON -> BuildingLevelStats(lv, (210 * curve).roundToLong(), ResourceType.GOLD,
                        timeSec, (430 * hpCurve).roundToInt(), thReq, dps = (24 * 1.25.pow(lv - 1)).roundToInt())
                    BuildingType.MORTAR -> BuildingLevelStats(lv, (420 * curve).roundToLong(), ResourceType.GOLD,
                        timeSec, (400 * hpCurve).roundToInt(), (thReq + 1).coerceAtMost(10), dps = (18 * 1.24.pow(lv - 1)).roundToInt())
                    BuildingType.WIZARD_TOWER -> BuildingLevelStats(lv, (520 * curve).roundToLong(), ResourceType.GOLD,
                        timeSec, (460 * hpCurve).roundToInt(), (thReq + 1).coerceAtMost(10), dps = (26 * 1.23.pow(lv - 1)).roundToInt())
                    BuildingType.AIR_DEFENSE -> BuildingLevelStats(lv, (480 * curve).roundToLong(), ResourceType.GOLD,
                        timeSec, (520 * hpCurve).roundToInt(), (thReq + 1).coerceAtMost(10), dps = (48 * 1.26.pow(lv - 1)).roundToInt())
                    BuildingType.HIDDEN_TRAP -> BuildingLevelStats(lv, (120 * curve).roundToLong(), ResourceType.GOLD,
                        timeSec, 60, thReq, dps = (68 * 1.28.pow(lv - 1)).roundToInt())
                    BuildingType.WALL -> BuildingLevelStats(lv, (45 * 1.58.pow(lv - 1)).roundToLong(), ResourceType.GOLD,
                        0, (240 * 1.38.pow(lv - 1)).roundToInt(), thReq)
                    BuildingType.TOWN_HALL -> BuildingLevelStats(lv, (600 * 1.72.pow(lv - 1)).roundToLong(), ResourceType.GOLD,
                        timeSec, (1200 * 1.32.pow(lv - 1)).roundToInt(), lv,
                        storageCap = (4500 * 1.6.pow(lv - 1)).roundToLong())
                    BuildingType.CLAN_CASTLE -> BuildingLevelStats(lv, (450 * curve).roundToLong(), ResourceType.GOLD,
                        timeSec, (720 * hpCurve).roundToInt(), thReq, housing = 10 + (lv - 1) * 5)
                    BuildingType.BUILDER_HUT -> BuildingLevelStats(lv, (100L * lv * lv).coerceAtLeast(100L), ResourceType.GEMS,
                        0, 220 + lv * 40, 1)
                    BuildingType.LABORATORY -> BuildingLevelStats(lv, (400 * curve).roundToLong(), ResourceType.ELIXIR,
                        timeSec, (440 * hpCurve).roundToInt(), (thReq + 1).coerceAtMost(10))
                }
            }
            map[type] = levels
        }
        return map
    }

    private fun buildDefaultTroops(): Map<TroopType, List<TroopLevelStats>> {
        data class Base(val hp: Int, val dps: Int, val cost: Long, val upg: Long)
        val bases = mapOf(
            TroopType.SWORDSMAN to Base(95, 18, 25, 450),
            TroopType.ARCHER to Base(52, 22, 35, 520),
            TroopType.GIANT to Base(360, 26, 120, 750),
            TroopType.MAGE to Base(92, 54, 150, 900),
            TroopType.HEALER to Base(240, 38, 260, 1200),
            TroopType.DRAGON to Base(680, 98, 420, 1600),
            TroopType.GOBLIN to Base(46, 20, 22, 420),
            TroopType.GOLEM to Base(1250, 42, 48, 120),
            TroopType.ASSASSIN to Base(185, 86, 30, 95),
            TroopType.ROYAL_KNIGHT to Base(560, 74, 42, 130),
        )
        val map = LinkedHashMap<TroopType, List<TroopLevelStats>>()
        for (t in TroopType.entries) {
            val b = bases.getValue(t)
            map[t] = (1..10).map { lv ->
                TroopLevelStats(
                    level = lv,
                    hp = (b.hp * 1.18.pow(lv - 1)).roundToInt(),
                    dps = (b.dps * 1.17.pow(lv - 1)).roundToInt(),
                    trainCost = (b.cost * 1.10.pow(lv - 1)).roundToLong(),
                    upgradeCost = (b.upg * 1.52.pow(lv - 1)).roundToLong(),
                    upgradeResource = if (t.costResource == ResourceType.DARK_ELIXIR) ResourceType.DARK_ELIXIR else ResourceType.ELIXIR,
                    upgradeSeconds = (20 * 1.4.pow(lv - 1)).roundToInt().coerceAtMost(3600),
                    minLabLevel = lv.coerceIn(1, 10),
                )
            }
        }
        return map
    }
}
