# First2D architecture

First2D is split into four Gradle modules with a strictly one-way dependency chain:

```
app ──▶ editor ──▶ renderer ──▶ core
                              (pure Kotlin, no Android)
```

The split is not cosmetic. `core` contains everything that decides *what the game is* and
*how it behaves*; it can be exercised on a desktop JVM. `renderer` turns that state into
pixels. `editor` is product UI. `app` is the only place that touches Android platform
services (Activity, pickers, files, sharing).

---

## 1. Core (`:core`)

### 1.1 Data model (`com.first2d.core.model`)

| Type | Role |
|---|---|
| `Vec2`, `Rect2`, `F2Color`, `Transform2D` | Math/colour primitives; `F2Color` avoids `android.graphics.Color` so the core stays Android-free |
| `Scene`, `SceneCamera` | A level: size, sky colours, camera, ordered `GameObject` list, optional next scene |
| `GameObject` | Stable id, name, layer, visibility/lock, `Transform2D`, component list |
| `Component` (sealed) | `SpriteRenderer`, `BoxCollider`, `PlatformerController`, `Collectible`, `Goal`, `Animator`, `Enemy`, `Hazard`, `Checkpoint`, `Mover`, `Logic` |
| `LogicRule` | Declarative "when *trigger*, do *action* to *target object*" rule, gated by a coin threshold |
| `GameSettings` | Lives, time limit, master volume, play preferences |
| `GameProject` | Project name, scenes, assets, start scene, `GameSettings`, `BuildSettings` |
| `AssetInfo` | Imported file (`assets/...`) or builtin art (`builtin:...`) |

Components are the unit of behaviour. The editor, physics and renderer all read the same
component list, so *editing* and *playing* cannot drift apart. Adding a behaviour means
adding a component type plus its JSON mapping, painter (if visual) and runtime system.

### 1.2 JSON (`com.first2d.core.json`)

A strict, dependency-free recursive-descent parser and a pretty-printing writer.
Deliberately strict: trailing commas, comments, single quotes and leading zeros are
rejected because project files are machine-written and corruption must fail loudly.
`CoreChecks` round-trips strings with quotes, newlines, control characters and emoji.

### 1.3 Project format & persistence (`com.first2d.core.data`)

On-disk layout inside the app's private storage:

```
files/first2d/projects/<projectId>/project.json     header: name, settings, build, assets, scene order
files/first2d/projects/<projectId>/scenes/<id>.json one scene each
files/first2d/projects/<projectId>/assets/<file>     imported art
```

Design decisions:

* **Scenes are separate files.** Autosave rewrites one small scene; a corrupt scene cannot
  take the whole project down.
* **`formatVersion` guards compatibility.** Readers reject files from a newer version with
  an actionable message; missing keys get documented defaults so old projects load.
* **Atomic writes.** `FileProjectStorage` writes a `.tmp` sibling and renames it, so a
  crash mid-write cannot truncate the previous save.
* **`ProjectStorage` is an interface.** Android uses `FileProjectStorage`; JVM tests use
  `InMemoryProjectStorage`.

`ProjectRepository` provides save/load/list/duplicate/rename/delete at project granularity,
plus `saveScene`/`saveProjectHeader` for the editor's incremental autosave.

### 1.4 Editing commands (`com.first2d.core.editor`)

Every mutation is a `SceneEdit` value (`MoveObject`, `SetTransform`, `AddComponent`,
`ResizeScene`, …) applied by `SceneEditor`, which returns a **new** `Scene` plus an optional
human message. Consequences:

* undo/redo = keeping previous scene values (no diffing);
* the editor UI contains no mutation rules — it can only ask;
* rules are unit-tested without Compose or Android (locked objects don't move, one player
  per scene, component uniqueness, grid snapping, name de-duplication).

`ObjectTemplate` is the "+ Add" palette; it produces ready-made game objects.
Structural bulk edits live beside it: `SceneEditor.align`, `distribute`, `duplicateMany`,
`deleteMany`, `moveMany` and `paintGrid` (tile brush with an inclusive cell rectangle), all
returning one `Scene` + message so a group action is one undo step.

### 1.4b Level validation (`com.first2d.core.editor.LevelValidator`)

Design-level review that no structural rule can express: missing player/goal, goal buried
inside solid geometry, more than one player, coins above jump height, logic rules pointing
at deleted objects, objects outside world bounds, hazards without colliders and scenes
with no solids. `validate(scene)` and `validateProject(project)` return `Report`s
(`errors`, `warnings`, `infos`, human `summary`). It runs from the toolbox, and again
inside export so a shipped bundle has been reviewed.

### 1.5 Runtime (`com.first2d.core.play`)

* **`GameLoop`** — fixed 60 Hz accumulator, interpolation alpha, hard 100 ms frame clamp,
  so stutter never causes tunnelling.
* **`GameWorld`** — one scene's simulation. Input is a normalised `PlayerInput`
  (`horizontal`, `jumpPressed` edge, `jumpHeld`). Movement uses acceleration toward a target
  speed; gravity, coyote time, jump buffering and jump-cut are implemented in the
  controller. Collision is axis-separated AABB against solid colliders (move X, resolve;
  move Y, resolve; grounded/head-bump detection). Triggers are overlap-tested separately.
  Collectibles and goals emit `PlayEvent`s. The camera follows the player with exponential
  smoothing clamped to world bounds. A player buried in geometry at load is nudged free.
* **Gameplay systems (v2):** enemy walkers turn at walls/edges and flyers follow a sine
  path; a downward overlap on a stompable enemy defeats it and bounces the player while a
  side hit costs a life; hazards (spike/lava/saw) cost a life and respawn at the last
  checkpoint; checkpoints latch once per run; moving platforms are kinematic solids that
  carry the rider; logic rules fire on coin count, checkpoint and goal events and
  enable/disable/toggle/push target objects. `Animator` advances frame clocks per tick and
  both the editor canvas and play mode sample the same frame index.
* **Lives and time.** `PlaySession` tracks lives, deaths and elapsed run time against
  `GameSettings.lives` / `levelTimeLimit`, with a distinct `GameOver` terminal state.
* **Effects.** A pooled `Particles` system consumes `PlayEvent`s; `SoundBank` maps the same
  events to synthesis recipes, so audio and visuals can never disagree about what happened.
* **`SoundBank`** — one place that decides which cue an event plays and how that cue is
  synthesised (waveform, pitch sweep, envelope). The app renders the recipes to WAV for
  `SoundPool`; the core stays Android-free, so audio behaviour is testable.
* **`PlaySession`** — running/paused/finished state machine on top of `GameWorld`, owns
  restart and scene transitions, collects human-readable messages for the editor console.

The same `GameWorld` will drive the standalone player runtime; nothing about it depends on
the editor.

### 1.6 Export (`com.first2d.core.export`)

`GameExporter.validate` produces fatal issues (block export) and warnings (allowed), and
runs `LevelValidator` over every scene so design errors appear in the build log too.
`prepare` refuses to run with fatal issues and freezes the project into a `PreparedExport`.
`GameBundle` writes the actual `.f2d` ZIP with a verified entry list. See
[EXPORT.md](EXPORT.md).

---

## 2. Renderer (`:renderer`)

### 2.1 `WorldView`
Pure camera maths: `worldToScreen`, `screenToWorld`, visible-rect culling, pan and
zoom-around-a-point. Editor hit-testing and painting share it, so a tap always lands where
it looks.

### 2.2 `ScenePainter`
Stateless immediate-mode drawing of a scene: gradient sky + vignette, per-object sprites
(bitmap, tiled bitmap, or flat rounded box fallback, animated frames), hazard/checkpoint/
enemy/lift markers, a baked lighting pass with glowing lamps, labels, grid, dashed world
bounds, selection chrome with corner handles and a name badge, collider overlay, marquee,
axis gizmo, and a tile-paint preview. It takes a `TextureProvider`, so the same painter serves the editor and play mode.

Immediate mode is a deliberate milestone-1 choice. The painter's inputs are already
render-agnostic; a future OpenGL ES backend implements the same draw list (or the painter
is replaced behind `SceneViewportView`).

### 2.3 Procedural art (`art/BuiltinArt`)
Built-in sprites are drawn with `Canvas` paths at 2× world scale and cached: hero with
scarf and hair, spinning-look coin with star, grass tile, waving flag, crate, parallax
hills, clouds, sun. No binary art in the APK, identical on every device, crisp at any zoom.

`AssetImageCache` decodes imported images with `inSampleSize` so a 12 MP photo never
exhausts the texture budget.

---

## 3. Editor (`:editor`)

### 3.1 State (`state/EditorState`)
Single source of truth, Compose-observable: routing, project list, open project/scene,
selection, camera/zoom/viewport, tools, grid, console, play session and build metadata.
All persistence runs on `Dispatchers.IO`; autosave is a 700 ms debounce with snapshot-based
writes (closing a project cannot race the final save). Undo/redo keep scene snapshots;
drag gestures call `beginGesture`/`gestureEdit`/`endGesture` so one drag is one undo step.

### 3.2 Viewport (`ui/editor/SceneViewportView`)
A custom `View` rather than a Compose Canvas because the editor needs:

* multi-touch object dragging plus pinch-zoom around the pivot;
* a redraw path independent of Compose recomposition;
* a `Choreographer` play clock so Play runs at display rate regardless of UI state.

`ViewportSnapshot` is the immutable per-frame input from Compose; callbacks report
selection, drags, camera changes and viewport size back to `EditorState`. The view never
reads Compose state directly.

### 3.3 Design system (`design/`)
`Theme.kt` holds a graphite palette and Manrope typography (bundled, OFL).
`Icons.kt` is a 60+ glyph icon set drawn as vectors on a 24-unit grid — consistent stroke
weight, no icon package.
`Components.kt` is the component library (buttons, fields, switches, panels, dialogs,
pills, console lines, banners) that gives every screen the same look and touch behaviour.

### 3.4 Screens (`ui/screens/`)
Welcome, dashboard, new project, settings, asset manager, build & export; plus the scene
editor composition (`ui/editor/`) with toolbar, hierarchy, viewport overlays, inspector,
console dock and play HUD. `ui/First2DApp.kt` routes between them and handles system back.

---

## 4. App (`:app`)

`MainActivity` owns the window (dark, fullscreen, landscape, cutout), builds the storage
and repository, wires the image picker (Photo Picker on API 33+, `GetContent` before),
creates the `BuildController` writing to `getExternalFilesDir()/exports`, and provides
sharing via a `FileProvider`. It is the only module aware of `Activity`.

---

## 5. Threading and lifecycle

| Work | Thread |
|---|---|
| Compose state, viewport input | Main |
| Project/scene save, load, list, duplicate | `Dispatchers.IO` |
| Image decode/import | `Dispatchers.IO` (pick result callback) |
| Play simulation | Main, driven by `Choreographer` (cheap; scene sizes are small) |
| Export packaging | `Dispatchers.IO`, result marshalled back to Main |

Backgrounding (`onStop`) flushes the current scene; leaving a project saves and returns to
the dashboard.

---

## 6. Extending First2D

* **New component:** add a `Component` subtype, JSON encode/decode in `ProjectFormat`, an
  inspector section, and a runtime system in `GameWorld`. Add checks to `CoreChecks`.
* **New object template:** add an `ObjectTemplate` entry.
* **New renderer backend:** implement the painting contract used by `SceneViewportView`
  and swap the view's painter; `WorldView` is already backend-neutral.
* **New screen:** add a `Screen` enum value, a composable, a branch in `First2DApp` and a
  back handler.
