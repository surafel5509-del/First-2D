# First2D architecture and delivery plan

**Starting point (12 Dec 2026).** `40558c5` contained a ten-byte README and no code, build or assets. The development container is Linux x86-64 (two CPUs, ~4 GB RAM), initially without a JVM, SDK, device or emulator. This document is a design and work order, not a declaration of shipped features. See [verification](verification.md) for the executable suites and [status](status.md) for what is
verified, partly verified and not implemented.

## Boundaries

Two **applications**, one runtime. `editor` is an authoring tool, not part of a shipped game. Android's `editor` and `game` flavors have different entry points, dependencies, manifests and data. The game flavor must never select a project from the editor's private storage or load editor classes. Build credentials belong only to the host signing tools. A desktop launcher is a development host of the same editor, not a different implementation.

```
android:editor  / desktop  -> editor -> runtime <- android:game
                                |         |
                                |         +--> graphics, audio, lighting, Scene2D HUD
                                |         +--> physics (Box2D), scripting (LuaJ)
                                |         +--> systems (animation, tilemap, particles)
                                +------------> project, assets
                                                   |
                                               engine
                                          (model, ECS, time,
                                           input, signals)
```

Gradle separates dependencies with different responsibilities or native requirements. Closely coupled systems are separate packages/files within a module, not artificial Gradle leaves. `engine` has no GL, Android, filesystem or third-party classes. The runtime is the composition root for native services; systems do not import activities or look up editor singletons. An authoring document is a versioned value graph. No texture handles, native body pointers, clocks, thread handles, Undo buffers, VM globals or credentials in it.

### Ownership and invariants

* One render thread owns scene mutation, Scene2D, Box2D and GL. Pass file picker results back via the backend event queue. Asset imports and archive creation should run away from drawing. Never hand a mutable scene to a background writer. Use app-private storage and Android's Storage Access Framework, not broad filesystem permissions.
* A scene is a flat ECS store with stable positive IDs, a mandatory transform and optional typed components. Grouping is organizational, not a second transform hierarchy. Build lookup and ordered rendering indices at structural changes. Do not use mutable list positions as identity. Systems own ephemeral state keyed by entity ID. Event delivery and scene changes must occur outside locked physics steps.
* World coordinates are pixels, +X right, +Y up, center pivot, degrees CCW. Physics alone converts pixels to metres. Image rectangles are top-left origin. Game input is remapped from physical keys/touch, never inferred from editor pointer state. A bounded fixed-step accumulator drops excess backlog after a stall. Simulation pause, single-step and OS pause are distinct. No promise of bitwise determinism across devices.
* Play creates a private runtime copy. Stop disposes native systems, voices, timers and input handlers, **never** commits simulated state into the document. Own GPU caches at project scope; retire them when switching projects or replacing assets. Recreate size-dependent targets on resize. Draw the HUD after world effects. Always restore viewport, batch, blend state and projection around panel rendering.
* Edits are transactional. Coalesce pointer drags into one history entry. Validate at input, file and packaging boundaries. Use bounded undo and atomic file replacement with a previous-good backup. Keep per-device workspace state outside exported project data. Assets use portable relative names; do not serialize platform paths or deserialize arbitrary JVM classes.
* Lua receives explicit value functions, never arbitrary JVM objects. No package/IO/OS/Java/debug access. Limit source and work per callback. A scripting API is **not** an OS isolation boundary: treat projects, shaders and media as trusted content until isolated execution and adversarial resource tests exist.
* The Android editor exports a portable data archive. An SDK host builds that data with a fixed, reviewed Android template. Do not execute Gradle code supplied by projects. Debug APKs use Android debug signing. Sign releases on the host, never on a project contributor's device or in project files. An AAB is for distribution, not directly installable.

## Implementation order and gates

Each row is an increment with a gate, not a parallel checklist. A gate that cannot run locally stays open.

| Phase | Working increment | Evidence required |
|---|---|---|
| 1 | Kotlin DSL modules, core ECS, project format | compiler, fixed-step, ID, round-trip, corruption and recovery tests |
| 2 | libGDX scene renderer and camera, isolated player | viewport transforms, ordering/culling tests, draw a scene |
| 3 | Android-first editor, touch workspace and edit transactions | selection/history, playback isolation, narrow and wide UI checks |
| 4 | indexed import, sprite slicing and atlas output | duplicate, bounds, alpha and reimport tests |
| 5 | clips, keyframes, animation and tile tools | timeline crossing, fills, layer and sheet tests |
| 6 | Box2D and inspector bridge | native stepping, collision, masks, ray and disposal tests |
| 7 | audio, particles, lights | lifetime, mixing and GL checks; mobile GPU/audio sign-off |
| 8 | restricted Lua and HUD input | denial, quota, callback and interaction tests |
| 9 | diagnostics, logging and profiling | counters compared with known workloads |
| 10 | data archive to Android app | reject invalid exports; build, sign, verify and install on SDK host |
| 11 | integration and optimization | repeatable benchmarks plus Android lifecycle, thermal, memory and device matrix |

### Longer-term scaling

Use the ID/index boundary for chunk residency and per-region broad-phase queries. Keep asynchronous decoded assets behind explicit ownership/byte budgets; upload on the render thread. Native plugins should supply registered component codecs, migrations and systems at build time, not arbitrary executable code in a project. AI/navigation can consume a read-only collision grid. Version saved-game data separately from project documents; store game state against stable IDs, not object graphs. Translated strings should be keyed resources with fallback fonts. Networking needs an authoritative protocol, input sequencing, interpolation and migration policy; it is not provided by a fixed timestep. Test these designs against actual games before committing to an ABI.
