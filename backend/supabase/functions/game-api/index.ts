// Kingdoms of War — Server-Authoritative Supabase Edge Function (Deno / TypeScript)
// Deploy with: supabase functions deploy game-api
// Never expose SUPABASE_SERVICE_ROLE_KEY inside the Android client!

import { createClient } from "https://esm.sh/@supabase/supabase-js@2";

const SUPABASE_URL = Deno.env.get("SUPABASE_URL")!;
const SERVICE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
const admin = createClient(SUPABASE_URL, SERVICE_KEY);

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
};

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...cors, "Content-Type": "application/json" },
  });
}

async function checkRateLimit(key: string, maxPerMin: number): Promise<boolean> {
  const { data } = await admin.from("rate_limits").select("*").eq("bucket_key", key).maybeSingle();
  const now = Date.now();
  if (!data || now - new Date(data.window_start).getTime() > 60_000) {
    await admin.from("rate_limits").upsert({ bucket_key: key, count: 1, window_start: new Date(now).toISOString() });
    return true;
  }
  if (data.count >= maxPerMin) return false;
  await admin.from("rate_limits").update({ count: data.count + 1 }).eq("bucket_key", key);
  return true;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json(405, { error: "Method not allowed" });

  let payload: { action?: string; data?: Record<string, unknown> };
  try {
    payload = await req.json();
  } catch {
    return json(400, { error: "Invalid JSON body" });
  }
  const action = String(payload.action ?? "");
  const data = payload.data ?? {};

  // Public read actions (no JWT required)
  if (action === "list_clans") {
    const { data: clans, error } = await admin.from("clans").select("*").order("trophies", { ascending: false }).limit(50);
    if (error) return json(500, { error: error.message });
    return json(200, { clans });
  }
  if (action === "leaderboard_players") {
    const { data: entries, error } = await admin.from("leaderboard_players").select("*");
    if (error) return json(500, { error: error.message });
    return json(200, { entries });
  }
  if (action === "leaderboard_clans") {
    const { data: entries, error } = await admin.from("leaderboard_clans").select("*");
    if (error) return json(500, { error: error.message });
    return json(200, { entries });
  }

  // All mutating / private actions require a verified Supabase Auth JWT
  const authHeader = req.headers.get("Authorization") ?? "";
  const token = authHeader.replace(/^Bearer\s+/i, "").trim();
  if (!token) return json(401, { error: "Authentication required" });
  const { data: authData, error: authErr } = await admin.auth.getUser(token);
  if (authErr || !authData.user) return json(401, { error: "Invalid session token" });
  const userId = authData.user.id;

  if (!(await checkRateLimit(`u:${userId}:${action}`, 30))) {
    return json(429, { error: "Rate limit exceeded" });
  }

  // Load or bootstrap player profile
  let { data: profile } = await admin.from("player_profiles").select("*").eq("auth_user_id", userId).maybeSingle();
  if (!profile) {
    const created = await admin.from("player_profiles").insert({
      auth_user_id: userId,
      player_name: String(data.playerName ?? "Commander").slice(0, 24),
    }).select().single();
    if (created.error) return json(500, { error: created.error.message });
    profile = created.data;
    await admin.from("player_resources").insert({ player_id: profile.id });
  }

  switch (action) {
    case "sync_save": {
      const revision = Number(data.revision ?? 0);
      const envelopeRaw = String(data.envelope ?? "{}");
      if (envelopeRaw.length > 262_144) return json(413, { error: "Save exceeds 256 KiB" });
      const envObj = JSON.parse(envelopeRaw);
      const sha = String(envObj.sha256 ?? "");
      if (!/^[a-f0-9]{64}$/.test(sha)) return json(400, { error: "Invalid save digest" });

      const { data: existing } = await admin.from("cloud_saves").select("revision").eq("player_id", profile.id).maybeSingle();
      if (existing && revision < existing.revision) {
        return json(409, { error: "Newer cloud save exists", serverRevision: existing.revision });
      }
      const nextRev = (existing?.revision ?? 0) + 1;
      await admin.from("cloud_saves").upsert({
        player_id: profile.id, revision: nextRev, sha256: sha, envelope: envObj, updated_at: new Date().toISOString(),
      });
      return json(200, { revision: nextRev });
    }

    case "create_clan": {
      const name = String(data.name ?? "").trim();
      const desc = String(data.description ?? "").trim().slice(0, 160);
      if (name.length < 3 || name.length > 24) return json(400, { error: "Clan name must be 3–24 characters" });
      const tag = "#" + name.replace(/[^a-zA-Z0-9]/g, "").slice(0, 4).toUpperCase() + Math.floor(Math.random() * 90 + 10);
      const { data: clan, error } = await admin.from("clans").insert({
        name, tag, description: desc, trophies: profile.trophies, created_by: profile.id,
      }).select().single();
      if (error) return json(409, { error: error.message });
      await admin.from("clan_members").upsert({ clan_id: clan.id, player_id: profile.id, role: "Leader" });
      await admin.from("player_profiles").update({ clan_id: clan.id }).eq("id", profile.id);
      return json(200, { clan });
    }

    case "join_clan": {
      const clanId = String(data.clanId ?? "");
      const { data: clan } = await admin.from("clans").select("*").eq("id", clanId).maybeSingle();
      if (!clan) return json(404, { error: "Clan not found" });
      await admin.from("clan_members").upsert({ clan_id: clan.id, player_id: profile.id, role: "Member" });
      await admin.from("player_profiles").update({ clan_id: clan.id }).eq("id", profile.id);
      return json(200, { clan });
    }

    case "leave_clan": {
      await admin.from("clan_members").delete().eq("player_id", profile.id);
      await admin.from("player_profiles").update({ clan_id: null }).eq("id", profile.id);
      return json(200, { ok: true });
    }

    case "send_chat": {
      const body = String(data.body ?? "").trim().slice(0, 180);
      if (!profile.clan_id || !body) return json(400, { error: "Join a clan and enter a message" });
      const { data: msg, error } = await admin.from("clan_chat").insert({
        clan_id: profile.clan_id, sender_id: profile.id, sender_name: profile.player_name, body,
      }).select().single();
      if (error) return json(500, { error: error.message });
      return json(200, { message: { ...msg, created_ms: new Date(msg.created_at).getTime() } });
    }

    case "list_chat": {
      if (!profile.clan_id) return json(200, { messages: [] });
      const { data: msgs } = await admin.from("clan_chat")
        .select("*").eq("clan_id", profile.clan_id).order("created_at", { ascending: true }).limit(50);
      return json(200, {
        messages: (msgs ?? []).map((m) => ({ ...m, created_ms: new Date(m.created_at).getTime() })),
      });
    }

    case "submit_battle": {
      // Server-side anti-cheat validation: strictly clamps loot/trophies/stars to TH-appropriate maximums
      const stars = Math.min(3, Math.max(0, Number(data.stars ?? 0)));
      const destruction = Math.min(100, Math.max(0, Number(data.destructionPct ?? 0)));
      const maxLoot = 28000;
      const gold = Math.min(maxLoot, Math.max(0, Math.floor((Number(data.goldLooted ?? 0)) * (destruction / 100))));
      const elixir = Math.min(maxLoot, Math.max(0, Math.floor((Number(data.elixirLooted ?? 0)) * (destruction / 100))));
      const dark = Math.min(1500, Math.max(0, Math.floor((Number(data.darkLooted ?? 0)) * (destruction / 100))));
      const trophyDelta = stars === 3 ? 30 : stars === 2 ? 20 : stars === 1 ? 10 : -12;

      const { data: res } = await admin.from("player_resources").select("*").eq("player_id", profile.id).single();
      await admin.from("player_resources").update({
        gold: res.gold + gold, elixir: res.elixir + elixir, dark_elixir: res.dark_elixir + dark,
        updated_at: new Date().toISOString(),
      }).eq("player_id", profile.id);
      await admin.from("player_profiles").update({
        trophies: Math.max(0, profile.trophies + trophyDelta),
      }).eq("id", profile.id);
      await admin.from("battle_logs").insert({
        attacker_id: profile.id, stars, destruction_pct: destruction,
        gold_awarded: gold, elixir_awarded: elixir, dark_awarded: dark, trophy_delta: trophyDelta,
      });
      return json(200, { validated: true, gold, elixir, dark, trophyDelta });
    }

    default:
      return json(400, { error: `Unknown action: ${action}` });
  }
});
