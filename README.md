# First2D

Kotlin + libGDX 2D game engine with an Android-first editor, a shared runtime and a
versioned project format. This repository is under active construction; see
[`docs/status.md`](docs/status.md) for exactly what works and what does not.

![Studio editing Cloud Hop](docs/screenshot-studio.png)

## Modules

| Module | Responsibility |
| --- | --- |
| `engine` | Scene/entity data model, world index, fixed clock, controls, signals, math |
| `project` | Versioned JSON format, validation, atomic storage, `.f2d` data archives |
| `systems` | AABB movement, tile queries, raycasts, trigger dispatch |
| `physics` | Box2D bodies, fixtures, filters, joints and sensor dispatch |
| `scripting` | Sandboxed LuaJ runtime with a value-only entity API |
| `runtime` | Session, player input, sprite renderer, resources, audio, game adapter |
| `editor` | Studio: docks, hierarchy, inspector, asset browser, viewport, commands |
| `desktop` | LWJGL3 host for the Studio |
| `android` | Editor and game flavors, staged export resources |
| `verification` | Executable JVM test suites |

## Documentation

- [`docs/architecture.md`](docs/architecture.md) — layers, ownership, threading, format.
- [`docs/dependencies.md`](docs/dependencies.md) — verified versions and why they were chosen.
- [`docs/status.md`](docs/status.md) — implemented features, known gaps, how to verify.
- [`docs/verification.md`](docs/verification.md) — all 33 executable suites and what each proves.

## Quick start

```bash
./gradlew :verification:run          # data, rendering, editor and gameplay checks
./gradlew :desktop:run               # open the Studio on a desktop JDK
./gradlew -PjvmOnly assemble         # JVM build without the Android SDK
```

An Android SDK with build-tools 36 is required for `:android:assembleEditorDebug`
and for exported APK/AAB builds.

Emitters simulate in the viewport while you edit them, so rate, life, spread, gravity and the two
colour stops are judged by eye rather than by number. The preview uses the runtime particle pool.

### Particles

An emitter is a full effect, not a spawn rate: emission **angle** and **spread**, per-second
**damping**, **wind**, a disc **radius**, **gravity scale**, a colour/size/alpha **ramp** over the
particle's life, **pulse** for a pulsing rate, `prewarm` to start mid-effect, `playing` to pause and
`maxParticles` to cap the cost. Presets (**fire, smoke, sparks, explosion, magic, confetti, rain**)
write every field at once and are one tap away in the **Effects** tab of the bottom dock; the card
shows which preset the selected emitter currently matches, or `Custom`. The same seed and inputs
always produce the same particles, so an effect is reproducible.

### Play mode

**F5** plays the scene full screen with no panels, **Shift+F5** plays in the docked viewport, and
**Esc** leaves full screen first and only then stops. Framing and feel are scriptable: `follow(id)`
points the camera at an object, `shake(amplitude, seconds)` shakes it, and `setTimeScale(s)` slows
or freezes the simulation for hit-stop.

### Shortcuts

| Key | Action |
| --- | --- |
| `Ctrl+K` | Command palette — every action, ranked as you type |
| `F5` / `Shift+F5` | Play full screen / play docked |
| `Space` / `P` | Pause or resume |
| `Esc` | Leave full screen, then stop |
| `Ctrl+Z` / `Ctrl+Y` | Undo / redo |

The palette is the fast path for the whole editor: it is built from live state, so a command that
cannot run right now is simply not offered.

## Scripting at a glance

Scripts are Lua files attached to an object; they run inside a bounded interpreter with a
value-only API and no file, package or Java access. Write them in the built-in editor: pick a
`.lua` file in the asset browser and choose **Edit script**. It is a modal text editor with a
line-number gutter, undo/redo (`Ctrl+Z`/`Ctrl+Y`), indent with `Tab`, revert to the file on disk
and `Ctrl+S` to save. Closing with unsaved changes is refused rather than silently discarded, and
while it is open the scene cannot be edited and Play cannot start.

On a phone, select an object and choose **Add Component → New script and attach**. Enter a
name to create a starter Lua file under `Scripts/`, attach it, and open the script editor. Expand
the object's **Script** section and tap **Edit script** to return to it. To create a reusable
script without attaching it, choose **+ → New Lua script** in the Project dock. The keyboard icon
in the script editor opens the phone's multiline text editor; confirm to apply the edit, then tap
Save. Existing filenames are never overwritten. Attachment changes support scene undo/redo.

The editor knows the API: **Tab** completes the identifier under the caret from the functions the
runtime actually binds, showing each one's signature, and inserts the argument list only when you
have not already started one. The gutter marks lines with an unclosed block or a call to a function
the engine does not define, and the status bar names the first problem. Both the hint table and the
binding list are checked against `Scripts.kt` by a suite, so the two cannot drift apart.

```lua
function update(dt)
  if held("right") then velocity(160, velocityY()) end
  if pressed("jump") and grounded() then velocity(velocityX(), 420) end
end

function collision(other, began)
  if began and name(other) == "Coin" then
    destroy(other); play("Audio/Pickup.wav"); save("coins", (load("coins") or 0) + 1)
  end
end

function start()
  every(2, function() spawn("Bullet", x() + 20, y()) end)
end
```

An object named `Prefab:Bullet` is a template: it never runs in the level, and `spawn` makes
independent copies with fresh ids. Progress written with `save`/`load` lives in a separate,
versioned save file, so editing a scene never corrupts a player's progress.
