# First2D

**A 2D game engine and editor that runs on Android phones.**

First2D lets you build small 2D games directly on your phone: create a project, lay out
scenes with sprites and platforms, press **Play**, and keep everything autosaved. It is a
real engine written from scratch — its own game loop, renderer, collision solver, project
format and editor UI — not a wrapper around Unity, Godot or Unreal.

| | |
|---|---|
| **Status** | Milestone 2 — engine core v2, four playable templates, authoring tools, audio, validation |
| **Platform** | Android 8.0+ (API 26), landscape, phone and tablet |
| **Built with** | Kotlin 2.1 · Jetpack Compose · custom `Canvas` renderer · Gradle 8.14 / AGP 8.9 |
| **APK** | `dist/First2D-editor-0.1.0-debug.apk` (debug-signed, verified) |
| **Demo game bundle** | `dist/Sunny-Meadows-demo.f2d` |

---

## What works today

Everything below is implemented, wired to a real action, and verified on the JVM
(217 automated checks) and by building a signed APK. Nothing is a mock-up.

### Project manager
- Welcome screen, project dashboard with painted thumbnails and metadata.
- Create a project (starter game or empty level), open, rename, duplicate, delete.
- Autosave: edits are written ~0.7 s after you stop changing things, on save, and on
  leaving the project — a crash or a killed app cannot lose the current scene.
- Import PNG/JPG/WEBP/GIF/BMP art through the Android Photo Picker (no permissions),
  re-encoded, downscaled to ≤2048 px, stored inside the project.

### Scene editor
- Custom-rendered viewport (`SceneViewportView`) with real multi-touch:
  one finger drags objects, two fingers pinch-zoom around the pivot, drag pans.
- Add objects (Rectangle, Platform, Player, Coin, Goal, Trigger), select, move, rotate,
  scale, resize, rename, duplicate, delete, reorder, lock/hide.
- Grid with 16/32/64/128 px spacing, snapping, collider overlay, zoom fit, world bounds.
- Layers: every object has a layer controlling draw order; "forward/backward" actions.
- Scene management: add, rename, duplicate, delete, set start scene.
- Undo/redo for structural edits, with drag gestures collapsed into one undo step.
- Event console reporting what happened, newest first.
- Responsive layout: side panels dock on tablets, float over the viewport on phones.

### Sprite system
- Procedural built-in art (hero, coin, grass, flag, crate, hills, clouds) generated
  with vectors at 2× scale — crisp at any zoom, no binary assets in the APK.
- Sprite renderer component: asset, tint fallback, opacity, flip, tiling, parallax,
  rounded flat-colour boxes.
- Imported images are decoded by a sampled bitmap cache so large photos stay safe.

### Engine core (`core`, pure Kotlin — no Android dependency)
- Fixed-timestep 60 Hz loop with interpolation alpha and a hard 100 ms frame clamp
  (no tunnelling after a hitch).
- `GameWorld`: acceleration-based platformer movement, gravity, coyote time, jump
  buffering, variable jump height, axis-separated AABB collision resolution against
  solids, world bounds, falling-out respawn, smoothed follow camera.
- Components: Sprite Renderer, Box Collider (solid/trigger), Platformer Controller,
  Collectible, Goal. Collecting coins adds score; goals finish the level or load the
  next scene.
- Play session state machine: running / paused / finished, restart, scene transitions,
  and a message log surfaced in the editor console.

### Gameplay systems (engine v2)
- **Enemies** — walkers with wall/patrol-edge turn-around and sine-path flyers; landing
  on a stompable enemy defeats it and bounces the player, touching one costs a life.
- **Hazards** — spikes, lava, saws; a hit costs a life and respawns at the last checkpoint.
- **Checkpoints** — set the respawn point once per run, with their own sound and burst.
- **Moving platforms** — kinematic movers with easing and pauses; a solid lift carries
  the player standing on it.
- **Sprite animation** — a sprite-sheet animator component: frames, columns/rows, fps,
  loop, ping-pong, play/pause, live in the editor canvas and in play.
- **Lives, death counter and time limits** — project-level settings with a game-over
  state; three lives is the default.
- **Visual logic** — declarative rules ("when X happens, enable/disable/toggle object Z")
  with coin thresholds, checkpoints and goal triggers. No code, fully serialised.
- **Particles** — pooled, gravity-affected bursts for pickups, stomps, damage, checkpoints.
- **Lighting** — a baked 2D lighting pass: goals, checkpoints and coins act as lamps,
  toggleable live in the editor.
- **Camera authoring** — look-ahead, deadzone, smoothing and zoom are per-scene data.

### Audio
- `SoundBank`: a platform-free table of synthesis recipes (pitch sweep, waveform,
  envelope) for jump, land, coin, hurt, checkpoint, stomp, goal, game over and UI.
- The app renders those recipes to WAV at first use and plays them through `SoundPool`;
  music is a generated four-bar loop streamed with `AudioTrack` and loops seamlessly.
- Master volume is a project setting; play mode starts scene music and stops on exit.
- The core never touches Android audio APIs — it emits `SoundRequest`s to an
  `AudioBackend`, which is why audio is testable on the JVM.

### Authoring tools
- **Multi-selection** — toggle objects in and out of the selection, drag them as a group.
- **Align & distribute** — left/center/right/top/middle/bottom, spread X/Y.
- **Group operations** — duplicate, delete and move many objects as one undo step.
- **Generators** — drop a configurable grid of any object type (coin runs, enemy lines).
- **Tile brush** — drag on the canvas to paint or erase tiled floors, walls and spikes,
  with a live cell preview; platform-gap maths is respected by the test bot.
- **Level validator** — checks for missing players, missing goals, goals buried in
  geometry, unreachable coins, logic pointing at deleted objects, out-of-bounds objects,
  hazards without colliders and duplicate players. Runs per scene, for the whole project,
  and automatically during export.
- **Toolbox panel** — one place for selection state, align/distribute, generators, tile
  brush, validation, camera and scene controls.

### Project templates
Four complete, playable starting points, all verified by an automated playthrough:
| Template | What it teaches |
|---|---|
| Blank platformer | Ground, coins, a goal — the smallest complete level |
| Sunny Meadows | Two linked scenes, enemies, lifts, spikes, a checkpoint and a coin gate |
| Dungeon crawl | Dark rooms with light-rimmed checkpoints, ledges, flyers and a logic-gated exit |
| Sky runner | A long level with moving lifts, flyers, checkpoints and fast camera tuning |

### Play mode
- Full-bleed play inside the editor with an on-screen D-pad and Jump button.
- Pause / resume / restart / stop, live score, coins, lives, timer, objective.
- Completion overlay with score and time; a distinct game-over overlay when lives run out
  or the time limit expires.
- Real error surfacing (missing goals, bad package ids, unreadable projects).

### Build & export
- Validation that blocks obviously broken builds (invalid package id, no scenes,
  missing start scene, multiple players) and warns about soft problems.
- Deterministic **game bundle** (`.f2d`, a ZIP) containing `project.json`, one file per
  scene, imported assets, the exact Android manifest that packaging will use, and a
  machine-readable build report. The file is verified (size + entry count) before the
  screen reports success, and can be shared through the system share sheet.
- **The APK packaging step is not implemented yet.** The build screen says so
  explicitly and never claims an APK was produced. See `docs/EXPORT.md`.

---

## Screens

| Screen | Purpose |
|---|---|
| Welcome | Brand, live animated engine backdrop, "New game" / "Projects" |
| Dashboard | Project grid, open/rename/duplicate/delete, build & settings entry |
| New project | Name, package id (auto-suggested, validated live), starter or empty |
| Scene editor | Toolbar, hierarchy + scenes, viewport, inspector, console, play HUD |
| Asset manager | Import, search, preview, rename, delete, usage counts |
| Settings | Grid/snap/console/play overlay preferences, project summary, about |
| Build & export | App name, package id, version, orientation, icon, start scene, checks, export report |

---

## Project layout

```
First-2D/
├── core/          First2D Core — pure Kotlin/JVM engine (no Android imports)
│   └── src/main/kotlin/com/first2d/core/
│       ├── json/      Hand-written strict JSON parser/writer
│       ├── model/     Vec2, Rect2, colours, Scene, GameObject, components, project
│       ├── data/      ProjectStorage, ProjectRepository, ProjectFormat (JSON schema)
│       ├── editor/    SceneEditor: SceneEdit commands + ObjectTemplate
│       ├── play/      GameLoop, GameWorld (physics), PlaySession
│       ├── export/    GameExporter (validation/prepare), GameBundle (ZIP writer)
│       ├── demo/      Starter project ("Sunny Meadows") and blank scene
│       └── verify/    CoreChecks — 217 assertions, run on the JVM
├── renderer/      First2D Renderer — Android Canvas rendering layer
│   └── src/main/kotlin/com/first2d/renderer/
│       ├── WorldView.kt          World ↔ screen maths (camera, zoom, culling)
│       ├── ScenePainter.kt       Backgrounds, sprites, grid, selection, gizmos
│       └── art/                  Procedural built-in sprites + bitmap cache
├── editor/        Editor UI — Compose screens, design system, state holder
│   └── src/main/kotlin/com/first2d/editor/
│       ├── design/    Theme, palette, 60+ custom icons, component library
│       ├── state/     EditorState (single source of truth), BuildController
│       └── ui/        Router (`First2DApp`), screens, editor panels/viewport
├── app/           Android app shell
│   └── src/main/kotlin/com/first2d/app/
│       ├── MainActivity.kt       Window, storage, pickers, sharing, wiring
│       └── storage/              File-backed ProjectStorage + asset importer
├── docs/          ARCHITECTURE.md · EXPORT.md · TESTING.md
└── dist/          Verified debug APK and the demo game bundle
```

Module dependency direction: `app → editor → renderer → core`. The engine core has **no
Android dependency at all**, which is why its physics, editing rules and file format can
be tested on a plain JVM.

---

## Building

Requirements: JDK 17, Android SDK with platform 35 and build-tools 35+ (37 used here),
internet access for the first Gradle run.

```bash
# 1. Point Gradle at your SDK
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

# 2. Build the editor APK
./gradlew :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk

# 3. Install on a connected phone
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Run the engine's self-checks (no Android device needed):

```bash
./gradlew :core:verifyCore
# First2D core: 217 checks passed
```

### Running in this sandbox (offline toolchain)

The build in this repository was produced with a local JDK 17, Android SDK 35 and
Gradle 8.14.5, using a bundled offline Maven cache. Two sandbox-only pieces live outside
the repo: `local.properties` and a Gradle init script that pins a few cached dependency
versions (`-I /tmp/sdk-tools/offline-init.gradle.kts`). A normal Android Studio checkout
does not need them.

---

## Using the editor

1. **New game** → pick a template card: *Blank platformer*, *Sunny Meadows* (two scenes,
   Meadow → Ridge), *Dungeon crawl* or *Sky runner*. Each starts fully playable.
2. The scene opens centred. Drag objects; pinch to zoom; two-finger drag pans.
3. Tap an object to edit it in the inspector — transform, sprite, collider, behaviour.
4. Toolbar **+** opens the object palette: tap the canvas to place it.
   The **Bolt** button opens the toolbox (align, generate, tile brush, validate, camera),
   the **grid-with-cursor** button arms the tile brush, and the multi-select tool lets you
   grab several objects and move them together.
5. Press **Play** (top bar) → on-screen D-pad + Jump. Pause, restart, or stop.
6. Back or the project button autosaves and returns to the dashboard.
7. **Build** → check the report → *Export game package* writes a verified `.f2d` bundle.

---

## Verification performed

| Check | Result |
|---|---|
| `:core:verifyCore` | **217 / 217** checks pass (JSON, maths, editing, persistence, physics, play, mechanics, templates, audio table, export) |
| `:app:assembleDebug` | **Build successful** — `app-debug.apk` (10.8 MB) |
| `apksigner verify` | **Verified** — APK Signature Scheme v2, 1 signer |
| `aapt2 dump badging` | `com.first2d.app`, versionName 0.1.0, minSdk 26, targetSdk 35 |
| Real export | `dist/Sunny-Meadows-demo.f2d` — 6 entries, 41 KB, all scene JSON readable back, `build/export.json` records 11 component types, `platformer-v2` |
| Template playthroughs | Blank, Meadow, Dungeon and Runner are each completed by the simulated bot inside `verifyCore` |
| On-device run | **Not possible in this environment** (no emulator/device, no KVM). The APK is compile- and signature-verified but has not been launched on hardware by me. |

Honesty over optimism: the code compiles, packages and its logic is tested, but the UI
has not been exercised on a physical screen in this session. Treat first launch on your
phone as the real acceptance test, and report anything that misbehaves.

---

## Roadmap

Ordered by the next smallest useful step. Each item is a milestone of its own, built and
tested before the next one starts.

Done in milestone 2: sprite animation, audio system, first-pass visual logic, level
validation, tile brush, multi-selection, align/distribute, generators, project templates.

1. **Sprite-sheet import workflow** — slice a sheet into frames visually, clip timeline.
2. **Richer visual scripting** — a node canvas (event → condition → action) with variables,
   timers, score conditions and scene transitions; the current rule list is its data model.
3. **Real APK export** — package the `.f2d` bundle with a First2D player runtime,
   configure icon/label/orientation, sign, and verify the result before offering it.
4. **Imported audio** — decode OGG/MP3 assets for effects and music, per-scene volume.
5. **Sprite-sheet atlas** for fewer draw calls, then an **OpenGL ES renderer** behind the
   existing `ScenePainter` abstraction for bigger scenes.
6. **Transform gizmos** (rotate/scale handles) and marquee selection of many objects.
7. **Project import/export** as a single file for sharing between devices.
8. **Prefabs** — reusable object groups, instanced across scenes.

---

## Licence and credits

- Application, engine and editor code: original work, MIT-style use.
- **Manrope** typeface by Mikhail Sharanda, SIL Open Font License 1.1
  (`app/src/main/assets/fonts/OFL-Manrope.txt`).
- No third-party game engine, physics engine or renderer is included.
