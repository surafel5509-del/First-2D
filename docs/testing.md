# Verification and device checklist

## Current upgrade verification

- The shared JVM suite passes **87 tests** across the engine, projects, editor and exporter. This includes 32 engine tests for movement, collisions, rigid-body contacts, point-light validation, visual links, timed signals and object interactions; project serialization/migration and starter playthroughs; editor history, backups, prefabs, debugger and signal authoring; and standalone packaging/validation.
- `projects/src/test/resources/forest-v1.json` is the actual format-1 project document embedded in the previous Forest Quest APK. Migration is tested through the project store and round-tripped through current format 2. Merely opening old JSON does not rewrite it.
- Editable Starfall Ridge is JSON-round-tripped and played through both scenes using only input. Its vault gate is a real collider operated by an authored trigger signal. The signal tests include platformer and top-down physics, timers, hidden trigger zones, delete/undo and compact-screen authoring.
- The direct Android source compile (`$F2/android fast`) passed after signal authoring and validation changes. It uses Kotlin 2.1.21, Java 17 runtime and Android API 35 stubs, but is **not** a Gradle build or Android runtime test.
- APKs in `deliverables/` are historical **v0.1.0** builds and do not contain this upgrade. No upgraded APK has been delivered yet.

## Standard build

Use JDK 17 and Android SDK 35:

```sh
./gradlew :engine:test :projects:test :editor:test :export:test :app:assembleDebug
```

CI also checks the editor signature and embedded player equality. A JVM test or source compile is not a device test. The standard Gradle build, native lifecycle, Android Keystore, document-picker round trips, and device performance still need verification on Android hardware/emulator.

## Coverage

Tests live in `<module>/src/test/kotlin/dev/first2d/<module>/`. Engine coverage includes fixed-step simulation, platformer/top-down movement, world camera, collision/terrain, components, particles, links and signals. Projects test format migration, transactional storage, templates, archive safety and Starfall's serialized playthrough. Editor tests use a Java2D implementation of the actual renderer interface to exercise real UI hit targets and layouts, including assets, backup/restore, prefab, debugger and signals. Export tests package a real player template with disposable test credentials and verify the archive. This does not test Android Keystore.

## Device checklist (not yet claimed complete)

1. Install the editor on Android 8+, check rotations, cutouts, touch, keyboard and compact phone/tablet layouts.
2. Import PNG/JPEG/WebP and audio through the native picker; cancel/retry; autosave and restore after process restart.
3. Test platformer/top-down controls, signals, sound, pause/restart, transitions, accessibility and lifecycle.
4. Export with invalid IDs, missing player, canceled picker and success. Verify signature, metadata, read-back, standalone installation and same-ID update.
5. Profile lower-end devices. Android currently renders with Canvas; no GLES or Unity equivalence is claimed.
