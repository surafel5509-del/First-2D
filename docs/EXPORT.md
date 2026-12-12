# First2D export pipeline

This document describes exactly what the build system does today, what it does not do yet,
and the specific work required to produce an installable game APK. It exists so that
"export" can never be confused with a mock-up.

---

## 1. What "Export game package" does now

Pressing **Build → Export game package** runs this pipeline:

1. **Validate** (`GameExporter.validate`)

   Fatal (block the export):
   * project has no scenes;
   * invalid package id (must be at least `part.part`, each part starting with a letter);
   * blank or longer-than-32-character app name;
   * start scene missing;
   * more than one `PlatformerController` in a scene;
   * unsupported orientation value.

   Warnings (allowed, reported):
   * a scene has no Player;
   * a scene has no Goal;
   * a scene is empty;
   * sprite references to deleted assets (they fall back to colour blocks);
   * launch icon points at a deleted asset;
   * a scene's music references a deleted asset;
   * a time limit below 15 seconds (almost always a typo).

   The same pass also runs **`LevelValidator`** over every scene, so design-level problems
   (a goal buried inside a platform, coins above jump height, logic rules targeting deleted
   objects, hazards with no collider, objects outside the world) appear in the build log.
   They are reported as errors in the log but do not block packaging, because a designer
   may deliberately ship an unusual level.

2. **Freeze** (`GameExporter.prepare`) — serialises the project with the same JSON schema
   the editor loads (`first2d.project` v1), one `first2d.scene` v1 document per scene.

3. **Package** (`GameBundle.write`) — writes a ZIP (`<slug>-<version>.f2d`):

   ```
   README.txt              plain-language description + warning that this is not an APK
   project.json            project header (name, build settings, asset index, scene order)
   scenes/<sceneId>.json   one entry per scene
   assets/<file>           imported images (built-ins are procedural and omitted)
   build/manifest.xml      the exact AndroidManifest the APK packager will compile
   build/export.json       machine-readable report incl. asset warnings + engine metadata
   ```

   `build/export.json` also records what the runtime must support to play the game:

   ```json
   "engine": {
     "format": "first2d.project", "formatVersion": 2, "physics": "platformer-v2",
     "components": ["sprite","collider","platformer","collectible","goal","animator",
                    "enemy","hazard","checkpoint","mover","logic"],
     "lives": 3, "timeLimit": 0, "masterVolume": 1
   }
   ```

   A player runtime can compare this against its own capabilities and refuse a game it
   cannot simulate instead of failing mysteriously mid-level.

   Missing asset files are recorded in `build/export.json` warnings; the bundle is still
   written because the game data itself is complete.

4. **Write** — `BuildOutput.save` writes the bundle to
   `getExternalFilesDir()/exports/` and **reads the file length back** before reporting a
   path.

5. **Verify** — the controller refuses success when the written file is under 128 bytes or
   the entry count is implausible.

6. **Report** — the build screen shows the exact path, byte size, entry count, scene count
   and asset count. Failures show the original error message and leave the previous result
   untouched. A "Share bundle" action offers the file through the system share sheet.

There is no code path in which the UI displays "APK created" for a bundle. The pipeline
step "Package installable APK" is rendered as **next** (not done, not available).

---

## 2. Why packaging an APK on-device is a separate milestone

An Android APK is not just a ZIP of game data. It needs:

* a **DEX** containing a player runtime that reads `.f2d` data and runs the engine;
* **compiled resources** (`resources.arsc`, adaptive icon, strings, theme) produced by
  `aapt2`-equivalent work;
* a **manifest** with the correct package id, launcher activity, orientation and label;
* **signing** (debug or release) with a key the phone trusts.

None of this can rely on AGP or the SDK on the user's phone. The realistic implementation
is a small self-contained packager inside First2D's runtime — not a Gradle build.

---

## 3. Plan to ship real APK export

### Step A — Player runtime module (`player-runtime`)

* A tiny Android library that opens a `.f2d` ZIP from assets, decodes `project.json` and
  `scenes/*.json` with `ProjectFormat`, and renders with `ScenePainter`, driven by
  `GameWorld` + `PlaySession`.
* Single exported `Activity` (`com.first2d.player.First2DPlayerActivity`) — this class name
  already appears in the generated manifest, so the manifest contract is fixed.
* Input: touch d-pad/jump, plus hardware keys.

### Step B — Prebuilt runtime DEX

* Build `player-runtime` once per First2D release (in CI), pre-dex it with `d8`
  (`--min-api 26`), and ship the resulting `classes.dex` as an APK asset inside the editor.
* Game builds then *do not compile code*; they copy this DEX.

### Step C — On-device packager

* Write the archive: `classes.dex`, `res/` (compiled icons), a binary `AndroidManifest.xml`
  and `resources.arsc`.
* Two viable approaches:
  1. **Precompiled resources:** ship a `resources.ap_` shell (manifest + resources built by
     `aapt2` at release time) and patch the package id/label/orientation via binary XML
     editing. Fastest, least code.
  2. **Minimal binary writer:** emit the binary XML manifest and `resources.arsc`
     directly for the few resources the player needs. More code, fully dynamic.
  Approach 1 is recommended; First2D's build settings only need string/label and
  orientation overrides, which are small edits.
* Align with `zipalign` semantics (4-byte, uncompressed `resources.arsc` and `.so`).

### Step D — Signing

* Generate a per-install debug keystore with `keytool`-equivalent JCA code
  (`KeyPairGenerator` + self-signed `X509Certificate`), store it in app-private storage.
* Produce a v2/v3 signature with `apksig` (a library dependency, BSD-licensed) or a
  hand-written APK Signature Scheme v2 signer (the v2 block is documented and compact).
* Verify the finished APK *before* offering it: re-open it, check the signature, confirm
  the DEX, manifest package and entry count, then report success with those facts.

### Step E — Deliver

* Write to `exports/<app>-<version>.apk`, share via `FileProvider`, offer install through
  `PackageInstaller` (with the "install unknown apps" prompt handled gracefully).
* Build report gains a real `apk` section: path, bytes, signature schemes, verified flag.

### Security & limits

* Installing requires the user to allow install from First2D; the UI must explain this.
* Signing keys generated on-device are per-install; explain that switching phones creates
  a new signing identity (so games are not "upgradeable" across devices unless a keystore
  is exported).
* The player DEX must be kept in sync with the engine core version; the bundle already
  carries `formatVersion` and the manifest contract, so incompatible combos can be
  rejected with a clear message instead of crashing.

---

## 4. Current artefact

`dist/Sunny-Meadows-demo.f2d` is a real bundle produced by this pipeline from the starter
game. Inspect it with:

```bash
unzip -l dist/Sunny-Meadows-demo.f2d
unzip -p dist/Sunny-Meadows-demo.f2d build/export.json
```

It contains two scenes, the manifest contract, the build report and the README warning.
It is **not** an APK and nothing in First2D claims otherwise.
