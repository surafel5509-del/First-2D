# Testing First2D

Two layers of verification exist today, plus a manual on-device pass that this environment
cannot perform.

## 1. Engine self-checks (JVM, no device)

```bash
./gradlew :core:verifyCore
# → First2D core: 217 checks passed
```

`core/src/main/kotlin/com/first2d/core/verify/CoreChecks.kt` is a plain-Kotlin harness
(no test framework) that exercises the parts that are unsafe to eyeball:

| Section | What is covered |
|---|---|
| JSON | Round-trips (quotes, newlines, control chars, emoji), numeric forms, empty containers, pretty-print stability, rejection of trailing commas / leading zeros / truncation |
| Math | Vector rotation/length/normalisation, rect intersection/contains, colour parsing, rotated-box hit-testing |
| Scene editing | Move, snap-to-grid placement, duplicate (fresh id, offset), delete, lock prevents moves, component uniqueness, one-player rule, scene size clamping |
| Project format | Full encode/decode equality for project header, build settings and every component; scene links; newer-format rejection; foreign JSON rejection; minimal hand-written scene loading with defaults |
| Repository | Save → list → load → partial scene save → rename → duplicate → delete; missing project error |
| Physics | Landing on ground, running, jumping and returning to ground, wall blocking, coin pickup by walking, fresh world reset |
| Gameplay v2 | Enemy stomp defeats and bounces, side contact costs a life, hazards cost a life and respawn at checkpoint, checkpoints latch, moving platforms carry the rider, animator frame clocks, logic rules enable/disable/toggle, game over on zero lives, time limit expiry |
| Level validator | Missing player and buried goal are errors; coins above jump height, out-of-bounds objects, dangling logic and hazards without colliders are warnings; clean templates produce no issues |
| Templates | All four project templates validate clean **and** are completed by the simulated bot player (lives remaining, goal reached) |
| Align & bulk edits | Align/distribute maths, group duplicate offset, `paintGrid` inclusive edges and erase |
| Audio | Every play cue has a synthesis recipe, event names map to cues, built-in music has notes, missing music warns but never blocks |
| Play session | Running, pause freezes simulation, resume, goal-driven scene transition, restart resets score and scene |
| Export | Validation blocking/warning split, `prepare` refusing invalid projects, manifest escaping, bundle ZIP contents, every scene readable back, asset inclusion, missing-asset warning path |
| Demo playthrough | Both demo scenes are proven completable by a simulated player; every coin is geometrically reachable from a surface or the ground |
| Bundle metadata | `build/export.json` records engine format, physics version, component list, lives, time limit and volume; missing scene music warns without blocking |
| Templates | Every `ObjectTemplate` produces a named, renderable object; package id and file name validation |

Because the harness lives in `main`, it also runs with a plain Kotlin CLI if needed.

## 2. Build verification

```bash
./gradlew :app:assembleDebug
apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk
aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk | head
```

Expected: build success, `Verified using v2 scheme: true`, package `com.first2d.app`,
`minSdkVersion:'26'`, `targetSdkVersion:'35'`.

## 3. Manual acceptance checklist (on a phone)

Not yet performed in this session — no emulator or physical device is available.

1. Install `dist/First2D-editor-0.1.0-debug.apk`; it opens in landscape, dark, fullscreen.
2. Welcome → **New game** → Starter game → **Create game**.
3. Editor: drag the hero; inspect transform updates live; pinch-zoom; drag with two fingers.
4. Add a Coin via **+ → Coin**, tap the canvas, confirm it appears snapped to the grid.
5. Move something, wait a second, kill the app, reopen the project: the change persisted.
6. **Play**: run right, jump on platforms, collect coins, reach the flag → scene 2 loads;
   collect all four and finish → completion overlay; pause/resume/restart/stop all behave.
7. Undo/redo several edits; confirm the viewport matches.
8. Assets: import a photo, assign it as a sprite, confirm it renders and survives restart.
9. Build: deliberately set an invalid package id → checks block the export with a message;
   fix it → export → the report shows the file and byte count.
10. Return to dashboard, rename/duplicate/delete projects; confirm each.

Report anything that deviates; do not assume a passing build means correct UI behaviour.
