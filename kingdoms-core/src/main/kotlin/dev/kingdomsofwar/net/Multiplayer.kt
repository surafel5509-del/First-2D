package dev.kingdomsofwar.net

import dev.kingdomsofwar.data.PlayerState
import dev.kingdomsofwar.data.TroopType
import dev.kingdomsofwar.save.SaveSystem
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Only the public Supabase project URL and publishable/anon key may ever be passed here.
 * When empty, the game automatically enters clearly labeled LOCAL DEV MODE and never pretends
 * offline sandbox actions are live online multiplayer.
 */
data class BackendConfig(
    val supabaseUrl: String = "",
    val publishableKey: String = "",
) {
    val isOnlineConfigured: Boolean
        get() = supabaseUrl.startsWith("https://") && publishableKey.length >= 20
    val modeLabel: String
        get() = if (isOnlineConfigured) "ONLINE (Supabase)" else "LOCAL DEV MODE"
}

data class ClanInfo(
    val id: String,
    val name: String,
    val tag: String,
    val description: String,
    val trophies: Int,
    val members: List<ClanMember>,
    val isLocalSandbox: Boolean,
)

data class ClanMember(
    val playerId: String,
    val name: String,
    val role: String,
    val trophies: Int,
    val townHall: Int,
    val donations: Int,
)

data class ClanMessage(
    val id: String,
    val senderName: String,
    val text: String,
    val timestampMs: Long,
    val isSystem: Boolean = false,
)

data class DonationRequest(
    val id: String,
    val requesterName: String,
    val troopHint: TroopType,
    val received: Int,
    val capacity: Int,
)

data class ClanWarStatus(
    val active: Boolean,
    val enemyClanName: String,
    val ourStars: Int,
    val enemyStars: Int,
    val phaseLabel: String,
    val isLocalSandbox: Boolean,
)

data class LeaderboardEntry(
    val rank: Int,
    val name: String,
    val clanName: String,
    val trophies: Int,
    val townHall: Int,
    val isSelf: Boolean = false,
)

/** Simple client-side token-bucket limiter mirroring the server-side rate-limit policy. */
class RateLimiter(private val maxCalls: Int, private val windowMs: Long) {
    private val timestamps = ArrayDeque<Long>()
    fun allow(nowMs: Long): Boolean {
        while (timestamps.isNotEmpty() && nowMs - timestamps.first() > windowMs) timestamps.removeFirst()
        if (timestamps.size >= maxCalls) return false
        timestamps.addLast(nowMs)
        return true
    }
}

interface MultiplayerService {
    val config: BackendConfig
    val isOnline: Boolean
    val statusBadge: String
    fun loadClans(): List<ClanInfo>
    fun createClan(player: PlayerState, name: String, description: String): Result<ClanInfo>
    fun joinClan(player: PlayerState, clanId: String): Result<ClanInfo>
    fun leaveClan(player: PlayerState): Result<Unit>
    fun chatMessages(clanId: String): List<ClanMessage>
    fun sendMessage(player: PlayerState, clanId: String, text: String): Result<ClanMessage>
    fun donations(clanId: String): List<DonationRequest>
    fun requestTroops(player: PlayerState, clanId: String, troop: TroopType): Result<DonationRequest>
    fun donateTroop(player: PlayerState, clanId: String, reqId: String): Result<DonationRequest>
    fun warStatus(clanId: String): ClanWarStatus
    fun startWar(clanId: String): Result<ClanWarStatus>
    fun playerLeaderboard(player: PlayerState): List<LeaderboardEntry>
    fun clanLeaderboard(playerClan: ClanInfo?): List<LeaderboardEntry>
    fun syncCloudSave(player: PlayerState): Result<String>
}

/**
 * Clearly labeled LOCAL DEV MODE sandbox implementation.
 * Every UI surface marks records from this service as [LOCAL] so players are never misled.
 */
class LocalDevMultiplayerService : MultiplayerService {
    override val config = BackendConfig()
    override val isOnline = false
    override val statusBadge = "LOCAL DEV MODE"

    private val limiter = RateLimiter(12, 10_000L)
    private val clans = mutableListOf(
        ClanInfo("local_clan_1", "Iron Vanguard [LOCAL]", "#VNG01", "Local sandbox guild for testing clan chat & wars.",
            14280, listOf(
                ClanMember("bot_1", "Sir Aldrich", "Leader", 2140, 6, 48),
                ClanMember("bot_2", "Lyra Dawn", "Co-Leader", 1980, 5, 36),
                ClanMember("bot_3", "Bram Iron", "Elder", 1640, 4, 21),
                ClanMember("bot_4", "Mira Vale", "Member", 1320, 3, 12),
            ), true),
        ClanInfo("local_clan_2", "Ember Crown [LOCAL]", "#EMB02", "Demo clan simulating donations and matchmaking.",
            11960, listOf(
                ClanMember("bot_5", "Kaelen", "Leader", 1890, 5, 33),
                ClanMember("bot_6", "Sora Flint", "Elder", 1560, 4, 19),
                ClanMember("bot_7", "Doran", "Member", 1210, 3, 8),
            ), true),
        ClanInfo("local_clan_3", "Emerald Wardens [LOCAL]", "#EMR03", "Practice clan for local war preparation.",
            9840, listOf(
                ClanMember("bot_8", "Rowan", "Leader", 1620, 4, 27),
                ClanMember("bot_9", "Talia", "Member", 1180, 3, 14),
            ), true),
    )

    private val messages = mutableMapOf<String, MutableList<ClanMessage>>()
    private val donationBoard = mutableMapOf<String, MutableList<DonationRequest>>()
    private val wars = mutableMapOf<String, ClanWarStatus>()

    init {
        val now = System.currentTimeMillis()
        for (c in clans) {
            messages[c.id] = mutableListOf(
                ClanMessage(UUID.randomUUID().toString(), "System", "Local dev mode active — chat is stored on this device only.", now - 60000, true),
                ClanMessage(UUID.randomUUID().toString(), c.members.first().name, "Welcome! Try requesting troops or starting a sandbox war.", now - 30000),
            )
            donationBoard[c.id] = mutableListOf(
                DonationRequest("don_${c.id}_1", c.members.last().name, TroopType.GIANT, 1, 5),
                DonationRequest("don_${c.id}_2", c.members.first().name, TroopType.ARCHER, 2, 10),
            )
        }
    }

    override fun loadClans(): List<ClanInfo> = clans.toList()

    override fun createClan(player: PlayerState, name: String, description: String): Result<ClanInfo> {
        val trimmed = name.trim()
        if (trimmed.length < 3 || trimmed.length > 24) return Result.failure(IllegalArgumentException("Clan name must be 3–24 characters."))
        val safeName = if (trimmed.contains("[LOCAL]")) trimmed else "$trimmed [LOCAL]"
        val id = "local_clan_${UUID.randomUUID().toString().take(8)}"
        val tag = "#${trimmed.filter(Char::isLetterOrDigit).take(4).uppercase().padEnd(4, 'X')}"
        val clan = ClanInfo(id, safeName, tag, description.trim().take(120).ifBlank { "Local sandbox clan." },
            player.trophies, listOf(ClanMember(player.playerId, player.playerName, "Leader", player.trophies, player.townHallLevel, 0)), true)
        clans.add(0, clan)
        messages[id] = mutableListOf(ClanMessage(UUID.randomUUID().toString(), "System", "Created local clan. Connect Supabase for real multiplayer.", System.currentTimeMillis(), true))
        donationBoard[id] = mutableListOf()
        return Result.success(clan)
    }

    override fun joinClan(player: PlayerState, clanId: String): Result<ClanInfo> {
        val idx = clans.indexOfFirst { it.id == clanId }
        if (idx < 0) return Result.failure(IllegalArgumentException("Clan not found."))
        val existing = clans[idx]
        val members = existing.members.filterNot { it.playerId == player.playerId } +
            ClanMember(player.playerId, player.playerName, "Member", player.trophies, player.townHallLevel, player.stats.donationsSent)
        val updated = existing.copy(members = members, trophies = members.sumOf { it.trophies })
        clans[idx] = updated
        return Result.success(updated)
    }

    override fun leaveClan(player: PlayerState): Result<Unit> {
        for (i in clans.indices) {
            val c = clans[i]
            if (c.members.any { it.playerId == player.playerId }) {
                val rem = c.members.filterNot { it.playerId == player.playerId }
                clans[i] = c.copy(members = rem, trophies = rem.sumOf { it.trophies })
            }
        }
        return Result.success(Unit)
    }

    override fun chatMessages(clanId: String): List<ClanMessage> = messages[clanId]?.toList() ?: emptyList()

    override fun sendMessage(player: PlayerState, clanId: String, text: String): Result<ClanMessage> {
        val now = System.currentTimeMillis()
        if (!limiter.allow(now)) return Result.failure(IllegalStateException("Rate limit: slow down messages."))
        val clean = text.trim().filterNot { it.isISOControl() }.take(180)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty."))
        val msg = ClanMessage(UUID.randomUUID().toString(), player.playerName, clean, now)
        messages.getOrPut(clanId) { mutableListOf() }.add(msg)
        return Result.success(msg)
    }

    override fun donations(clanId: String): List<DonationRequest> = donationBoard[clanId]?.toList() ?: emptyList()

    override fun requestTroops(player: PlayerState, clanId: String, troop: TroopType): Result<DonationRequest> {
        val req = DonationRequest(UUID.randomUUID().toString(), player.playerName, troop, 0, 10)
        donationBoard.getOrPut(clanId) { mutableListOf() }.add(0, req)
        return Result.success(req)
    }

    override fun donateTroop(player: PlayerState, clanId: String, reqId: String): Result<DonationRequest> {
        val list = donationBoard[clanId] ?: return Result.failure(IllegalArgumentException("No clan board."))
        val idx = list.indexOfFirst { it.id == reqId }
        if (idx < 0) return Result.failure(IllegalArgumentException("Request not found."))
        val cur = list[idx]
        if (cur.received >= cur.capacity) return Result.failure(IllegalStateException("Request already full."))
        val updated = cur.copy(received = cur.received + 1)
        list[idx] = updated
        return Result.success(updated)
    }

    override fun warStatus(clanId: String): ClanWarStatus =
        wars[clanId] ?: ClanWarStatus(false, "None", 0, 0, "Idle (Local Sandbox)", true)

    override fun startWar(clanId: String): Result<ClanWarStatus> {
        val rival = clans.firstOrNull { it.id != clanId }?.name ?: "Obsidian Legion [LOCAL]"
        val status = ClanWarStatus(true, rival, 3, 2, "Battle Day (Local Demo)", true)
        wars[clanId] = status
        return Result.success(status)
    }

    override fun playerLeaderboard(player: PlayerState): List<LeaderboardEntry> {
        val bots = listOf(
            LeaderboardEntry(0, "Sovereign Aurelius", "Crown Legion [LOCAL]", 2640, 10),
            LeaderboardEntry(0, "Empress Nyx", "Nightfall [LOCAL]", 2420, 9),
            LeaderboardEntry(0, "Sir Aldrich", "Iron Vanguard [LOCAL]", 2140, 6),
            LeaderboardEntry(0, "Lyra Dawn", "Iron Vanguard [LOCAL]", 1980, 5),
            LeaderboardEntry(0, "Kaelen", "Ember Crown [LOCAL]", 1890, 5),
            LeaderboardEntry(0, "Bram Iron", "Iron Vanguard [LOCAL]", 1640, 4),
            LeaderboardEntry(0, "Rowan", "Emerald Wardens [LOCAL]", 1620, 4),
            LeaderboardEntry(0, "Sora Flint", "Ember Crown [LOCAL]", 1560, 4),
            LeaderboardEntry(0, player.playerName, player.clanName ?: "No Clan", player.trophies, player.townHallLevel, true),
        )
        return bots.sortedByDescending { it.trophies }.mapIndexed { i, e -> e.copy(rank = i + 1) }
    }

    override fun clanLeaderboard(playerClan: ClanInfo?): List<LeaderboardEntry> {
        val list = clans.map { LeaderboardEntry(0, it.name, it.tag, it.trophies, it.members.maxOfOrNull { m -> m.townHall } ?: 1, it.id == playerClan?.id) }
        return list.sortedByDescending { it.trophies }.mapIndexed { i, e -> e.copy(rank = i + 1) }
    }

    override fun syncCloudSave(player: PlayerState): Result<String> =
        Result.failure(IllegalStateException("Cloud sync disabled in LOCAL DEV MODE (saved locally with SHA-256 checksum)."))
}

/**
 * Production Supabase REST/Edge-Function client (used when KOW_SUPABASE_URL and KOW_SUPABASE_ANON_KEY
 * are supplied at build time). Never embeds privileged keys; all authoritative economy, battle,
 * clan, and cloud-save checks execute on Supabase Edge Functions + PostgreSQL RLS.
 */
class SupabaseMultiplayerService(
    override val config: BackendConfig,
    private val accessTokenProvider: () -> String? = { null },
) : MultiplayerService {
    override val isOnline = config.isOnlineConfigured
    override val statusBadge = "ONLINE (Supabase)"
    private val localFallback = LocalDevMultiplayerService()

    private fun post(action: String, body: JSONObject): Result<JSONObject> = runCatching {
        val endpoint = "${config.supabaseUrl.trimEnd('/')}/functions/v1/game-api"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 6000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", config.publishableKey)
            val jwt = accessTokenProvider()
            if (!jwt.isNullOrBlank()) setRequestProperty("Authorization", "Bearer $jwt")
        }
        val payload = JSONObject().put("action", action).put("data", body).toString()
        conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val raw = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
        if (code !in 200..299) error("Server error $code: ${JSONObject(raw).optString("error", "Request rejected")}")
        JSONObject(raw)
    }

    override fun loadClans(): List<ClanInfo> = post("list_clans", JSONObject()).map { resp ->
        val arr = resp.optJSONArray("clans") ?: JSONArray()
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ClanInfo(o.getString("id"), o.getString("name"), o.optString("tag", "#CLAN"),
                o.optString("description", ""), o.optInt("trophies", 0), emptyList(), false)
        }
    }.getOrElse { emptyList() }

    override fun createClan(player: PlayerState, name: String, description: String): Result<ClanInfo> =
        post("create_clan", JSONObject().put("name", name).put("description", description).put("playerId", player.playerId)).map { r ->
            val o = r.getJSONObject("clan")
            ClanInfo(o.getString("id"), o.getString("name"), o.optString("tag", "#CLAN"),
                o.optString("description", ""), o.optInt("trophies", player.trophies), emptyList(), false)
        }

    override fun joinClan(player: PlayerState, clanId: String): Result<ClanInfo> =
        post("join_clan", JSONObject().put("clanId", clanId).put("playerId", player.playerId)).map { r ->
            val o = r.getJSONObject("clan")
            ClanInfo(o.getString("id"), o.getString("name"), o.optString("tag", "#CLAN"),
                o.optString("description", ""), o.optInt("trophies", 0), emptyList(), false)
        }

    override fun leaveClan(player: PlayerState): Result<Unit> =
        post("leave_clan", JSONObject().put("playerId", player.playerId)).map { Unit }

    override fun chatMessages(clanId: String): List<ClanMessage> =
        post("list_chat", JSONObject().put("clanId", clanId)).map { resp ->
            val arr = resp.optJSONArray("messages") ?: JSONArray()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ClanMessage(o.getString("id"), o.getString("sender_name"), o.getString("body"), o.optLong("created_ms", 0L))
            }
        }.getOrElse { emptyList() }

    override fun sendMessage(player: PlayerState, clanId: String, text: String): Result<ClanMessage> =
        post("send_chat", JSONObject().put("clanId", clanId).put("playerId", player.playerId).put("body", text)).map { r ->
            val o = r.getJSONObject("message")
            ClanMessage(o.getString("id"), o.getString("sender_name"), o.getString("body"), o.optLong("created_ms", System.currentTimeMillis()))
        }

    override fun donations(clanId: String): List<DonationRequest> = emptyList()
    override fun requestTroops(player: PlayerState, clanId: String, troop: TroopType): Result<DonationRequest> =
        post("request_troops", JSONObject().put("clanId", clanId).put("troop", troop.name)).map { r ->
            val o = r.getJSONObject("request")
            DonationRequest(o.getString("id"), player.playerName, troop, o.optInt("received", 0), o.optInt("capacity", 10))
        }

    override fun donateTroop(player: PlayerState, clanId: String, reqId: String): Result<DonationRequest> =
        post("donate_troop", JSONObject().put("clanId", clanId).put("requestId", reqId)).map { r ->
            val o = r.getJSONObject("request")
            DonationRequest(o.getString("id"), o.optString("requester_name", ""), TroopType.valueOf(o.optString("troop", "SWORDSMAN")),
                o.optInt("received", 0), o.optInt("capacity", 10))
        }

    override fun warStatus(clanId: String): ClanWarStatus =
        post("war_status", JSONObject().put("clanId", clanId)).map { r ->
            ClanWarStatus(r.optBoolean("active", false), r.optString("enemy", "None"),
                r.optInt("ourStars", 0), r.optInt("enemyStars", 0), r.optString("phase", "Idle"), false)
        }.getOrElse { ClanWarStatus(false, "Offline", 0, 0, "Server unreachable", false) }

    override fun startWar(clanId: String): Result<ClanWarStatus> =
        post("start_war", JSONObject().put("clanId", clanId)).map { r ->
            ClanWarStatus(true, r.optString("enemy", "Rival"), 0, 0, r.optString("phase", "Preparation"), false)
        }

    override fun playerLeaderboard(player: PlayerState): List<LeaderboardEntry> =
        post("leaderboard_players", JSONObject()).map { r ->
            val arr = r.optJSONArray("entries") ?: JSONArray()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                LeaderboardEntry(i + 1, o.getString("player_name"), o.optString("clan_name", ""),
                    o.optInt("trophies", 0), o.optInt("town_hall", 1), o.optString("player_id") == player.playerId)
            }
        }.getOrElse { localFallback.playerLeaderboard(player) }

    override fun clanLeaderboard(playerClan: ClanInfo?): List<LeaderboardEntry> =
        post("leaderboard_clans", JSONObject()).map { r ->
            val arr = r.optJSONArray("entries") ?: JSONArray()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                LeaderboardEntry(i + 1, o.getString("name"), o.optString("tag", ""),
                    o.optInt("trophies", 0), o.optInt("max_th", 1), o.optString("id") == playerClan?.id)
            }
        }.getOrElse { emptyList() }

    override fun syncCloudSave(player: PlayerState): Result<String> {
        val envelope = SaveSystem.encode(player)
        return post("sync_save", JSONObject().put("playerId", player.playerId).put("revision", player.revision).put("envelope", envelope))
            .map { "Cloud save synced (rev ${it.optLong("revision", player.revision)})" }
    }
}
