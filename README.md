# First2D

**First2D is an original, offline-first 2D game engine and editor for Android, written in Kotlin.** Create, edit, save, play, and export self-contained Android APKs on the device. Its editor and exported games share the same Kotlin simulation and renderer; the standalone game contains no editor. First2D is not Unity and does not use Unity, Unreal, Godot, or another engine as its foundation.

![First2D scene editor with Forest Quest open, hierarchy on the left and the player's inspector on the right](docs/editor.png)

*Shared Kotlin UI rendered by the JVM test surface.*

## What it can do

- **Projects and scenes:** create from templates, open, duplicate, rename, search, sort, delete, autosave, edit multiple scenes, and make portable ZIP backups. Restore a backup as an independent project. Five built-in starters include the editable, two-scene **Starfall Ridge** showcase.
- **Worlds and cameras:** worlds up to 15,360 × 8,640 authoring units, following or fixed camera, culling, parallax layers, editable movement/gravity/jump settings, and independent world geometry per scene. Scene rendering now supports ambient dimming and soft colored point lights; authoring controls, occlusion shadows and light animation are not yet provided.
- **Editor:** landscape, touch-first hierarchy and inspector, selection, move/rotate/scale, panning, pinch zoom, grid/snap, undo/redo, scene framing, and compact-screen layouts.
- **Art and tiles:** PNG/JPEG/WebP imports, sprite sheets and animation clips, reusable prefabs, sparse terrain painting/fill/erase, tile collision, layers, and image/audio libraries. Included art and audio assets are original to this project.
- **Simulation:** fixed-step game loop, platform and top-down controllers, keyboard/touch controls, collision and tile maps, moving ledges, springs, checkpoints, hazards, particles, and audio cues. The engine now also exposes a deterministic rigid-body physics API with circle/box collision, static/kinematic/dynamic bodies, materials, impulses and force integration.
- **Gameplay logic:** beginner-friendly event/condition/action links and object-targeted scene signals. Signals support start, contact, leave and simulation timers; conditions; show/hide/toggle, messages and scene transitions. Invalid links are reported in Play and export validation.
- **Test and build:** in-editor Play, pause/restart, runtime debugger, collider view, counters/timing, slow motion and single-step. Build, sign, verify and save a standalone APK using the on-device pipeline.

## Try the showcase

On Home choose **Play demo** to run Starfall Ridge without changing the library, or **Edit a copy** to get an independent editable project. The beacon trail is a scrolling platform game; the lighthouse vault is a top-down scene with a signal-operated gate. Move and jump using the on-screen controls or keyboard. The demonstration is built from ordinary project data, sprites, prefabs, sounds and logic—not a special-case game implementation.

To create your own project, use **New project** and choose a starter. In Hierarchy, manage scenes and their backdrops. Select objects on the stage or in the list. Drag to move, pull a corner to resize, or select Rotate / Scale. Drag empty space to pan; pinch or use the zoom controls. Grid and snapping are independent. Use the Inspector to adjust transforms, roles, sprites and components. Undo and redo are available for scene edits.

**World** configures each scene's dimensions, camera tracking, controller speed and gravity. **Terrain** paints sparse collision-aware tiles. **Components** adds moving/spinning transforms, moving ledges, hitbox sizing and particle emission. **Prefab** saves and updates reusable objects. **Animation** edits sprite-sheet clips. **Logic → Signals** authors links between stable object IDs and scene events. Use **Assets** for imported images, sounds and prefabs.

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

First2D is an expanding independent 2D engine, **not feature-equivalent to Unity**. It is designed as modular Kotlin code with a platform rendering boundary and a custom fixed-step simulation. It currently uses Android Canvas, not OpenGL ES. Hierarchy provides three render layers, not arbitrary parent/child transforms. Collision shapes are primarily axis-aligned. Visual logic is intentionally constrained to validated nodes and signal links rather than unrestricted code. Device-specific APK signing, document-picker round trips and native device/emulator performance still require Android hardware testing. See the testing checklist before publishing or relying on a build for production.
