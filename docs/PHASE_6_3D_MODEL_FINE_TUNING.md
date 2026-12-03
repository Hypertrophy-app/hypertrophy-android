# Phase 6: per-exercise 3D model fine tuning

> REMOVED 2026-12-03: this slice was deleted from the app along with the rest of the 3D viewer.
> `tools/generate_exercise_models.py` and every generated `.glb` asset are obsolete, and no screen,
> string, or dependency references them. This page is retained as a historical record only.

This slice extended the Phase 6 local 3D form viewer from six shared kinematic-profile models to a
dedicated, exercise-appropriate model for every row in `ExerciseCatalog`. All assets were generated
locally with the Python standard library and rendered on device by SceneView. No downloaded, paid,
or network-hosted model was used.

## Source of truth and asset inventory

`tools/generate_exercise_models.py` mirrors `ExerciseCatalog.kt` and writes into
`android/feature/workout/src/main/assets/models/`:

- One plain and one target-highlighted GLB for every catalog id: `models/<exerciseId>.glb` and
  `models/<exerciseId>_target.glb`.
- The six original kinematic-profile fallbacks are kept under
  `models/exercise_<profile>.glb` and `models/exercise_<profile>_target.glb` for unknown ids and
  cached cases.

The catalog currently contains 30 exercise rows, so generation produces 60 dedicated assets plus
12 fallback assets, 72 in total. Earlier planning notes referred to 31 catalog rows; the generator
and tests follow the actual catalog rather than inventing a model for a nonexistent id. If a row is
added to the catalog, add its specification to the generator and its id to
`ExerciseFormAssetResolver.dedicatedExerciseIds`; the unit tests fail on drift.

## What makes each model exercise-specific

Each generated scene carries glTF `extras` with the exercise id, name, primary muscle, equipment,
kinematic profile, and the catalog cues. The generator uses those fields to set:

- Joint trajectory: every exercise has its own rest and peak Euler angles per joint, with bell or
  double-pulse timing. Examples include high-elbow front squat arms, split-squat asymmetry,
  one-arm dumbbell row, external rotation on face pull, hip snap on the kettlebell swing, inverted
  pressing for handstand push-up, and leg raise from a dead hang.
- Framing: root rotation and height match the setup. Supine presses, prone push-ups and plank,
  seated leg press, hip thrust, incline bench, dips, pike and handstand variants are framed
  differently rather than sharing one upright mannequin.
- Equipment: deterministic local meshes add barbell plates, dumbbells, kettlebells, cable handles,
  machines, racks, benches, parallel bars, walls, high bars and mats where the movement needs them.
- Highlight roles: primary muscle maps to highlighted body roles. Plain variants use the neutral
  ash material; target variants use the crimson emissive Phoenix token material on the relevant
  muscles.
- Determinism: fixed keyframe times, fixed mesh order, fixed numeric formatting, and no random
  input. Regeneration is byte-identical.

Regenerate with:

```powershell
python tools/generate_exercise_models.py
```

## Resolution and viewer behavior

`ExerciseFormAssetResolver` resolves a known exercise id to its dedicated asset first and keeps the
previous profile slug fallback for unknown ids. Its legacy two-argument helpers remain so existing
callers keep working. `ExerciseFormViewer` passes `exercise.id` into the resolver, so switching
exercises loads the matching model. `ExerciseModelCache` precedence is unchanged: an existing
cached `.glb` always wins over either bundled asset. The SceneView scene keeps orbit, pinch zoom,
`FormCycle` animated playback, 1.0x and 0.5x speed, target highlight, retry, and reset. Controls
remain at least 48dp and use the existing Phoenix dual-theme colors and string resources.

## Verification

- `python tools/generate_exercise_models.py` validates every GLB header, glTF 2.0 version, binary
  chunk, scene, and `FormCycle` animation before writing, and checks per-exercise metadata.
- `ExerciseFormAssetResolverTest` covers all catalog ids in both variants, unknown-id and
  unknown-profile fallback, cached-file precedence, profile fallback assets, and distinct animation
  data per exercise.
- Android unit tests and `assembleDebug` must exit 0 from `android` with `.\gradlew.bat`.
- Backend verification remains `npx tsc --noEmit` then `npx wrangler deploy --dry-run`; no backend
  change is required for this slice.
