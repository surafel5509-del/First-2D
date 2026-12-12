# First2D architecture

First2D is an original Kotlin engine and editor, not a wrapper around another game engine. Android supplies the app lifecycle, document picker, audio backend and Canvas implementation. The platform-independent Kotlin simulation and logical UI are shared by the editor and exported standalone player.

The repository uses Gradle 8.11.1, Kotlin 2.1.21, Android Gradle Plugin 8.9.2 and Java 17. Android application modules target SDK 35 and support API 26+. JVM modules keep core game and editor tests independent from Android. The primary source paths below start at `<module>/src/main/kotlin/dev/first2d/<module>/`.

## Modules

- **`engine` — game simulation and rendering contracts.** `core/` contains geometry, fixed-step timing, the game lifecycle and frame metrics. `scene/` owns scenes, worlds, objects and components. `render/` defines the Surface boundary, camera, culling, parallax, scene and terrain rendering. Scene data can carry ambient brightness and bounded world-space point lights; Android Canvas composites a darkness layer with colored radial falloff. The current point lights have no occlusion/shadows and are serialized in project JSON. `tile/`, `sprite/`, `animation/`, `physics/`, `input/`, `effects/`, `audio/` and `script/` provide the independent systems. `physics/PhysicsWorld.kt` remains the purpose-built character/tile collision path; `PhysicsWorld2D.kt` adds a deterministic rigid-body solver for box/circle bodies, impulses, gravity, materials and kinematic motion. Logic includes validated visual input rules and stable-ID scene signals.
- **`projects` — persistence and portable game data.** `Project.kt` defines projects, assets, game build configuration and prefab recipes. `ProjectJson.kt` reads legacy format 1 and current format 2. `ProjectStore.kt` manages local atomic saves and media; `ProjectArchive.kt` validates ZIP backups and restores them under a fresh identity. `Template.kt` and `Starfall.kt` create editable starter projects. `Prefab.kt` resolves reusable prototypes into independent game objects.
- **`runtime` — shared logical UI and game player.** Theme/widgets/input routing, canvas screen, touch controls, player and debugger. The JVM's Java2D test surface is test-only.
- **`platform` — Android boundary.** Choreographer/lifecycle, Canvas view/surface, keyboard, multitouch and virtual accessibility controls. AndroidAudio uses MediaPlayer for device playback.
- **`editor` — authoring environment.** `Studio.kt` coordinates navigation and autosave. `Hub.kt`, `NewProject.kt` and `Dialogs.kt` provide project management. `Workspace.kt`, `scene/EditSession.kt`, `scene/Viewport.kt` and `SceneCanvas.kt` implement scene editing, history and camera gestures. `Panels.kt`, `WorldPanel.kt`, `TileEditor.kt`, `ComponentEditor.kt`, `PrefabEditor.kt`, `AnimationEditor.kt`, `Assets.kt`, `Sounds.kt`, `LogicEditor.kt`, and `SignalEditor.kt` implement the authoring tools. `ExportForm.kt` reports actual build progress and errors.
- **`app` — Android editor host.** `MainActivity.kt` hosts Studio, serializes storage operations and implements Android document intents. ImportImage/ImportSound validate and copy selected media. `GameExport.kt` packages/signs/verifies builds with the device-local Android Keystore and reads back saved APK bytes.
- **`player` and `export` — standalone delivery.** Player depends on platform/runtime/engine/projects, not the editor. The app build embeds its release player template. `GameBuilder.kt` validates project references, packages only standalone runtime assets and referenced media, and signs the APK. `PlayerResources.kt` patches explicitly checked resource slots in the template.

## Data and runtime flow

Project JSON stores ordered scenes, world/controller settings, terrain, signals, object identities/transforms/components, clips, prefab recipes, media descriptions and optional build config. Imported media lives in project-local directories under generated IDs. A project backup contains the manifest plus declared media—not device signing credentials. Export validates the document and produces a self-contained standalone APK.

A game advances on a bounded 120 Hz fixed step. The renderer maps world units through a 2D camera; large worlds are culled, and scene-authored parallax layers render independently. The platform `Surface` abstracts drawing operations, although Android currently uses Canvas rather than GLES. The editor and player both use this same runtime and renderer.

## Android assets and permissions

`app/src/main/assets/` contains original game artwork, sprites and sound presets, Inter fonts with SIL OFL, Lucide-derived icons with their license, and notices. Android permissions are intentionally narrow; projects and imports are app-private, and Android's Storage Access Framework mediates external file selection and destination writing.
