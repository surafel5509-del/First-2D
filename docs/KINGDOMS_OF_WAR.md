# Kingdoms of War

**Kingdoms of War** is an original landscape fantasy real-time strategy game built in Kotlin on the **First2D** game engine runtime (`:engine`, `:projects`, `:runtime`, `:platform`).

## Architecture Overview
- **`:kingdoms-core`** (pure JVM Kotlin): Complete game simulation, balanced data curves, world map, camera, economy, building system, army/spell/lab systems, real-time battle engine, AI base generator, progression/quests/season pass, audio abstraction, SHA-256 atomic local saves, multiplayer/clan service layer (`LocalDevMultiplayerService` + `SupabaseMultiplayerService`), and all 13 UI screens rendered through First2D's `Surface` and `CanvasScreen`.
- **`:kingdoms`** (`com.kingdomsofwar.game`, Android API 26–35, landscape): Standalone Android application extending First2D's `CanvasActivity`, adding a dual-engine audio system (`MediaPlayer` looping music + `SoundPool` overlapping SFX with independent volume/mute controls), asset loading (`game_data.json`, 49 RGBA sprites, 21 WAVs, Lucide icons, Inter fonts), atomic local saves, native text prompts, and HTTPS-only Supabase connectivity.
- **`projects/kingdoms-of-war/kingdoms_of_war.json`**: First2D format-2 editable project scene (Royal Courtyard) verified by `ProjectJson.decode(...)`.
- **`backend/supabase/`**: Server-authoritative PostgreSQL migration (with strict Row-Level Security), Edge Function (`game-api`), rate limiting, anti-cheat battle logging, purchase verification receipts table, and deployment README.

### Honest Engine Notes
First2D currently renders through Android **Canvas** (wrapped by the platform `Surface` interface) with custom Kotlin 2D physics (`PhysicsWorld2D`) — not OpenGL ES, libGDX, or Box2D. **Kingdoms of War** builds natively on First2D without replacing the engine. A minimal additive `Surface.oval` helper (defaulting to rounded-rect fallback in `:engine`, overridden with native `canvas.drawOval` in `AndroidSurface`) was added without changing existing First2D behavior.

## Content & Systems
- **21 Buildings** across Economy, Military, Defense, and Kingdom categories (up to 10 upgrade levels; Builder Hut up to 5), placeable, movable, upgradeable, rushable (Gems / Builder Tokens), cancelable, and removable.
- **5 Validated Resources**: Gold, Elixir, Dark Elixir, Gems, Builder Tokens — storage limits, collector production ticking (clamped to 24h), safe spending, and rewards.
- **10 Original Fantasy Troops**: Swordsman, Archer, Giant Warrior, Mage, Healer, Dragon, Goblin Raider, Stone Golem, Shadow Assassin, Royal Knight — unique stats, targeting preferences, flying/ground rules, wall breaching, splash/heal logic, and 10 upgrade levels.
- **4 Castable Spells**: Healing Pulse, Battle Fury, Storm Bolt, Frost Veil.
- **Real-Time Battle Engine**: 12 curated enemy kingdoms across 4 difficulty tiers (Novice, Veteran, Warlord, Emperor), red-zone deployment validation, intelligent targeting, defensive projectiles, hidden traps, particle explosions, floating damage popups, 0–3 star rating, destruction %, loot, trophies, and full battle summary.
- **Progression & Retention**: Player XP/levels, 15 Achievements, 6 Daily Missions, 7-day Daily Login Rewards, and a 7-step Seasonal Track.
- **13 Functional UI Screens**: Loading, Main Menu, Kingdom (with inline selected-building inspector and ghost placement/move bar), Building Shop, Army Management (Troops / Spells / Research / Queue), Battle Preparation, Active Battle (+ summary modal), Clan Hall (Browse / Members / Chat / Donations / War), Player Profile, Settings (independent Music/SFX sliders & mute, grid/particle toggles, save reset), Achievements/Missions/Season, Leaderboards (Players / Clans), and Daily Rewards.

## Multiplayer Mode & Security
- When `KOW_SUPABASE_URL` and `KOW_SUPABASE_ANON_KEY` are **not** supplied at build time, the client runs in a clearly labeled **`LOCAL DEV MODE`** sandbox — it never claims local demo data is live online multiplayer.
- Only public Supabase URL and publishable/anon keys may be passed into the Android binary. Never embed `service_role` keys or signing credentials.
- `android:usesCleartextTraffic="false"` and `android:allowBackup="false"` are enforced in the manifest.
- Local saves use a versioned JSON envelope with a SHA-256 digest and atomic `.tmp`/`.bak` replacement.

## Building & Testing
```sh
# JVM unit tests + Java2D visual screenshot generation
./gradlew :kingdoms-core:test

# Standalone Android debug APK and release App Bundle (AAB)
./gradlew :kingdoms:assembleDebug :kingdoms:bundleRelease

# Optional online backend configuration
KOW_SUPABASE_URL="https://<ref>.supabase.co" \
KOW_SUPABASE_ANON_KEY="<public-anon-key>" \
./gradlew :kingdoms:assembleDebug :kingdoms:bundleRelease
```

Optional release signing environment variables: `KOW_KEYSTORE_PATH`, `KOW_KEYSTORE_PASSWORD`, `KOW_KEY_ALIAS`, `KOW_KEY_PASSWORD`.

## Originality
All characters, building artwork, battle sprites, music/SFX, UI copy, names, maps, and branding are original to **Kingdoms of War**.
