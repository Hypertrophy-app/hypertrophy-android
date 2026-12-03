# Phase 6 status: Quality of Life

> REMOVED 2026-12-03: the 3D exercise form viewer documented on this page was deleted from the app.
> `ExerciseFormViewer.kt`, the SceneView `4.76.0` dependency, and every bundled `.glb` asset are
> gone, and `tools/generate_exercise_models.py` is retired. This page is kept only as a historical
> record of that slice.

Phase 6 is complete apart from the removed 3D viewer. This document tracked the first slice, a real
local 3D exercise form viewer, and the remaining Quality of Life items. Phase 5 is closed and
documented in `docs/PHASE_5_STATUS.md`.

## Current status

All remaining Phase 6 slices are code-complete: smart reminders, Health Connect reads, two-way sync,
fuller calendar, and host preset editor. Android unit tests and `assembleDebug` pass on the latest
audited source state. Exercise detail is the Compose sheet in `:feature:workout`, so no 3D visual
sign-off is outstanding. Backend verification is blocked in environments without Node/npm.

Debug APK artifact (local build output, not committed):

- Path: `android/app/build/outputs/apk/debug/app-debug.apk`
- Refresh the SHA-256 after rebuilding; do not treat historical hashes as release identity.

## Scope of the 3D slice (removed)

- Replace the 2D Compose placeholder in `ExerciseFormViewer.kt` with SceneView `4.76.0`.
- Move the Android baseline to `compileSdk 37`, `targetSdk 37`, AGP `9.4.0`, Gradle `9.6.0`, and JVM
  target `21`, as required by SceneView `4.76.0`.
- Keep every asset local. Exercise form GLBs are generated from the repository script using only the
  Python standard library and committed under `android/feature/workout/src/main/assets/models/`.
- Preserve the existing cached-file contract from `ExerciseModelCache`: a cached `.glb` in
  `filesDir/models/` takes priority; otherwise the viewer falls back to a bundled profile GLB.
- Map each exercise from its `kinematicProfileType` to one of six bundled profiles: `SQUAT`, `HINGE`,
  `HORIZONTAL_PUSH`, `VERTICAL_PUSH`, `PULL`, and `ISOLATION`.
- Keep the Phoenix dual-theme controls and 48dp touch targets for speed, target-muscle highlight,
  and reset.
- No paid 3D service, asset marketplace, cloud renderer, or network transmission of camera frames or
  landmarks is used.

## External tooling used

- SceneView `4.76.0` is Apache-2.0 and fetched through Maven/Gradle.
- Android SDK Platform `37.0` and Build-Tools `37.0.0` are installed with the local `sdkmanager`.
- Gradle `9.6.0` and AGP `9.4.0` are fetched by the Gradle wrapper from official repositories.
- GLB assets are generated locally by `tools/generate_exercise_models.py`; no third-party asset is
  downloaded.

## Acceptance criteria for the 3D slice

1. `ExerciseFormViewer.kt` hosts a `SceneView { ModelNode(...) }` scene and no longer draws the old
   Compose-only mannequin.
2. A cached model file loads from `file://`; a missing cache falls back to a bundled asset for the
   exercise profile.
3. The viewer exposes orbit, pinch zoom, animated form playback, 1.0x/0.5x speed, target-muscle
   highlight, and reset without leaving the workout detail sheet.
4. Both bundled profile variants exist for every movement profile: plain and target-highlighted.
5. Pure unit tests cover profile-to-asset mapping, cached-file precedence, and unknown-profile
   fallback.
6. `.\gradlew.bat testDebugUnitTest` and `.\gradlew.bat assembleDebug` exit with code `0` using JDK
   21.
7. Manual visual sign-off remains pending: open the prepared APK on a physical device, confirm the
   model renders and animates, exercise both themes, and verify speed, highlight, retry, reset,
   orbit, and pinch zoom.

## Remaining Phase 6 work

Implementation is complete for every item. Final sign-off is pending backend verification and manual
device checks:

- Smart reminders use a pure deterministic planner, Room `ReminderSettingsEntity`, local alarms,
  runtime notification permission, and a boot/periodic reconciler. No push dependency was added.
- Health Connect reads daily steps, distance, active calories, and workout minutes with explicit
  read permissions. Compact daily totals land in Room and only daily totals enter `sync_outbox`.
- Two-way sync drains the outbox, pulls `/api/sync/pull?since=`, merges newer rows into Room with a
  durable cursor, and keeps local rows on ties. D1 adds typed `challenge_progress` and
  `health_summaries` handlers with composite indexes.
- The workout calendar keeps week mode and adds month and agenda modes over the same Room schedule,
  selected day, and session actions.
- The host preset editor reorders queue entries and adjusts each exercise break, persists the queue
  to `HostSessionEntity.queueJson`, and resends `HOST_SESSION_CREATE` to connected teammates.
- Music control, reorderable dashboard, quick workout, and privacy-first AI remain unchanged.

## Verification log

- 2026-11-29: baseline reconfirmed; no 3D assets or SceneView dependency present at Phase 6 start.
- 2026-11-29: SDK platform `37.0` and build-tools `37.0.0` installed; Gradle `9.6.0` and AGP
  `9.4.0` baseline applied.
- 2026-11-29: 12 GLB files generated locally and verified as glTF `2.0` with one `FormCycle`
  animation channel set each.
- 2026-11-29: `.\gradlew.bat testDebugUnitTest` exited `0` from `android`.
- 2026-11-29: `.\gradlew.bat assembleDebug` exited `0` from `android`; all 12 generated models were
  confirmed inside `app-debug.apk` under `assets/models/`.
- 2026-11-29: `npx tsc --noEmit` and `npx wrangler deploy --dry-run` exited `0` from `backend`. No
  backend change or redeploy was needed for this slice.
- 2026-11-29: manual device handoff recorded. `adb devices -l` showed no attached device. The debug
  APK and its SHA-256 are recorded above; visual sign-off is still pending.
- 2026-11-29: Redmi Note 7 Pro (`300adec6`) appeared in `adb devices -l`. `adb install -r` failed
  with `INSTALL_FAILED_USER_RESTRICTED: Install canceled by user`; awaiting MIUI Install via USB
  authorization.
- 2026-11-29: MIUI restriction cleared. The retry failed with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`
  because the previously installed `app.hypertrophy` used a different signing key.
- 2026-11-29: user approved a full uninstall. `adb uninstall app.hypertrophy` succeeded, followed by a
  successful `adb install -r`. `app.hypertrophy/.MainActivity` was launched and confirmed as the
  focused activity. Manual 3D viewer checks are pending user confirmation.
- 2026-11-30: Room v7, local reminders, Health Connect reads, two-way sync, month/agenda calendar,
  and the host preset editor were implemented. Pure unit tests cover reminder planning, sync merge,
  and pull cursor/merge behavior.
- 2026-11-30: `.\gradlew.bat testDebugUnitTest --no-daemon` exited `0` from `android` using JDK 21 at
  `C:\Program Files\Android\Android Studio\jbr`.
- 2026-11-30: `.\gradlew.bat assembleDebug --no-daemon` exited `0` from `android`. The current APK
  hash is recorded above.
- 2026-11-30: `npx tsc --noEmit` and `npx wrangler deploy --dry-run` were not run because `node`,
  `npm`, and `npx` are not installed and are not on `PATH` in this workstation session. Backend
  verification remains explicitly blocked; Phase 6 is not marked finally complete.
