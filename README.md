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

## Quick start

```bash
./gradlew :verification:run          # data, rendering, editor and gameplay checks
./gradlew :desktop:run               # open the Studio on a desktop JDK
./gradlew -PjvmOnly assemble         # JVM build without the Android SDK
```

An Android SDK with build-tools 36 is required for `:android:assembleEditorDebug`
and for exported APK/AAB builds.
