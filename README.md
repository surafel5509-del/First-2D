# First2D

**First2D is an original, offline-first 2D game engine and editor for Android, written in Kotlin.** Create, edit, save, play, and export self-contained Android APKs on the device. Its editor and exported games share the same Kotlin simulation and renderer; the standalone game contains no editor. First2D is not Unity and does not use Unity, Unreal, Godot, or another engine as its foundation.

![First2D scene editor with Forest Quest open, hierarchy on the left and the player's inspector on the right](docs/editor.png)

*Shared Kotlin UI rendered by the JVM test surface.*

## What it can do

- **Projects and scenes:** create from templates, open, duplicate, rename, search, sort, delete, autosave, edit multiple scenes, and make portable ZIP backups. Restore a backup as an independent project. Built-in starters include the editable, two-scene **Starfall Ridge** showcase, the complete **Tank Command** top-down shooter, and **Lantern Grove**, a shadowed night platformer built on the 1.0 features (**New project → Lantern Grove**).
- **Worlds, cameras and lighting:** worlds up to 15,360 × 8,640 authoring units, following or fixed camera with a dead zone, look-ahead, smoothing, zoom and shake, culling, parallax layers, editable movement/gravity/jump settings, and independent world geometry per scene. Scenes have an ambient level and colored point lights, a **Light** behaviour lets an object carry its own, and platforms and walls cast shadows.
- **Editor:** landscape, touch-first hierarchy and inspector, selection, move/rotate/scale, panning, pinch zoom, grid/snap, undo/redo, scene framing, and compact-screen layouts. The canvas previews lighting and shadows as play mode renders them; the Inspector edits transforms, roles, components, an object's parent and its behaviours.
- **Art and tiles:** PNG/JPEG/WebP imports, sprite sheets and animation clips, reusable prefabs, sparse terrain painting/fill/erase, tile collision, layers, and image/audio libraries. Included art and audio assets are original to this project.
- **Simulation:** fixed-step game loop, platform and top-down controllers, keyboard/touch controls, collision and tile maps, moving ledges, springs, checkpoints, hazards, particles, and audio cues. A **Rigid body** behaviour puts an object under a deterministic solver with box and circle shapes, static/kinematic/dynamic bodies, materials, impulses and forces, sensors, raycasts and sleeping.
- **Behaviours:** attach **Text**, **Rigid body**, **Light**, **Patrol** or **Chase** to any object, and parent objects so a child moves with its platform or turret. **Chase** follows A* paths around walls, and Lua scripts can request the same paths.
- **Gameplay logic:** beginner-friendly event/condition/action links, object-targeted scene signals, and sandboxed per-scene Lua callbacks (`on_start` / fixed-step `on_update`) with timers, tweens and easing, touch handlers, camera control, sound, particles, object spawning and persistent saved values, all behind a constrained game API with an instruction budget. Signals support start, contact, leave and simulation timers; conditions; show/hide/toggle, messages and scene transitions. Invalid scripts and links are reported in Play and export validation. See the [Lua reference](docs/LUA_SCRIPTING.md).
- **Tank Command systems:** top-down movement, directional firing, transient projectile collision, pursuing and armed enemies, lives/respawn grace, bunkers, pickups, a checkpoint and a clear-before-exit objective. The same runtime powers editor Play and exported games.
- **Audio and saves:** music and effects share a mixer with independent buses, a polyphony limit and voice stealing. Each game keeps a bounded save, written from Lua as `save.*` values, that editor Play and exported games restore on the next launch; the editor's pause card can reset it.
- **Test and build:** in-editor Play, pause/restart, runtime debugger, collider view, counters/timing, a per-system profiler, slow motion and single-step. Build, sign, verify and save a standalone APK using the on-device pipeline.

## New in 1.0

- **Lantern Grove**, a third starter that uses the new features end to end: a light the player carries, patrolling wisps, a moth that follows the light, and ledges that cast shadows.
- **Behaviours and parenting** on every object, authored in the Inspector.
- **An upgraded rigid-body solver:** swept contacts, warm starting, position correction, sensors, raycasts, island sleeping and joints.
- **A camera rig** with dead zone, look-ahead, smoothing, zoom and shake, plus render interpolation between simulation steps.
- **Shadows** from platforms and walls, and lights that move with their objects.
- **A wider Lua toolset:** timers, tweens, touch handlers, A* paths, raycasts, particles, spawning, camera control, sound by library name, and `save.*` values that persist between launches.
- **An audio mixer** and a **per-system profiler** in the debugger.

The [release notes](docs/release-notes-1.0.0.md) list every change, including the one intentional visual change to two legacy scenes.

## Try the showcase

On Home choose **Play demo** to run Starfall Ridge without changing the library, or **Edit a copy** to get an independent editable project. The beacon trail is a scrolling platform game; the lighthouse vault is a top-down scene with a signal-operated gate. Move and jump using the on-screen controls or keyboard. The demonstration is built from ordinary project data, sprites, prefabs, sounds and logic—not a special-case game implementation.

**Lantern Grove** is the 1.0 starter: choose **New project → Lantern Grove** (on a fresh install it is also under **View all**). Carry the light home across ledges that throw shadows, past patrolling wisps and a moth that follows the light. Everything in it is authored with the editor's own tools—a Light behaviour on the player, Patrol and Chase on the enemies, a camera dead zone—so it doubles as a reference for the new features.

![Lantern Grove in editor Play: the light the player carries, embers on the ledges and the shadow each ledge throws](docs/lantern-grove.png)

*Lantern Grove in editor Play. Shared Kotlin UI rendered by the JVM test surface.*

To create your own project, use **New project** and choose a starter. In Hierarchy, manage scenes and their backdrops. Select objects on the stage or in the list. Drag to move, pull a corner to resize, or select Rotate / Scale. Drag empty space to pan; pinch or use the zoom controls. Grid and snapping are independent. Use the Inspector to adjust transforms, roles, sprites and components. Undo and redo are available for scene edits.

**World** has three tabs: **Level** for the world's size and the controller, **Camera** for tracking, dead zone, look-ahead, smoothing and zoom, and **Physics** for shadows and rigid-body gravity. The Hierarchy toolbar filters objects, opens the Lua editor, and authors ambient/point lighting. In the Inspector, **Parent** attaches an object to another and **Behaviours** adds Text, Rigid body, Light, Patrol or Chase. **Terrain** paints sparse collision-aware tiles. **Components** adds moving/spinning transforms, moving ledges, hitbox sizing and particle emission. **Prefab** saves and updates reusable objects. **Animation** edits sprite-sheet clips. **Logic → Signals** authors links between stable object IDs and scene events. Use **Assets** for imported images, sounds and prefabs.

## Export a game

Choose **Export**, enter an app name and unique lowercase package ID (for example `com.studio.myquest`), select an icon and orientation, and tap **Build APK**. Save the resulting APK using the Android document picker. Standalone builds start at the first scene; editor Play starts at the selected scene.

This is a **local test-build pipeline**, not a Play Store/AAB publishing service. The editor packages the Gradle-built standalone player with project JSON and referenced media, signs and verifies the APK, asks Android to recognize its launcher, and checks the saved file's bytes. Errors and cancelled saves are not reported as success. Signing uses a device-local Android Keystore identity. Keep the installation and package ID to update a game; uninstalling or clearing app data can destroy projects and the key. Backups preserve project configuration but intentionally do not include signing keys.

## Build and test from source

Use Android Studio, JDK 17, Android SDK platform 35, and Build Tools 35.0.0. Minimum Android version is API 26. Set `ANDROID_HOME` or an ignored `local.properties` (`sdk.dir=…`). Gradle's first build needs the Gradle distribution, Google Maven, Maven Central, and the plugin portal.

```sh
./gradlew :engine:test :projects:test :editor:test :export:test
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`:app:bundlePlayer` builds the standalone player and embeds it as `assets/player.bin`; install the editor APK, not the unsigned player template. See [architecture](docs/architecture.md), [testing and device checklist](docs/testing.md), and the module source directories for implementation. APKs, signing keys, generated build output and local SDK paths are not source files.

## Honest scope

First2D is an expanding independent 2D engine, **not feature-equivalent to Unity**. It is designed as modular Kotlin code with a platform rendering boundary and a custom fixed-step simulation. It currently uses Android Canvas, not OpenGL ES. The player character collides with axis-aligned boxes; rotated boxes and circles are handled by the rigid-body solver only. The three render layers still sort every object on its own, so a child moves with its parent but is drawn in its own layer. The mixer's buses have no gain controls in the editor yet. Lua scripts run in a constrained sandbox with instruction and source-size budgets, but are not a security boundary for hostile project files; users should only run trusted projects. Device-specific APK signing, document-picker round trips and native device/emulator performance still require Android hardware testing. See the testing checklist before publishing or relying on a build for production.
