# Scene Lua scripting

Each scene can store one Lua source chunk (up to 64 KiB), edited from the Lua button in the Hierarchy panel. The editor checks syntax before saving. Scene scripts are serialized with the scene and are syntax-checked again before APK export. Scripts are initialized on scene start and may define `on_start()` and `on_update(dt)`; `dt` is the fixed simulation step in seconds. Top-level locals persist between callbacks. A script error puts play mode into an error state with a short message; restarting the scene creates a fresh Lua state.

## Exposed game API

- `game.position(id)` returns `{ x = number, y = number }` or `nil`.
- `game.set_position(id, x, y)` updates an eligible non-player scene object's visual position and returns a boolean.
- `game.move(id, dx, dy)` offsets an eligible object's visual position and returns a boolean.
- `game.set_visible(id, visible)` changes visibility and returns a boolean.
- `game.message(text)` displays a short in-game message.
- `game.log(value)` appends to the bounded runtime script log.

IDs are stable scene object IDs, not display names. Player transforms are reserved for the physics/gameplay controller. Position requests are finite, bounded, and constrained to the scene world. The scripting sandbox does not expose filesystem, OS, package/require, Java interop, debug, coroutine, dynamic loading, or protected-call APIs. Each callback has a 50,000 VM-instruction budget; scripts are not run on a separate thread. This is a gameplay scripting feature, not a security boundary for hostile APK content: only install projects and APKs from sources you trust.

LuaJ attribution and license are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
