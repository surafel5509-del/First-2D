# First2D — Android 2D Game Engine

**Build. Create. Play. Export.**

First2D is an open, modular 2D game engine and visual editor built in Kotlin for Android phones and tablets, capable of designing scenes, writing Lua and visual scripts, editing animations and tilemaps, profiling games live, and exporting **standalone, offline-signed Android APKs** right on device.

## Architecture (Multi-Module Gradle)
- **`:engine`** (pure JVM Kotlin): Core runtime (`Game`, `FixedStep`, `FrameMeter`), **Scene Graph (`SceneTree`, `SceneNode`, `NodeKind`, parent-child transforms, groups, signals, z-index)**, **Physics (`PhysicsWorld2D` w/ Box/Circle/Convex Polygon SAT, layers & masks, Area2D triggers, raycasting, plus `PlatformBody`)**, **Animation (`SpriteAnimation` + `AnimationTimeline`, easing curves, events, `AnimationStateMachine` w/ blending)**, **Effects (`Particles` w/ Fire, Smoke, Rain, Explosions, Sparks, Snow, Trail, Fireflies & custom configs)**, **Rendering (`Surface`, `Camera2D`, `CameraRig`, `TextureAtlas`, `RenderQueue` Z-sorting, `SceneRenderer`, lighting)**, **Scripting (`LuaScriptRuntime` w/ Lua 5.2 sandbox, timers, vars, input, particles, sound, raycast, scene switching + Visual Script + Signals)**, **UI (`CanvasUiRenderer` w/ anchored widgets)**, and **Audio Mixer interfaces**.
- **`:projects`**: Immutable project/scene models, JSON v2 serializer (backwards-compatible optional `parentId`, `zIndex`, `tags`), ZIP backups, prefabs, templates, and starter showcase games.
- **`:runtime`**: Shared `Player`, `CanvasScreen`, responsive `Ui`, `Controls`, and live **Profiler + Console Debugger** (FPS sparkline, heap memory MB, collider outlines, time-scale, single-step, Lua logs/errors).
- **`:platform`**: Android `CanvasActivity`, `CanvasView`, `AndroidSurface` (`canvas.drawOval` + hardware Canvas rendering), accessibility nodes, and **dual-engine `AndroidAudio` (`MediaPlayer` looping music + 8-stream stereo-panned `SoundPool` SFX w/ independent Master/Music/SFX buses)**.
- **`:player`**: Standalone zero-editor, zero-permission Android game shell embedded into exported APKs.
- **`:export`**: Real offline APK packager & v2 signer (`apksig`), manifest/resource table patcher, and strict pre-export validator.
- **`:editor`**: On-device visual studio with Hierarchy (layers, indentation, z-index, tag search), Inspector (transforms, parent reparenting with cycle check, z-index, tags, role, layer), TileMap brush editor, Animation editor, Lighting panel, Prefabs, Signals, Visual Nodes, Lua script editor + template loader, Asset & Audio libraries, **Engine Console & Diagnostics**, Undo/Redo (60 snapshots), and Export Manager.
- **`:app`**: Android launcher bundling the editor and pre-built standalone player.
- **`:kingdoms-core` / `:kingdoms`**: **Kingdoms of War**, a full landscape fantasy strategy game built directly on First2D (see `docs/KINGDOMS_OF_WAR.md`).

## Testing & Building
```sh
# JVM unit tests across engine, projects, editor, export, and Kingdoms of War
./gradlew :engine:test :projects:test :editor:test :export:test :kingdoms-core:test

# Assemble First2D Editor APK (with embedded standalone player)
./gradlew :app:assembleDebug

# Assemble Kingdoms of War standalone debug APK & release AAB
./gradlew :kingdoms:assembleDebug :kingdoms:bundleRelease
```

See `docs/ENGINE_ROADMAP.md` for completed upgrades vs future stages, `docs/architecture.md` for module details, and `docs/TANK_COMMAND.md` for the Tank Command showcase.
