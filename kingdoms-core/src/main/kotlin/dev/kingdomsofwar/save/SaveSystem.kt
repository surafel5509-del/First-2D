package dev.kingdomsofwar.save

import dev.kingdomsofwar.data.*
import dev.kingdomsofwar.sim.BuildingSystem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Versioned, integrity-checked atomic local save system.
 * Uses SHA-256 envelope digests to detect accidental corruption or naive save tampering,
 * plus .bak rotation so progress is never lost on crashes or low-storage interruptions.
 */
object SaveSystem {
    const val FORMAT_VERSION = 1
    private const val SALT = "kow-save-integrity-v1:" // Not a secret; catches accidental/naive edits. Server always re-validates online state.

    data class LoadResult(val state: PlayerState, val integrityOk: Boolean, val fromBackup: Boolean, val message: String = "")

    fun digest(payload: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest((SALT + payload).toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) sb.append(String.format("%02x", b))
        return sb.toString()
    }

    fun encode(state: PlayerState): String {
        val payload = encodePayload(state).toString()
        return JSONObject().apply {
            put("version", FORMAT_VERSION)
            put("savedAt", state.lastSavedMs)
            put("sha256", digest(payload))
            put("payload", payload)
        }.toString(2)
    }

    fun decode(envelopeText: String): LoadResult {
        val root = JSONObject(envelopeText)
        val version = root.getInt("version")
        require(version in 1..FORMAT_VERSION) { "Unsupported save version: $version" }
        val payload = root.getString("payload")
        val expected = root.getString("sha256")
        val actual = digest(payload)
        val ok = expected == actual
        val state = decodePayload(JSONObject(payload))
        return LoadResult(state, ok, false, if (ok) "" else "Save checksum mismatch — local integrity warning.")
    }

    fun saveToFile(file: File, state: PlayerState): Boolean = runCatching {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        val bak = File(file.parentFile, "${file.name}.bak")
        val encoded = encode(state)
        tmp.writeText(encoded, Charsets.UTF_8)
        if (file.exists() && file.length() > 0L) {
            file.copyTo(bak, overwrite = true)
        }
        if (!tmp.renameTo(file)) {
            file.writeText(encoded, Charsets.UTF_8)
            tmp.delete()
        }
        true
    }.getOrDefault(false)

    fun loadFromFile(file: File, nowMs: Long = System.currentTimeMillis()): LoadResult {
        if (file.isFile && file.length() > 0L) {
            runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrNull()?.let { res ->
                if (res.integrityOk) return res
            }
        }
        val bak = File(file.parentFile, "${file.name}.bak")
        if (bak.isFile && bak.length() > 0L) {
            runCatching { decode(bak.readText(Charsets.UTF_8)) }.getOrNull()?.let { res ->
                return res.copy(fromBackup = true, message = "Restored backup save.")
            }
        }
        return LoadResult(BuildingSystem.createStarterKingdom(nowMs = nowMs), true, false, "Created new kingdom.")
    }

    fun encodePayload(s: PlayerState): JSONObject = JSONObject().apply {
        put("playerId", s.playerId)
        put("playerName", s.playerName)
        put("kingdomName", s.kingdomName)
        put("revision", s.revision)
        put("lastSavedMs", s.lastSavedMs)
        put("lastActiveMs", s.lastActiveMs)
        put("xp", s.xp)
        put("level", s.level)
        put("trophies", s.trophies)
        put("shieldUntilMs", s.shieldUntilMs)
        put("wallet", JSONObject().apply {
            put("gold", s.wallet.gold)
            put("elixir", s.wallet.elixir)
            put("darkElixir", s.wallet.darkElixir)
            put("gems", s.wallet.gems)
            put("builderTokens", s.wallet.builderTokens)
        })
        put("buildings", JSONArray().apply {
            s.buildings.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id); put("type", b.type.name); put("level", b.level)
                    put("x", b.gridX); put("y", b.gridY)
                    put("upgradeFinishAtMs", b.upgradeFinishAtMs)
                    put("lastCollectMs", b.lastCollectMs)
                    put("storedResource", b.storedResource)
                    if (b.isInitialBuild) put("isInitialBuild", true)
                })
            }
        })
        put("obstacles", JSONArray().apply {
            s.obstacles.forEach { o ->
                put(JSONObject().apply {
                    put("id", o.id); put("kind", o.kind); put("x", o.gridX); put("y", o.gridY); put("size", o.sizeTiles)
                })
            }
        })
        put("army", JSONObject().apply { s.army.forEach { (k, v) -> put(k.name, v) } })
        put("spells", JSONObject().apply { s.spells.forEach { (k, v) -> put(k.name, v) } })
        put("troopLevels", JSONObject().apply { s.troopLevels.forEach { (k, v) -> put(k.name, v) } })
        put("queue", JSONArray().apply {
            s.trainingQueue.forEach { q ->
                put(JSONObject().apply {
                    put("id", q.id); put("troop", q.troop.name); put("count", q.count)
                    put("startedAtMs", q.startedAtMs); put("finishAtMs", q.finishAtMs)
                })
            }
        })
        put("claimedAchievements", JSONArray(s.claimedAchievements.toList()))
        put("missionProgress", JSONObject().apply { s.missionProgress.forEach { (k, v) -> put(k, v) } })
        put("claimedMissions", JSONArray(s.claimedMissions.toList()))
        put("missionDayKey", s.missionDayKey)
        put("dailyLoginStreak", s.dailyLoginStreak)
        put("lastDailyClaimDayKey", s.lastDailyClaimDayKey)
        put("seasonPoints", s.seasonPoints)
        put("claimedSeasonSteps", JSONArray(s.claimedSeasonSteps.toList()))
        put("stats", JSONObject().apply {
            put("battlesWon", s.stats.battlesWon); put("battlesLost", s.stats.battlesLost)
            put("totalStars", s.stats.totalStars); put("warStars", s.stats.warStars)
            put("buildingsUpgraded", s.stats.buildingsUpgraded); put("troopsTrained", s.stats.troopsTrained)
            put("goldLooted", s.stats.goldLooted); put("elixirLooted", s.stats.elixirLooted)
            put("darkLooted", s.stats.darkLooted); put("obstaclesCleared", s.stats.obstaclesCleared)
            put("wallsPlaced", s.stats.wallsPlaced); put("defensesDestroyed", s.stats.defensesDestroyed)
            put("spellsCast", s.stats.spellsCast); put("donationsSent", s.stats.donationsSent)
            put("clanMessagesSent", s.stats.clanMessagesSent); put("maxTrophies", s.stats.maxTrophies)
        })
        put("settings", JSONObject().apply {
            put("musicVolume", s.settings.musicVolume.toDouble())
            put("sfxVolume", s.settings.sfxVolume.toDouble())
            put("musicMuted", s.settings.musicMuted)
            put("sfxMuted", s.settings.sfxMuted)
            put("showGrid", s.settings.showGrid)
            put("highParticles", s.settings.highParticles)
            put("notifications", s.settings.notifications)
        })
        s.clanId?.let { put("clanId", it) }
        s.clanName?.let { put("clanName", it) }
        s.clanRole?.let { put("clanRole", it) }
        put("defeatedEnemyIds", JSONArray(s.defeatedEnemyIds.toList()))
    }

    fun decodePayload(o: JSONObject): PlayerState {
        val wObj = o.getJSONObject("wallet")
        val wallet = ResourceWallet(
            gold = wObj.optLong("gold", 2500L).coerceIn(0L, 99_999_999L),
            elixir = wObj.optLong("elixir", 2500L).coerceIn(0L, 99_999_999L),
            darkElixir = wObj.optLong("darkElixir", 100L).coerceIn(0L, 9_999_999L),
            gems = wObj.optLong("gems", 250L).coerceIn(0L, 999_999L),
            builderTokens = wObj.optLong("builderTokens", 5L).coerceIn(0L, 9_999L),
        )
        val bArr = o.getJSONArray("buildings")
        val buildings = (0 until bArr.length()).mapNotNull { i ->
            val b = bArr.getJSONObject(i)
            val type = runCatching { BuildingType.valueOf(b.getString("type")) }.getOrNull() ?: return@mapNotNull null
            BuildingInstance(
                id = b.getString("id"),
                type = type,
                level = b.getInt("level").coerceIn(1, type.maxLevel),
                gridX = b.getInt("x").coerceIn(0, 31),
                gridY = b.getInt("y").coerceIn(0, 31),
                upgradeFinishAtMs = b.optLong("upgradeFinishAtMs", 0L),
                lastCollectMs = b.optLong("lastCollectMs", 0L),
                storedResource = b.optLong("storedResource", 0L).coerceAtLeast(0L),
                isInitialBuild = b.optBoolean("isInitialBuild", false),
            )
        }
        val oArr = o.optJSONArray("obstacles")
        val obstacles = if (oArr == null) emptyList() else (0 until oArr.length()).map { i ->
            val ob = oArr.getJSONObject(i)
            ObstacleInstance(ob.getString("id"), ob.getString("kind"), ob.getInt("x"), ob.getInt("y"), ob.optInt("size", 1))
        }
        val army = mutableMapOf<TroopType, Int>()
        o.optJSONObject("army")?.let { ao ->
            for (t in TroopType.entries) {
                val c = ao.optInt(t.name, 0).coerceIn(0, 500)
                if (c > 0) army[t] = c
            }
        }
        val spells = mutableMapOf<SpellType, Int>()
        o.optJSONObject("spells")?.let { so ->
            for (s in SpellType.entries) {
                val c = so.optInt(s.name, 0).coerceIn(0, 30)
                if (c > 0) spells[s] = c
            }
        }
        val troopLevels = mutableMapOf<TroopType, Int>()
        val tlObj = o.optJSONObject("troopLevels")
        for (t in TroopType.entries) {
            troopLevels[t] = (tlObj?.optInt(t.name, 1) ?: 1).coerceIn(1, 10)
        }
        val qArr = o.optJSONArray("queue")
        val queue = if (qArr == null) emptyList() else (0 until qArr.length()).mapNotNull { i ->
            val q = qArr.getJSONObject(i)
            val troop = runCatching { TroopType.valueOf(q.getString("troop")) }.getOrNull() ?: return@mapNotNull null
            TrainingOrder(q.getString("id"), troop, q.getInt("count").coerceIn(1, 20),
                q.optLong("startedAtMs", 0L), q.optLong("finishAtMs", 0L))
        }
        val claimedAch = mutableSetOf<String>()
        o.optJSONArray("claimedAchievements")?.let { arr -> for (i in 0 until arr.length()) claimedAch += arr.getString(i) }
        val missProg = mutableMapOf<String, Int>()
        o.optJSONObject("missionProgress")?.let { mp ->
            for (k in mp.keys()) missProg[k] = mp.optInt(k, 0).coerceAtLeast(0)
        }
        val claimedMiss = mutableSetOf<String>()
        o.optJSONArray("claimedMissions")?.let { arr -> for (i in 0 until arr.length()) claimedMiss += arr.getString(i) }
        val claimedSeason = mutableSetOf<Int>()
        o.optJSONArray("claimedSeasonSteps")?.let { arr -> for (i in 0 until arr.length()) claimedSeason += arr.getInt(i) }
        val defeated = mutableSetOf<String>()
        o.optJSONArray("defeatedEnemyIds")?.let { arr -> for (i in 0 until arr.length()) defeated += arr.getString(i) }
        val stObj = o.optJSONObject("stats")
        val stats = if (stObj == null) PlayerStats() else PlayerStats(
            battlesWon = stObj.optInt("battlesWon", 0),
            battlesLost = stObj.optInt("battlesLost", 0),
            totalStars = stObj.optInt("totalStars", 0),
            warStars = stObj.optInt("warStars", 0),
            buildingsUpgraded = stObj.optInt("buildingsUpgraded", 0),
            troopsTrained = stObj.optInt("troopsTrained", 0),
            goldLooted = stObj.optLong("goldLooted", 0L),
            elixirLooted = stObj.optLong("elixirLooted", 0L),
            darkLooted = stObj.optLong("darkLooted", 0L),
            obstaclesCleared = stObj.optInt("obstaclesCleared", 0),
            wallsPlaced = stObj.optInt("wallsPlaced", 0),
            defensesDestroyed = stObj.optInt("defensesDestroyed", 0),
            spellsCast = stObj.optInt("spellsCast", 0),
            donationsSent = stObj.optInt("donationsSent", 0),
            clanMessagesSent = stObj.optInt("clanMessagesSent", 0),
            maxTrophies = stObj.optInt("maxTrophies", 1000),
        )
        val setObj = o.optJSONObject("settings")
        val settings = if (setObj == null) GameSettings() else GameSettings(
            musicVolume = setObj.optDouble("musicVolume", 0.55).toFloat().coerceIn(0f, 1f),
            sfxVolume = setObj.optDouble("sfxVolume", 0.80).toFloat().coerceIn(0f, 1f),
            musicMuted = setObj.optBoolean("musicMuted", false),
            sfxMuted = setObj.optBoolean("sfxMuted", false),
            showGrid = setObj.optBoolean("showGrid", true),
            highParticles = setObj.optBoolean("highParticles", true),
            notifications = setObj.optBoolean("notifications", true),
        )
        return PlayerState(
            playerId = o.getString("playerId"),
            playerName = o.optString("playerName", "Commander").take(24),
            kingdomName = o.optString("kingdomName", "Commander's Realm").take(36),
            revision = o.optLong("revision", 1L),
            lastSavedMs = o.optLong("lastSavedMs", 0L),
            lastActiveMs = o.optLong("lastActiveMs", 0L),
            xp = o.optInt("xp", 0).coerceAtLeast(0),
            level = o.optInt("level", 1).coerceIn(1, 100),
            trophies = o.optInt("trophies", 1000).coerceAtLeast(0),
            shieldUntilMs = o.optLong("shieldUntilMs", 0L),
            wallet = wallet,
            buildings = buildings,
            obstacles = obstacles,
            army = army,
            spells = spells,
            troopLevels = troopLevels,
            trainingQueue = queue,
            claimedAchievements = claimedAch,
            missionProgress = missProg,
            claimedMissions = claimedMiss,
            missionDayKey = o.optString("missionDayKey", ""),
            dailyLoginStreak = o.optInt("dailyLoginStreak", 0).coerceIn(0, 7),
            lastDailyClaimDayKey = o.optString("lastDailyClaimDayKey", ""),
            seasonPoints = o.optInt("seasonPoints", 0).coerceAtLeast(0),
            claimedSeasonSteps = claimedSeason,
            stats = stats,
            settings = settings,
            clanId = if (o.has("clanId")) o.getString("clanId") else null,
            clanName = if (o.has("clanName")) o.getString("clanName") else null,
            clanRole = if (o.has("clanRole")) o.getString("clanRole") else null,
            defeatedEnemyIds = defeated,
        )
    }
}
