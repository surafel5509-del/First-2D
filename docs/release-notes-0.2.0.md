# First2D 0.2.0 — engine expansion

This update expands the original Kotlin engine and Android editor while keeping the editor, simulation and standalone player on the same runtime.

## Major additions

- Large editable worlds, tracking/fixed cameras, culling/parallax, per-scene controller tuning and top-down movement.
- Sparse terrain with WALL/LEDGE/PASS collision, terrain painting tools, and swept collision behavior.
- Object components for transform motion, rotating objects, moving ledges, hazards, checkpoints, springs, hitbox sizing, and pooled particles.
- Reusable prefabs with local overrides, synchronization, unlinking and scene-wide apply.
- In-editor timing/runtime debugger with collider overlay, slow motion and single simulation steps.
- Portable editable project backups with guarded ZIP restore and independent project identities.
- Original audio presets, richer asset library and Starfall Ridge interactive, editable two-scene showcase.
- Object-targeted visual signals with contact/start/timer events, conditions, object/scene navigation, messages and reversible editor operations.
- Format-1 project migration to format 2, tested against the real previous Forest Quest document.

## Verification and limitations

81 JVM tests passed. Engine/project/editor/export classpaths were independently verified; direct Android source compilation passed; editor and standalone APK signatures/resource metadata were verified. These are not substitutes for a Gradle build or Android device test. This branch does not claim Unity feature parity, GLES rendering, or native device validation.
