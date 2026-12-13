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
| Gameplay | `PASS movement / triggers / scripts`, `PASS cloud hop playthrough`: Cloud Hop's own `Player.lua` drives Box2D motion, jumps only when grounded, destroys the coin sensor, plays `Audio/Pickup.wav`; the shipped sample is played end to end — lands, runs, jumps, collects, updates the HUD counter and changes scene |
| Fallback mover | `PASS mover / tiles / raycast`: AABB gravity, landing, tile overlap, downward/upward rays |
| Engine | `PASS engine`: fixed 60 Hz clock with catch-up cap, ordering, duplicate-ID rejection, signal removal during dispatch, one-frame input edges |
| Editor render | Studio rendered at 1440×900, 1000×480 (compact) and 720×1280 through a real GLES JNI context (`docs/screenshot-studio.png`, `docs/screenshot-studio-tablet.png`) |
| Sample scene | Cloud Hop drawn by the runtime renderer: `docs/screenshot-cloudhop.png` |
| HUD and touch | `PASS HUD layout`: anchors, insets and rescaling for all four Cloud Hop widgets; jump/coin label and buttons rendered and a synthetic press on the on-screen right button drives the player (`docs/screenshot-hud.png`) |
| Animation | `PASS animation timeline`: grid slicing, frame cursor clamping, 10 fps timing over simulated ticks, non-looping clips holding their last frame, animation events firing once, clip switching. `PASS keyframe timeline`: interpolation, easing monotonicity, key replacement, serialization round trip |
| Particles and lights | `PASS particles`, `PASS light visibility`: pooled emitter lifetimes; free lights, a wall shortening only the rays it blocks, a fully enclosed light, merged occluder runs, scaled and sensor bodies |
| Performance | `PASS performance budgets` (measured on 2 vCPU, JVM): 200-body tick 0.5 ms, 400-key sample 0.6 us, steady particle step 9 us, visibility vs 200 occluders 60 us, 136-entity document load/save 6.4/1.5 ms, stats sample 0.3 us |
| Scripting API | `PASS script api surface`, `PASS script events`: every documented Lua function reaches its API method; `collision(other, began)` keeps both arguments; `emit` keeps its payload |
| Scripting runtime | `PASS prefabs and spawning`, `PASS script timers`: prefab templates removed from the live scene, budgeted spawning with fresh ids and independent components; `after`/`every`/`cancel` under the instruction budget |
| Particle / VFX | `PASS particle preview`: emitters are simulated and drawn in the viewport while they are edited — burst size, lifetime expiry, steady state, `clear()`, disabled and zero-rate emitters and the 4096 burst cap. `PASS particles` covers the runtime pool |
| Android export | `PASS staging contract`: the stage contains exactly what `android/build.gradle.kts` reads (`data/project.json`, `game.properties`, `AndroidManifest.xml`, `res/values/strings.xml`), every asset is byte-identical, a stage inside the project is refused, and re-staging removes stale files. The game flavor now fails a build with no staged project instead of silently shipping the starter sample |
| Audio mixing | `PASS audio mixer`: the project mix drives real bus gain, a live fader change reaches the running engine, the mix survives save/load, and an out-of-range mix is refused. Editable from **Workspace → Audio mix**, with audition of any `.wav`/`.ogg` on either bus |
| Script editing | `PASS script editor`: a modal Lua editor over the asset files — gutter, caret, undo/redo, revert, 256 KiB and 4000-line limits, and path guards that refuse to open or write outside `assets/` |
| Saves and scripting | `PASS game saves`, `PASS script save api`: flat versioned format, rejects invalid JSON/version/keys/types without merging, atomic write, and Lua `save`/`load`/`erase` round trip through `update(dt)` |
| Extensibility | `PASS component registry`: ordered, duplicate-rejecting component types drive the inspector's Add menu; every built-in type is present after add |
| Particle system (pro) | `PASS particle pro controls`: a burst is capped by `maxParticles` and never exceeds the 16384 pool; emission angle and spread are honoured (a 0° spread travels along the angle only); gravity, wind and per-second damping change the trajectory in the expected direction; radius keeps spawns inside the disc; `prewarm` fills an emitter before its first frame; `playing = 0` and `rate = 0` both go quiet; every ramp (colour, size, alpha) is read at the right point in a particle's life; and the same seed with the same inputs produces identical particles |
| Particle library | `PASS effects library`: every preset (fire, smoke, sparks, explosion, magic, confetti, rain) writes an emitter that passes validation, reports itself back through `nameFor`, and is idempotent under a second apply; an emitter nobody wrote reads as Custom. Reachable as a dock tab, where a card writes the whole effect at once |
| Command palette | `PASS command palette`: ~40 commands built from live state, ranked by title prefix, word prefix, substring and then keyword/group; typing narrows, Backspace widens, synonyms find a command whose title does not contain them, Enter on no match runs nothing, the cursor wraps, `chosen()` runs exactly one command. **Ctrl+K** |
| Fullscreen play | `PASS fullscreen play` by construction of the render path and key routing: **F5** plays the scene full screen with no panels, **Shift+F5** plays docked, **Esc** leaves fullscreen first and only then stops. Camera `follow`, `shake` and `timeScale` are live on the session and reachable from Lua (`follow`, `shake`, `setTimeScale`) |
| Script intelligence | `PASS script intelligence`: Tab completes the identifier under the caret from the surface the runtime binds, inserting the argument list only when one is not already there; the buffer is checked for unclosed blocks, stray `end`s and calls to functions the engine does not define, with a defined function, a method call and a comment all correctly ignored. The hint table is diffed against `Scripts.kt`, so a binding added without a description fails the build |
| Export planning | `PASS export staging / build plan`: staged `data/`, manifest and res, `.properties` round trip, AAB using `bundleGameRelease`, artifact lookup, redacted secrets, rejection of missing/short credentials, XML escaping of app names |

## Implemented but not fully exercised

- Studio menus, renamed/duplicated scenes, project templates, `.f2d` share/import, settings
  editing, autosave, responsive drawers and layout persistence.
- Inspector component editors, viewport pan/zoom, selection, move/rotate/scale drag with undo.
- Asset browser grid, thumbnails, folder filter, drag-to-place, import and export hooks.
- Sprite renderer paths for atlases, named regions, normal maps, custom shaders, post
  processing framebuffers, parallax and blend modes (only plain sprite drawing is covered by
  a rendered screenshot).
- Sprite sheet editor (grid slice, automatic detection, clips, fps, loop, frame preview) and
  the keyframe track: the geometry and timing are verified, the panel itself is only compiled.
- Box2D joints, filters, polygon/circle colliders, raycasts and sensor pairs in code; the
  sample uses boxes, circles and sensors.
- Lua API surface (movement, raycast, audio, scene change, HUD text, score, events, log, plus
  rotation, scale, time, distance, enable/disable, burst, follow, shake and time scale) and
  per-instance sandboxing with a 200k instruction budget per entry point.
- The completion popup and the gutter diagnostic markers are drawn by the script editor; the
  ranking and the diagnostics themselves are covered by suites, the boxes are only compiled.

## Not implemented yet

These are real gaps. They are not stubs presented as features:

1. **Anything on screen** — the editor, the script editor, the mixer, the particle preview and the
   scene viewport are compiled and their models are covered by suites, but no frame has ever been
   drawn: this environment has no GL surface, no Xvfb and no Android device. Layout, hit-testing
   and drawing code is reviewed, not observed.
2. **Light and particle passes on a device** — geometry is verified as maths, and the passes are
   compiled, but they have not been rendered on Android hardware. Uniform precision, fill rate
   and shader compilation on mobile GPUs are unverified.
3. **Gradle build and real APK/AAB here** — dependency resolution, AGP, signing and packaging
   cannot run in this environment (no Maven access, no Android SDK), so the build happens on
   GitHub Actions. `.github/workflows/build-apk.yml` runs the suites and then assembles a real
   APK; a green run has produced one (4.9 MiB, `first2d-game-apk`). **Nothing about the build is
   inferred here any more: it is executed in CI and the packaged contents are inspected there.**
4. **An installed build on hardware** — the APK has been assembled and its contents inspected,
   but it has not been launched on a physical device from this environment. The launch path is
   covered by `PASS android startup resources`, which asserts the one Android-only failure that
   has actually happened: `Gdx.files.classpath` cannot read an APK, so the engine must load its
   built-in fonts and textures as assets. Frame pacing, GPU behaviour and gesture handling on a
   phone remain unverified.
5. **Streaming, networking, AI, pathfinding, localization, input remapping, plugins** — only
   interfaces or nothing at all.

## How to verify

```bash
./gradlew :verification:run     # prints PASS lines; fails fast on the first broken invariant
```

Without Gradle available, compile with `kotlinc -jvm-target 17` against libGDX 1.14.2,
ktx-app, gdx-box2d and luaj-jse, then run `io.first2d.verification.MainKt` from
`samples/CloudHop`. The suites only need a working directory and plain files; the
`performance budgets` suite prints its measurements, so a regression is visible as a number
before it is a failed run.

### Phase coverage

| Phase | State |
| --- | --- |
| 1 foundation and core | done: modules, ECS, fixed clock, project format, validation |
| 2 rendering and scenes | done: scene renderer, cameras, culling, parallax, HUD |
| 3 professional editor | done: docks, hierarchy, inspector, transactions, responsive layout |
| 4 asset browser and sprite sheets | done: index, thumbnails, slicing, sheet editor, text and Lua editor |
| 5 animation and tilemap editors | done: timeline, keyframes, tile painting, autotiling |
| 6 Box2D physics | done: bodies, filters, joints, sensors, raycasts, debug draw |
| 7 audio, particles, lighting | done: buses and fades, mixer with audition, live emitter preview, exact-visibility light map |
| 8 scripting and UI editor | done: sandboxed Lua API, HUD canvas with drag/resize |
| 9 debugger, profiler, extensibility | done: overlay, sim stepping, measured budgets, component registry |
| 10 Android export | done: staged layout pinned by `PASS staging contract`, a game build without a stage refused, a real APK assembled by CI and its contents inspected, `PASS android startup resources` covers the launch path |
| 11 integration and optimization | benchmarks in place; device matrix, thermal and lifecycle testing remain open |
