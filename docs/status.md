# First2D status

Last verified: JVM suites and a software-GL editor render. Nothing here is a claim about
Android hardware or Gradle dependency resolution; both are called out under *Unverified*.

## Verified working

All of the following was exercised by executing code, not by inspection.

| Area | Evidence |
| --- | --- |
| Project format | `PASS project / serialization / archive`: encode/decode round trip, format version gate, validation rejections, atomic save with `previous.json` recovery, `.f2d` archive allowlist and path rules |
| Rendering math and Play isolation | `PASS camera / culling / isolated playback`: fit cameras, world/screen mapping, culling bounds, Play never mutates authoring data, scene switching at tick boundaries |
| Editor transactions | `PASS editor / multi-object transactions`: per-edit validation, undo/redo, multi-selection edits, grouping, duplication |
| Gameplay | `PASS movement / triggers / scripts`: Cloud Hop's own `Player.lua` drives Box2D motion, jumps only when grounded, destroys the coin sensor, plays `Audio/Pickup.wav`, and script errors/time limits are isolated |
| Fallback mover | `PASS mover / tiles / raycast`: AABB gravity, landing, tile overlap, downward/upward rays |
| Engine | `PASS engine`: fixed 60 Hz clock with catch-up cap, ordering, duplicate-ID rejection, signal removal during dispatch, one-frame input edges |
| Editor render | Studio rendered at 1440×900, 1000×480 (compact) and 720×1280 through a real GLES JNI context (`docs/screenshot-studio.png`, `docs/screenshot-studio-tablet.png`) |
| Sample scene | Cloud Hop drawn by the runtime renderer: `docs/screenshot-cloudhop.png` |
| HUD and touch | `PASS HUD layout`: anchors, insets and rescaling for all four Cloud Hop widgets; jump/coin label and buttons rendered and a synthetic press on the on-screen right button drives the player (`docs/screenshot-hud.png`) |

## Implemented but not fully exercised

- Studio menus, renamed/duplicated scenes, project templates, `.f2d` share/import, settings
  editing, autosave, responsive drawers and layout persistence.
- Inspector component editors, viewport pan/zoom, selection, move/rotate/scale drag with undo.
- Asset browser grid, thumbnails, folder filter, drag-to-place, import and export hooks.
- Sprite renderer paths for atlases, named regions, normal maps, custom shaders, post
  processing framebuffers, parallax and blend modes (only plain sprite drawing is covered by
  a rendered screenshot).
- Box2D joints, filters, polygon/circle colliders, raycasts and sensor pairs in code; the
  sample uses boxes, circles and sensors.
- Lua API surface (movement, raycast, audio, scene change, HUD text, score, events, log) and
  per-instance sandboxing with a 200k instruction budget per entry point.

## Not implemented yet

These are real gaps. They are not stubs presented as features:

1. **Audio buses and fades** — sounds play at a computed bus volume; no bus graph, fade-in or
   pause/resume. Music streaming is not separate from SFX.
2. **Particles, lighting and shadows** — components, validation and inspector editing exist;
   no renderer consumes them yet.
3. **Tilemap painting and autotiling** — data model, validation and collision support exist;
   the editor has no tile palette or paint tools, and tiles are not drawn by the renderer.
4. **Animation timeline and sprite-sheet slicer** — `Animator` advances frames and fires frame
   events at runtime; the editor shows the clip read-only, with no timeline editing, keyframe
   authoring, slicing or atlas export UI.
5. **UI (HUD) editor** — the runtime HUD renders labels, buttons, images, panels, progress,
   sliders, input fields and containers with anchored layout and touch routing, and the sample
   uses it. The editor has no widget authoring UI yet (drag/resize/align widgets on a HUD canvas);
   widgets are created from menus and edited as JSON.
6. **Debugger/profiler panel** — a text line of FPS, sprites, culled count, batches and texture
   count only. No frame graph, memory sampling or physics debug draw.
7. **Export pipeline** — the exporter protocol, staged Android resources and flavor wiring are
   scaffolded; archive → stage → Gradle → signed APK/AAB has never been run.
8. **Gradle build** — the wrapper and module scripts are written, but dependency resolution
   could not be attempted in this environment. Compilation was verified with a direct Kotlin
   compiler against locally built jars instead.
9. **Android hosts** — editor and game activities/manifests are not written yet; the Android
   module only declares sources, flavors and native extraction.
10. **Streaming, networking, AI, pathfinding, localization, input remapping, plugins** — only
    interfaces or nothing at all.

## How to verify

```bash
./gradlew :verification:run     # prints PASS lines; fails fast on the first broken invariant
```

Without Gradle available, compile with `kotlinc -jvm-target 17` against libGDX 1.14.2,
ktx-app, gdx-box2d and luaj-jse, then run `io.first2d.verification.MainKt` from
`samples/CloudHop`. The suites only need a working directory and plain files.
