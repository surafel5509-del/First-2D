# Verification

The suites in `verification/` are executable checks, not a checklist. Each one runs real code
with real project data and fails the build on the first broken invariant, so a regression in a
shipping path is a red run rather than a slower game.

```bash
./gradlew :verification:run
```

It prints one `PASS` line per suite and exits non-zero on the first failure. The run currently
covers **36 suites**:

| # | Suite | What it proves |
|---|---|---|
| 1 | project / serialization / archive | encode/decode round trip, format gate, validation rejections, atomic save with recovery, `.f2d` archive allowlist |
| 2 | camera / culling / isolated playback | fit cameras, world/screen mapping, culling bounds, Play never mutates the document |
| 3 | editor / multi-object transactions | per-edit validation, undo/redo, multi-selection, grouping, duplication |
| 4 | component registry | ordered, duplicate-rejecting component types; every built-in marks itself present |
| 5 | movement / triggers / scripts | Cloud Hop's own Lua drives motion, jumps when grounded, destroys the coin sensor |
| 6 | music routing | bus volumes reach the audio host and music is routed separately from SFX |
| 7 | HUD layout | anchors, insets and rescaling for all four sample widgets |
| 8 | tilemap painting | paint, autotile variants, animation regions and collision toggle |
| 9 | mover / tiles / raycast | AABB gravity, landing, tile overlap, downward and upward rays |
| 10 | cloud hop playthrough | the sample lands, runs, jumps, collects, updates the HUD and changes scene |
| 11 | game saves | flat versioned format, hostile input rejected without merging, atomic write |
| 12 | prefabs and spawning | definitions excluded from the live scene, budgeted spawning, independent copies |
| 13 | script timers | `after`/`every`/`cancel` fire on time, once, and stop with their script |
| 14 | script api surface | every documented Lua function reaches its API method |
| 15 | script events | `collision(other, began)` keeps both arguments, `emit` keeps its payload |
| 16 | hud text input | focus rules, editing, bounds, submit, cancel and field switching |
| 17 | script save api | Lua `save`/`load`/`erase` round trip through `update(dt)` |
| 18 | asset index / slicing | digests, duplicates, references, grid and automatic slicing geometry |
| 19 | animation timeline | frame cursor, 10 fps tick timing, non-looping hold, one-shot frame events |
| 20 | keyframe timeline | interpolation, easing monotonicity, key replacement, serialization |
| 21 | particles | pooled lifetimes, burst and rate emission, size interpolation |
| 22 | shadow geometry | fan construction and shadow projection bounds |
| 23 | light visibility | free lights, a wall, an enclosed light, merged occluders, scaled and sensor bodies |
| 24 | audio buses | SFX and music buses, fades, streaming and mix changes |
| 25 | frame statistics | rolling fps, worst frame, budgeted drops and peaks |
| 26 | export staging / build plan | stage, manifest, AAB task, artifact lookup, redacted credentials |
| 27 | performance budgets | measured tick, sampling, particle, visibility, IO and stats costs |
| 28 | staging contract | exact staged layout the Android module reads, byte-identical assets, stage-inside-project refused, re-stage replaces stale files |
| 29 | undo budget | UTF-8 byte budget, minimum of one step kept, eviction bound, byte-heavy text |
| 30 | particle preview | burst size, lifetime expiry, steady state, clear(), disabled and zero-rate emitters, burst cap |
| 31 | audio mixer | bus gain from the saved mix, live mix changes, persistence, out-of-range rejection |
| 32 | script editor | buffer/caret invariants, undo and redo, joins, revert, validation, path guards |
| 33 | engine | fixed clock, ordering, duplicate ids, signal removal during dispatch, input edges |
| 34 | ci staging | `CiStage` expands a project directory into the layout the Android module reads |
| 35 | android resources | manifests, themes, launcher icons and where each flavor's `app_name` may live |
| 36 | android startup resources | no APK-reachable code reads its own resources through `Gdx.files.classpath`, both resource trees are mounted as assets, and every built-in the engine names exists |

The last three are the ones that keep an installed build from closing on launch. `classpath` works
on a desktop JVM and cannot read an APK, which is exactly the kind of difference no desktop run can
catch, so it is asserted against the source rather than trusted.

## What a suite may assume

* A working directory containing `samples/CloudHop`, or a parent of one. `sampleRoot()` walks up
  from the process directory, so the suites run from the repository root or from the sample.
* No GL context. Rendering math, slicing geometry, particle simulation and light visibility are
  pure functions and are tested as such. Anything needing a real surface is called out as
  unverified in [status](status.md).
* No Android SDK, no Gradle, no network. The suites avoid both, which is why
  `performance budgets` measures the JVM paths rather than device frames.

## Reading the output

`performance budgets` prints its measurements before asserting them, so a regression shows the
number that changed:

```
    simulation tick (200 bodies): 0.525 ms
    keyframe sample (400 keys): 585.6 ns
    particle step (steady pool): 9.2 us
    visibility (200 occluders): 59.9 us
    document load/save (136 entities): 6.41 / 1.50 ms
    stats sample: 308.1 ns
```

Thresholds are several times the observed cost on a two-core container, so a slower CI machine
does not fail while a change that allocates in a hot loop or goes quadratic still does. The
light-visibility entry exists because the first measured run was 1.98 ms per light; the current
cost is the result of distance culling and nearest-first ray ordering.

## Adding a suite

Write a `fun nameChecks()` that calls `suite("name") { ... }`. `check()` and `rejects()` fail the
run; use them for invariants, not for logging. Register the call in `Main.kt`. Prefer driving the
real code path — a suite that re-implements the logic it checks proves nothing.
