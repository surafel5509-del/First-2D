# Kingdoms of War — Supabase Backend Setup

This directory provides a complete, **server-authoritative** multiplayer backend for **Kingdoms of War** using Supabase (PostgreSQL + Row-Level Security + Edge Functions).

## Why no live project is hardcoded
The Android app automatically runs in clearly labeled **`LOCAL DEV MODE`** when `KOW_SUPABASE_URL` and `KOW_SUPABASE_ANON_KEY` are not supplied at build time. Unrelated projects in the user's connected Supabase account are **never** modified.

## Deployment Steps
1. Create a fresh Supabase project (e.g. `kingdoms-of-war`).
2. Run the migration:
   ```sh
   supabase db push --file backend/supabase/migrations/001_kingdoms_of_war.sql
   ```
   Or paste `001_kingdoms_of_war.sql` into the Supabase SQL Editor.
3. Deploy the Edge Function:
   ```sh
   supabase functions deploy game-api
   ```
   (`SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` are injected automatically by Supabase — **never** embed the service role key in the Android APK.)
4. Build Android APK/AAB with only the **public** URL and publishable/anon key:
   ```sh
   KOW_SUPABASE_URL="https://<your-ref>.supabase.co" \
   KOW_SUPABASE_ANON_KEY="<your-public-anon-key>" \
   ./gradlew :kingdoms:assembleDebug :kingdoms:bundleRelease
   ```

## Security Properties
- Strict PostgreSQL **RLS** blocks direct client writes to `player_resources`, `cloud_saves`, `battle_logs`, `clans`, and `purchase_receipts`.
- All resource changes, clan operations, chat posts, battle rewards, and save revisions run inside `game-api` with JWT authentication, SHA-256 digest checks, optimistic revision locking, and token-bucket rate limiting.
- `android:usesCleartextTraffic="false"` enforces HTTPS-only network traffic.
