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
- [`docs/verification.md`](docs/verification.md) — all 31 executable suites and what each proves.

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

## Scripting at a glance

Scripts are Lua files attached to an object; they run inside a bounded interpreter with a
value-only API and no file, package or Java access. Write them in the built-in editor: pick a
`.lua` file in the asset browser and choose **Edit script**. It is a modal text editor with a
line-number gutter, undo/redo (`Ctrl+Z`/`Ctrl+Y`), indent with `Tab`, revert to the file on disk
and `Ctrl+S` to save. Closing with unsaved changes is refused rather than silently discarded, and
while it is open the scene cannot be edited and Play cannot start.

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
