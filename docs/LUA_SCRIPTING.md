# Scene Lua scripting

Each scene can store one Lua source chunk (up to 64 KiB), edited from the Lua button in the Hierarchy panel. The editor checks syntax before saving. Scene scripts are serialized with the scene and are syntax-checked again before APK export. Scripts are initialized on scene start and may define `on_start()` and `on_update(dt)`; `dt` is the fixed simulation step in seconds (1/120). Top-level locals persist between callbacks. A script error puts play mode into an error state with a short message; restarting the scene creates a fresh Lua state.

## Finding objects

Every function that acts on an object takes its **id**: a stable identity assigned when the object is created, which the editor does not display. Scripts get it from the name shown in the Hierarchy:

```lua
local gate
function on_start()
    gate = game.id("Gate")
end
```

- `game.id(name)` returns the id of the scene object with exactly that name, or `nil` when there is none.
- If two objects share the name, the script stops with *Several objects are named '…'; rename all but one*, because either could be the one you mean. Rename one in the Inspector.
- Copies made with `game.instantiate` keep their source's name but are never matched. Address a copy by the id `game.instantiate` returned.

## Objects

- `game.position(id)` returns `{ x = number, y = number }`, the object's centre, or `nil`.
- `game.set_position(id, x, y)` places an object's centre and returns a boolean. `game.move(id, dx, dy)` offsets it by the same amount.
- `game.rotation(id)` returns the angle in degrees (clockwise on screen) or `nil`. `game.set_rotation(id, degrees)` sets it.
- `game.set_visible(id, visible)` shows or hides an object. Hiding a wall also removes its collision and shadow; when it is shown again, chasers path around it once more.
- `game.instantiate(sourceId, x, y)` creates a copy of a scene object at a world position and returns the copy's new id, or `nil`. A copy is visible, has no parent and is simulated like its source.
- `game.destroy(id)` removes a copy and returns a boolean. Objects authored in the editor cannot be destroyed.

A script cannot move, rotate, hide or tween the Player; those calls return `false` or `nil`. The player's position is readable with `game.position` and `game.player`.

## Physics

These act only on objects with a **Rigid body** behaviour. For any other object they return `nil` or `false`.

- `game.velocity(id)` returns `{ x = number, y = number }` in units per second, or `nil`.
- `game.set_velocity(id, vx, vy)` sets it and returns a boolean.
- `game.apply_force(id, fx, fy)` adds a force that acts for the next simulation step.
- `game.apply_impulse(id, ix, iy)` gives the body an instant change of momentum at its centre. `game.apply_impulse(id, ix, iy, x, y)` applies it at a world point instead, which can also spin the body.
- `game.ray(x1, y1, x2, y2)` returns `{ id, x, y, nx, ny, fraction }` for the first rigid body, platform or wall on the segment, or `nil`. `x` and `y` are the hit point, `nx` and `ny` the surface normal, and `fraction` the distance along the segment from 0 to 1. Terrain tiles and the world's edge are not hit.
- `game.path(x1, y1, x2, y2)` returns an array of `{ x = number, y = number }` waypoints for a ground agent, or `nil` when there is no route. It is the same A* search the Chase behaviour uses: it goes around platforms and walls and never cuts corners.

## Camera

Both return `true`.

- `game.camera_shake(strength, seconds)` offsets the view by up to `strength` units, fading out over `seconds` of simulation time.
- `game.camera_zoom(level, seconds)` eases the zoom to `level` (0.5 to 3) over `seconds`.

## Timers, touch and tweens

- `game.after(seconds, fn)` calls `fn` once, `seconds` of simulation time later, and returns a timer id.
- `game.every(seconds, fn)` calls `fn` every time `seconds` have elapsed and returns a timer id.
- `game.cancel_timer(id)` cancels either kind and returns a boolean.

Due callbacks run after `on_update`, in the same step.

- `game.on_enter(id, fn)` calls `fn` when the player starts touching the collectible, exit, spring, beacon or hazard `id`. `game.on_leave(id, fn)` calls it when they stop. Each fires once per touch. An object that is collected or hidden while touched, or a respawn, ends the touch without calling `on_leave`.
- `game.tween(id, property, to, seconds [, ease] [, loops] [, yoyo] [, delay] [, on_done])` eases one property of an object towards `to` and returns a handle.
  - `property` is `"x"`, `"y"`, `"rotation"`, `"scale"` or `"opacity"`. For `scale`, 1 is the authored size.
  - `ease` is `linear`, `in-quad`, `out-quad`, `in-out-quad` (the default), `in-cubic`, `out-cubic`, `in-out-cubic`, `in-back`, `out-back`, `out-elastic` or `out-bounce`.
  - `loops` (default 1) is how many times it runs. `yoyo` makes every other run go backwards. `delay` (default 0) is the wait before it starts.
  - `on_done` is called once, when the last run finishes.
  - Starting a tween replaces the one already running on that property.
  - A new tween starts from the value on screen, so a second one continues where the first stopped. For `opacity` that is the authored opacity until a fade has finished; for `scale` it is 1 until a scale tween has finished.
  - A finished tween keeps its final value. A cancelled one falls back to the value the last finished tween left, or the authored one.
- `game.cancel_tween(handle)` stops one tween and returns a boolean. `game.cancel_tweens(id)` stops every tween of an object and returns how many.

## State and presentation

- `game.time()` returns the simulation seconds since the scene started. `game.score()` returns how many collectibles have been picked up.
- `game.player()` returns `{ x = number, y = number }`, the player's centre.
- `game.message(text)` shows a message for 1.25 seconds. Up to 48 characters are shown.
- `game.sound(sound, volume)` plays a sound and returns a boolean. `sound` is the name of an imported sound as the Sounds library lists it, or one of the preset files `audio/evening.wav`, `audio/lift.wav`, `audio/gleam.wav` and `audio/summit.wav`. `volume` is 0 to 1. When two imports share a name, the first one plays.
- `game.burst(kind, x, y, amount)` emits particles at a world point and returns a boolean. `kind` is `fireflies`, `sparks`, `trail` or `snow`; `amount` is 1 to 64.
- `game.log(value)` appends a line to a log that automated tests read. It is not shown in the editor or in exported games.

## Saved values

`save` keeps a small set of named values with the game, so they survive restarting the scene, leaving Play, and relaunching an exported game. Editor Play keeps one save per project; a standalone game keeps one per install.

- `save.number(key)`, `save.flag(key)` and `save.text(key)` read a value.
- `save.set_number(key, value)`, `save.set_flag(key, value)` and `save.set_text(key, value)` write one and return a boolean.
- `save.has(key)` tells whether the key was ever saved. `save.erase(key)` removes it.

A key that was never saved reads as `0`, `false` or the empty string, so counting needs no guard:

```lua
save.set_number("runs", save.number("runs") + 1)
```

Keys use 1 to 32 lower-case letters, digits or underscores; anything else stops the script. A save holds at most 128 keys and 8,192 characters in total, and a text value is cut to 256 characters. To start over in the editor, pause the game and tap **Reset save data**.

## Rules

- Every numeric argument must be a finite number within ±15,360. Anything else stops the script with *Invalid <name> value*. Durations, amounts and strengths outside the ranges above are clamped to them.
- Each callback (`on_start`, `on_update`, timers, touch handlers and tween completions) has a budget of 50,000 VM instructions. Scripts run on the game's own thread, synchronously inside the fixed step.
- A scene can hold at most 64 timers, 64 running tweens, 128 touch handlers and 64 live copies. A timer, tween or copy past its limit returns `nil`; one touch handler too many stops the script.
- Only the base, table, string and math libraries exist. There is no filesystem, OS, `package`/`require`, dynamic code loading, Java interop, debug, coroutine or protected-call API.
- These limits make a faulty script fail loudly instead of hanging the game. This is a gameplay scripting feature, not a security boundary for hostile APK content: only install projects and APKs from sources you trust.

LuaJ attribution and license are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
