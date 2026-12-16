# First2D 1.0.0 — behaviours, physics, lighting and scripting

This release grows the original Kotlin engine and Android editor while keeping the editor, simulation and standalone player on one shared runtime. Projects saved by 0.2.0 open unchanged, and a game without lights or rigid bodies plays as before.

## Major additions

- **Behaviours** on any object, authored in the Inspector: Text, Rigid body, Light, Patrol and Chase, up to eight per object.
- **Parenting:** an object's transform becomes an offset from its parent's pivot and follows it; up to 16 levels, cycles rejected. Each object keeps its own size and layer.
- **Rigid-body solver:** swept broad phase, clipped two-point contacts, warm starting, position correction, distance and revolute joints, sensors, island sleeping and raycasts. Bodies exist only on objects with a Rigid body behaviour; the player pushes dynamic ones.
- **Camera rig:** dead zone, look-ahead, smoothing, zoom and shake advanced on the fixed step, with render interpolation between steps. Authored in **World → Camera**; the defaults reproduce the earlier window exactly.
- **Lighting:** lights that travel with their object and can flicker, and soft shadows cast by platforms and walls (**World → Physics**). The editor canvas shows the result as play mode renders it.
- **Lua toolset:** timers, tweens with eleven easings, touch handlers, camera shake and zoom, A* paths, raycasts, particle bursts, object spawning and removal, sound, and persistent `save.*` values. Scripts find objects with `game.id(name)` and play imported sounds by their library name. The full reference is [LUA_SCRIPTING.md](LUA_SCRIPTING.md).
- **Audio mixer:** Music, Effects, Ambience and Interface buses, a master gain, a polyphony limit and voice stealing. The Android backend plays one MediaPlayer per voice, so effects overlap and music keeps its own channel.
- **Profiler:** each fixed step is timed per system, and the debugger lists the heaviest.
- **Saved games:** editor Play keeps one save per project and a standalone game keeps one per install. The editor's pause card offers **Reset save data**.
- **Lantern Grove**, a starter built from these features: a light the player carries, patrolling wisps, a moth that follows the light, and ledges that cast shadows (**New project → Lantern Grove**).
- **Project format 3.** The editor reads formats 1 to 3 and writes 3. Opening an older project never rewrites it until the project is saved.

## Fixes

- **Scene lighting** sheet: **Add point light** no longer overlaps the sheet's close button.

## Changes to existing scenes

**Lights are drawn with a different model.** Before, a light was a hole cut in a darkness overlay, so whatever a light was attached to stayed dark. Now a light thins the darkness across its reach and adds a touch of its own colour over the same pixels, and the whole scene is composited once. Scenes without lights are unchanged. Two existing starters have lights and look different: the second Starfall Ridge scene, **Lighthouse vault**, and Tank Command's **Operation Sandstorm**.

**The solver upgrade cannot change an existing game.** In 0.2.0 no scene object could carry a rigid body, so the new solver acts only where a Rigid body behaviour has been added.

## Verification and limitations

239 JVM tests pass: 138 engine, 19 projects, 78 editor and 4 export. They run the real runtime, renderer and editor hit targets. That includes playthroughs of Starfall Ridge and the Forest Quest, Neon Dash, Sky Islands and Lantern Grove starters using only input; the format 1 and 2 project fixtures; every Lua bridge call; and save persistence through editor Play and the standalone player. The editor APK and the embedded standalone player both build from this source.

Known limitations:

- The player character collides with axis-aligned boxes. Rotated boxes and circles are handled by the rigid-body solver only.
- Distance and revolute joints exist in the engine API; the editor cannot author them yet.
- The three render layers still sort every object on its own, so a child moves with its parent but is drawn in its own layer.
- Mixer buses have no gain controls in the editor, and games today route only music and effects.
- `game.log` is kept for automated tests; the debugger does not show it.
- The Hierarchy heading runs under the panel's toolbar, so in a scene with lights the highlighted lighting tool can cover the end of the word.
- On a fresh install Home lists the three most recent starters, which leaves Lantern Grove under **View all** and last in **New project**.
- Nothing in this release was run on an Android device or emulator. Signing, the document picker, lifecycle and performance still need hardware verification; see [testing.md](testing.md).
