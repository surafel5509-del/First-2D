# Verification and device checklist

## Current upgrade verification

- The shared JVM suite passes **239 tests** in 62 classes: 138 engine, 19 projects, 78 editor and 4 export. They drive the real simulation, renderer and editor hit targets. None of them is a device test.
- **Format migration.** `projects/src/test/resources/forest-v1.json` is the actual format-1 project document from the v0.1 Forest Quest game, and `tank-v2.json` is a format-2 document written by the v0.2 editor. Both decode with the 1.0 features at their defaults, keep their lights, Lua, animation and build settings, survive a round trip through the current writer, and move to format 3 only when saved. Merely loading an older document does not rewrite it.
- **Starters played by input.** Starfall Ridge is JSON-round-tripped and played through both scenes using only input; its vault gate is a real collider operated by an authored trigger signal. Forest Quest, Neon Dash, Sky Islands and Lantern Grove are each played to completion with only movement and jump, so the behaviours, lights, shadows and camera rig are exercised as a player meets them. Tank Command is checked as shipped content, exports with its sprites, script and world mode, and its combat rules are tested in the engine.
- **Rigid-body solver:** resting contact, stacks that settle and sleep as islands, waking, kinematic platforms, joints, sensors, raycasts against boxes, circles and rotated shapes (`PhysicsWorldTest`, `PhysicsUpgradeTest`). Only an object with a Rigid body behaviour gets a body, so no project saved by 0.2.0 can change.
- **Camera rig:** the defaults reproduce the earlier window exactly; dead zone, look-ahead, smoothing, zoom and shake, and interpolation between two steps (`CameraRigTest`, `GameSystemsTest`).
- **Lighting and shadows:** the shared light model, shadow geometry, the pass capped at 32 casters, and the software twin of the Android composite checked pixel by pixel within ±2 per channel (`LightingTest`, `ShadowsTest`, `RasterLightingTest`).
- **Lua API:** every `game.*` and `save.*` call through the real runtime — argument ranges, the instruction budget, count limits, error states, timers, touch edges, and tweens that keep their end value and continue from the value on screen (`LuaApiTest`, `LuaRuntimeTest`). Editor tests add the author's path: an object created in the editor is driven by its Hierarchy name, and an imported sound plays by its library name.
- **Saved games:** values survive leaving Play, restarting a scene and relaunching, in editor Play and in the standalone player, and the pause card starts them over (`SaveDataTest`, `GameSystemsTest`, `SavePersistenceTest`).
- **Editor surfaces for the new features:** parenting and behaviours in the Inspector, the World tabs, the lighting sheet, and the canvas drawing what play mode will (`BehaviourEditorTest`, `HierarchyTest`, `WorldPanelTest`, `LightingEditorTest`, `CanvasGizmosTest`).
- The editor APK and the embedded standalone player both build from this source, and the embedded `assets/player.bin` is byte-identical to the release player APK.

## Standard build

Use JDK 17 and Android SDK 35:

```sh
./gradlew :engine:test :projects:test :editor:test :export:test :app:assembleDebug
```

CI runs the JVM tests, assembles the editor APK with its embedded player, verifies the editor signature, and checks that the embedded player equals the release build. A JVM test or source compile is not a device test. The Gradle build, native lifecycle, Android Keystore, document-picker round trips and device performance still need verification on Android hardware or an emulator.

## Coverage

Tests live in `<module>/src/test/kotlin/dev/first2d/<module>/`.

- **Engine:** fixed-step simulation, platformer and top-down movement, components, particles, sprite animation, terrain and tile maps, world settings and hierarchy; the rigid-body solver, camera rig, navigation grid and pursuit, shadows and light stamps, behaviours, tweens and easings, the audio mixer, save data, the profiler, visual links, signals, the Lua bridge and sandbox, and Tank Command's combat. `GameSystemsTest` drives whole scenes through `Game.frame` at 60 Hz.
- **Projects:** format 1 to 3 decoding and round trips, transactional storage, archive safety, terrain serialization, the starters as data, and Starfall Ridge's serialized playthrough.
- **Editor:** a Java2D `Raster` implements the engine's `Surface`, so tests render real frames and exercise real hit targets: workspace, hierarchy and parenting, canvas camera and gizmos, panels, sheets, behaviours, lighting, tiles, components, prefabs, animation, assets and sounds, logic and signals, the Lua editor, Play with the standalone player's controls, saves, the debugger, the hub, backups and the export form.
- **Export:** packages the real release player with the project's assets, signs with disposable test credentials, and verifies the archive, Unicode labels and validation before building. This does not test the Android Keystore.

## Device checklist (not yet claimed complete)

Nothing in 1.0.0 was run on an Android device or emulator.

1. Install the editor on Android 8+, check rotations, cutouts, touch, keyboard and compact phone/tablet layouts.
2. Import PNG/JPEG/WebP and audio through the native picker; cancel/retry; autosave and restore after process restart.
3. Test platformer and top-down controls, signals, Lua scripts, sound, pause/restart, transitions, accessibility and lifecycle.
4. Export with invalid IDs, a missing player, a canceled picker and success. Verify signature, metadata, read-back, standalone installation and same-ID update.
5. Compare lighting, the colour tint and shadows on a device screen with the editor canvas and with `docs/lantern-grove.png`, and measure the frame cost of a shadowed scene at the device's resolution.
6. Check overlapping effects and music on the device's audio backend, including pause and resume from the lifecycle.
7. Leave Play, kill the editor process, relaunch, and confirm the project's save is restored and that **Reset save data** starts it over. Do the same for a standalone game.
8. Push crates with a Rigid body behaviour, and judge dead zone, look-ahead, smoothing and shake on the device's display rate.
9. Profile lower-end devices. Android renders with Canvas; no GLES or Unity equivalence is claimed.
