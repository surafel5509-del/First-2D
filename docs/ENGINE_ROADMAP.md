# First2D Engine Upgrade Roadmap & Honest Status

This document tracks the transformation of **First2D** into a full-featured Android 2D game engine while preserving 100% compatibility with existing projects and tests.

## Completed & Verified in This Release
- **Scene Graph & Node System** (`:engine/node/SceneGraph.kt`, `:engine/scene/Scene.kt`, `:projects/ProjectJson.kt`): Typed `NodeKind` (14 engine node types), hierarchical parent-child transform composition, cycle prevention, visibility propagation, groups, pub/sub signals, persistent optional `parentId`, `zIndex`, and `tags` (with child detachment on parent delete + full Undo/Redo).
- **Physics Engine Upgrade** (`:engine/physics/Geometry2D.kt`, `:engine/physics/PhysicsWorld.kt`): Convex Polygon SAT collision, 32-bit collision layers & masks, `Area2D` trigger sensors (`ENTER` / `STAY` / `EXIT`), and raycasting across Box, Circle, and Polygon shapes.
- **Animation Timeline & State Machine** (`:engine/animation/AnimationTimeline.kt`): Keyframe property tracks, 5 easing curves (`LINEAR`, `STEP`, `EASE_IN`, `EASE_OUT`, `EASE_IN_OUT`), animation events, and `AnimationStateMachine` with parameter/flag transitions and linear cross-fade blending.
- **Particle System Upgrade** (`:engine/effects/Particles.kt`): Added `FIRE`, `SMOKE`, `RAIN`, and `EXPLOSION` presets alongside `ParticleConfig` and `emitCustom(...)` on an expanded 512-slot fixed pool.
- **Expanded Lua Scripting & Timers** (`:engine/script/LuaRuntime.kt`, `:engine/core/Game.kt`): Added `game.input`, `game.emit`, `game.sound`, `game.score`, `game.total`, `game.time`, `game.scene`, `game.find`, `game.set_var`/`game.get_var`, deterministic `game.after(seconds, fn)` timers, and `game.raycast(x1,y1,x2,y2)`.
- **Rendering Utilities** (`:engine/render/Atlas.kt`): `TextureAtlas` region mapping, `RenderQueue` layer/Z-sorted batching, and `CameraRig` multi-camera switching with smooth follow & screen shake.
- **Responsive UI Widget Library** (`:engine/ui/CanvasUi.kt`): 9-point anchor presets and stateless `CanvasUiRenderer` (`PANEL`, `LABEL`, `BUTTON`, `IMAGE`, `PROGRESS_BAR`, `HEALTH_BAR`, `SLIDER`).
- **Dual-Engine Multi-Channel Audio** (`:engine/audio/Audio.kt`, `:platform/AndroidAudio.kt`): Added `MediaPlayer` looping music + 8-stream stereo-panned `SoundPool` SFX with independent Master, Music, and SFX buses while keeping long-clip `onEnd` callbacks accurate.
- **Live Console, Memory Profiler & Editor Diagnostics** (`:runtime/Debugger.kt`, `:editor/Panels.kt`, `:editor/EngineSheets.kt`): Added Profiler/Console tabs with live Lua logs/errors and JVM heap usage MB, Hierarchy indentation/z-index badges/tag search, Inspector Parent/Z-Index/Tags controls, and Engine Console sheet with live diagnostics and Lua template loaders.

## Honest Architectural Limitations & Next Stages
To keep every claim grounded in actual working code:
- **Graphics backend**: First2D currently renders through Android **Canvas** (`Surface`) rather than OpenGL ES 3.0 / Vulkan; custom GLSL shaders are therefore planned for a future GPU renderer stage.
- **Rigid-body rotation & Box2D parity**: `PhysicsWorld2D` supports boxes, circles, convex polygons, layers/masks, triggers, and raycasting without angular inertia/joints.
- **Visual Timeline & UI Designer screens**: `AnimationStateMachine`, `TimelineClip`, and `CanvasUiRenderer` are implemented and unit-tested in `:engine`, ready for dedicated touch-UI drag-and-drop editors in a follow-up editor pass.
- **Asset importers**: PNG/JPG/audio import works on device today; SVG vector rasterization, WebP/font bundle importers, and folder trees are planned next.
- **Offline APK export**: Already real and v2-signed via `apksig` (`:export`); configurable minSdk/targetSdk selectors and release keystore management are natural future upgrades.
