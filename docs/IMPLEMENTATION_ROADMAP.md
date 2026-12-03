# HYPERTROPHY implementation reference

Last updated: 2026-12-03

This document is the source of truth for the sequential "make every spec item 100 percent"
effort. It preserves the baseline audit, the order of work, the acceptance criteria for each
phase, and the progress log. Update this file at the end of every work session.

## 1. Source spec, condensed

UI and UX: dual light and dark modes; Phoenix palette (crimson, yellow, orange by layer);
smooth movement, fluid animations, fire-style transitions; bold clear typography; top-tier
perceived affordance for non-technical users; Hanken Grotesk.

1. AI Fitness Coach: 33-landmark live pose detection; live form correction; automatic rep
   counting; exercise recognition; range of motion; tempo; set detection; rest detection;
   camera position assistant; AI workout recap.
2. Social: private groups with links or codes; live workout status; workout together; group
   activity feed; group challenges; leaderboards; group chat; workout invitations; activity
   notifications; privacy controls.
3. Planner: custom workout builder; exercise library; weekly planner; workout logging;
   templates; smart rescheduling; rest timer; substitution; rest-day scheduling; offline mode.
4. Analytics: history; personal records; consistency calendar and heatmap; weekly and monthly
   analytics; muscle group activity map; exercise progression; workout statistics; achievements;
   progress reports.
5. Gamification: workout battles; consistency streaks; group goals; badges; personal milestones;
   challenge creation; weekly rankings.
6. Quality of life: music control; smart reminders; Health Connect; customizable dashboard;
   workout calendar; quick workout; data synchronisation; privacy-first AI; 3D form model;
   host-led group session with preset exercises and break times.
7. Future expansion: advanced personalised AI; more recognition models; wearables; advanced
   recommendations; advanced analytics; nutrition and hydration; public communities; advanced
   group rooms and competitions.

## 2. Baseline audit, 2026-11-28

Strict counting: 27 of 62 core items complete, 26 partial, 9 missing. With half credit for
partial work, roughly 60 percent of the core spec is covered. Future expansion: 0 complete,
4 partial, 4 missing.

Legend: C = complete, P = partial, M = missing.

| Area | C | P | M |
|---|---:|---:|---:|
| UI and UX | 4 | 2 | 0 |
| AI coach | 5 | 5 | 0 |
| Social | 2 | 5 | 3 |
| Planner | 10 | 0 | 0 |
| Analytics | 9 | 0 | 0 |
| Gamification | 7 | 0 | 0 |
| Quality of life | 4 | 4 | 2 |
| Future expansion | 0 | 4 | 4 |

Status after Phase 0: UI and UX is 6 complete, 0 partial, 0 missing. All other rows are
unchanged from the baseline. Core total after Phase 0 is 29 complete, 24 partial, 9 missing.

Status after Phase 1: AI Fitness Coach is 10 complete, 0 partial, 0 missing. All other rows
remain unchanged from the previous status. Core total after Phase 1 is 34 complete, 19 partial,
9 missing.

Status after Phase 2: Workout Planner is 10 complete, 0 partial, 0 missing. All other rows
remain unchanged from the previous status. Core total after Phase 2 is 38 complete, 15 partial,
9 missing.

Status after Phase 3: Analytics is 9 complete, 0 partial, 0 missing. All other rows remain
unchanged from the previous status. Core total after Phase 3 is 43 complete, 10 partial,
9 missing.

Status after Phase 4: Gamification is 7 complete, 0 partial, 0 missing. All other rows remain
unchanged from the previous status. Core total after Phase 4 is 48 complete, 9 partial,
5 missing.

Status after Phase 5: Social Fitness and Friend Groups is complete with 10 complete, 0 partial,
0 missing. All other rows remain unchanged from the previous status. Core total after Phase 5 is
56 complete, 4 partial, 2 missing.

Status after Phase 6 implementation: Quality of life is 10 complete, 0 partial, 0 missing, which
brings the core total to 62 complete, 0 partial, 0 missing. Phase 6 implementation is complete
and the debug APK has been installed and launched on device; final sign-off remains pending manual
3D visual confirmation. Backend verification commands are blocked in environments without Node/npm.
Phase 7, Future Expansion, is not started.

Removed feature, 2026-12-03: the 3D exercise form viewer is no longer part of the app.
`ExerciseFormViewer`, the SceneView dependency, the bundled GLB assets, and the asset resolver were
deleted. The Quality of Life row drops to 9 items, all complete, so the core total becomes 61
complete, 0 partial, 0 missing; the removed item is retired rather than missing. Exercise detail is
the Compose sheet in `:feature:workout`.

### UI and UX

- C: dual themes with exact Phoenix tokens (`core/designsystem/.../theme/Color.kt`, `Theme.kt`,
  `ThemePreferences.kt`); bundled Hanken Grotesk with `tnum`
  (`theme/Type.kt`, `res/font/`); persisted appearance preference.
- P: motion primitives exist (`FireTransitionContainer`, `PhoenixEmberRing`,
  `ThermalProgressRing`, haptics, one shared transition key) but choreography is limited.
- P: affordance has empty states and labelled nav, but hardcoded strings, sparse semantics, and
  small touch targets remain. `app/.../home/HomeScreen.kt` showed hardcoded `"7"` and
  `progress = 0.86f`.
- Phase 0 resolution: both P items are now C. `HomeScreen` observes `TodayViewModel` for real
  streak data; navigation, auth, Today, Coach, builder, profile, and squad controls now use string
  resources where surfaced in the shell, 48dp minimum touch targets, and meaningful semantics;
  `FireTransitionContainer` provides spring/fade/slide/scale choreography, a shared plan-to-workout
  key, and a one-shot ember veil; typography and theme-token compliance were audited end to end.

### AI coach

- C: 33-landmark MediaPipe detection with `ImageProxy.close()`; automatic rep state machine;
  angle-based ROM; tempo; automatic set/rest inference.
- P: form correction has 4 hand-coded faults; recognition is a 60-frame heuristic for 5 patterns;
  camera assistant is advisory only; recap is deterministic templating; rest timer is plan-driven.
- C: privacy-first on-device pipeline; no frames or landmarks transmitted.
- Phase 1 resolution: all five partial items are complete. Form correction has 11 exercise-aware
  rules, recognition has eight named local patterns with unknown handling, the camera assistant has
  actionable lock/framing guidance, recap uses per-exercise offline history with collision-safe keys,
  rest is explicit and plan-driven, and tempo plus depth targets are user-adjustable.

### Social

- C: squad create and join by 6-character code and `hypertrophy://join/<code>`; end-to-end group
  chat through `SquadRoomDO`, REST history, parser, and UI.
- P: presence protocol exists but Android never sends presence; host lobby uses a hardcoded 3-exercise
  queue and starting does not launch workouts; feed exists only as system chat cards and the app
  does not pass `squadId` into the outbox; challenge schema and card exist with no creation or
  progress; leaderboard exists only as a backend endpoint.
- M: workout session invitations; push or activity notifications; functional privacy controls
  (the stealth toggle is in-memory and never consulted).

### Planner

- C: searchable local exercise library with non-empty instructions and metadata; custom workout
  builder and templates with sets, reps, weight, rest, tempo, exercise selection, duplicate, reorder,
  and delete; weekly planner with move, copy, remove, explicit rest days, and immutable completed
  days; coached and manual logging with explicit duration, per-exercise detail, and durable outbox
  rows; recovery-aware smart rescheduling with accept, dismiss, and manual target selection;
  app-scoped rest timer with controls across navigation; ranked local substitutions with explicit
  user choice; fully offline creation, scheduling, editing, and logging on a stable device identity;
  dual-theme, resource-driven, semantic planner UI backed by Room flows.
- P: none.

### Analytics

- C: session history with per-exercise detail; PRs with Epley 1RM; 90-day consistency heatmap;
  weekly and monthly buckets with period-over-period reports; primary and secondary muscle activity
  map; exercise progression chart; workout statistics; persisted achievements; typed progress
  insights rendered from string resources.
- P: none.

### Gamification

- C: consistency streaks; achievement badges; challenge creation with server-computed progress;
  group goals with aggregate squad progress; workout battles with deterministic outcomes; cached
  weekly rankings; unified personal milestone timeline.
- P: none.
- M: none.

### Quality of life

- C: music controls from workout screen; reorderable dashboard; quick workout; privacy-first AI.
- REMOVED 2026-12-03: the SceneView form viewer, its cached and bundled GLB assets, and its asset
  resolver were deleted from `:feature:workout`. No screen, string, or dependency references 3D any
  more.
- C: local smart reminders driven by Room settings and a deterministic planner with local alarms.
- C: Health Connect daily reads into Room plus compact daily-total outbox rows; Health Connect is
  never authoritative.
- C: two-way sync with batched outbox writes, typed D1 writes, `/api/sync/pull?since=`, newer-wins
  Room merges, and a durable cursor.
- C: week, month, and agenda calendar modes over the same Room schedule and session actions.
- C: host preset editor that reorders queue entries, adjusts per-exercise breaks, persists to Room,
  and resends the host session frame.
- P: none.
- M: none.

### Future expansion

- P: rule-based coaching, deterministic recommendations and analytics, lobby/chat foundation.
- M: extra recognition models, wearables, nutrition and hydration, public communities, advanced
  competitions.

## 3. Sequencing plan

Each phase ends only when the relevant spec items are complete and the verification commands in
section 6 exit with code 0. Do not start the next phase early.

1. Phase 0, UI and UX, complete.
2. Phase 1, AI Fitness Coach, complete.
3. Phase 2, Workout Planner and Management, complete.
4. Phase 3, Progress Tracking and Analytics, complete.
5. Phase 4, Challenges and Gamification, complete.
6. Phase 5, Social Fitness and Friend Groups, complete.
7. Phase 6, Quality of Life, including reminders, Health Connect reads, and sync. Implementation
   complete. The 3D form viewer was removed on 2026-12-03, so no 3D visual sign-off is outstanding;
   backend verification is blocked in environments without Node/npm.
8. Phase 7, Future Expansion. Not started; define acceptance criteria before implementation.

Social is deliberately later than gamification because gamification supplies challenges, milestones,
and rankings that the social layer consumes. The `compileSdk 37` baseline that the 3D viewer
originally motivated now only serves the rest of the platform; no 3D feature remains.

## 4. Phase 0 acceptance criteria

All six UI and UX requirements must be demonstrably complete:

1. Dual modes: every screen and custom Canvas honours `LocalPhoenixColors`; both themes remain
   selectable and persisted.
2. Phoenix palette: crimson, ember orange, solar gold, and form error crimson are used by layer
   and element through tokens, not ad hoc colours.
3. Motion: fluid transitions across navigation, shared-element card-to-workout morphs, animated
   ember rings for timers, and fire-style container transitions.
4. Typography: Hanken Grotesk throughout, ExtraBold display through tracked SemiBold labels, with
   `tnum` for counters, timers, weights, and tempo.
5. Affordance: clear navigation, real data in the home streak card, 48dp minimum touch targets,
   content descriptions and click labels on meaningful controls, visible empty and error states,
   no placeholder literals in shipped UI.
6. No UI reads the network directly; all displayed training data comes from Room flows.

Files in scope include `android/app/.../home/HomeScreen.kt`, `navigation/HypertrophyApp.kt`,
`navigation/MainScaffold.kt`, `auth/AuthGateScreen.kt`, `app/src/main/res/values/strings.xml`,
`core/designsystem/.../theme/*`, `core/designsystem/.../component/*`, and the screens that
participate in shared transitions.

## 4.1 Phase 1 acceptance criteria

All AI Fitness Coach requirements must be genuinely usable and 100% local:

1. Detection: 33-landmark MediaPipe LIVE_STREAM detection, GPU with CPU fallback, immediate
   `ImageProxy.close()`, and explicit complete-frame gating before any kinematics decision.
2. Rep counting: deterministic state machine with side-aware landmark selection, visibility gating,
   smoothing, shallow-rep handling, and no `UNKNOWN` fallback that can count the wrong exercise.
3. Form correction: exercise-aware rule sets with multiple faults, severity, phase gating, cue
   prioritisation, and cue history; not a single fixed set of four global rules.
4. Exercise recognition: expanded local movement-pattern classifier with confidence, continuity
   during a session, explicit unsupported/unknown handling, and side-aware features.
5. Range of motion and tempo: side-aware, smoothed, user/plan target aware, with tabular live
   counters and tests for calibration and edge cases.
6. Set and rest detection: incomplete or lost poses can never auto-complete a set; neutral rest
   holds, manual completion, and plan-driven rest timers remain available.
7. Camera position assistant: actionable lock state with framing, visibility, distance, and angle
   guidance, and clear behaviour when lock is lost.
8. Workout recap: on-device rule-based coaching insights using per-exercise detail and previous
   session history, with no network or paid model. History identity must not collide by title.
9. Privacy: no camera frames, landmarks, or raw pose streams are stored or transmitted; only
   compact session summaries may leave the device through the existing Room outbox.

## 4.2 Phase 2 acceptance criteria

All Planner requirements must be genuinely usable offline and driven by Room state:

1. Exercise library: searchable local catalogue with readable instructions and detailed exercise
   metadata, with no empty instruction payloads in the shipped catalogue.
2. Workout builder: create, edit, duplicate, and reorder custom workouts and templates with sets,
   reps, weight, rest, tempo, and exercise selection persisted through Room.
3. Weekly planner: create, move, copy, and remove scheduled sessions across the week, with explicit
   rest days and conflict handling that cannot silently overwrite an existing session.
4. Workout logging: manual and coached sets produce complete session records with explicit duration,
   per-exercise detail, and outbox entries that survive process death.
5. Smart rescheduling: missed sessions are suggested against rest days and recent muscle recovery;
   the athlete can accept, dismiss, or reschedule a suggestion without a network round trip.
6. Rest timer and substitution: rest timers remain usable across screen navigation; substitutions
   offer ranked local alternatives by movement pattern and muscle group with an explicit user
   choice instead of a single automatic candidate.
7. Offline mode: planner creation, scheduling, editing, and logging need no network round trip;
   queued changes sync later through the existing outbox. Planner rows belong to the signed-in
   Clerk account, so an active session is required to open the app.
8. UI compliance: every planner screen honours `LocalPhoenixColors`, uses string resources and
   semantics, exposes 48dp touch targets, and observes Room flows rather than network calls.

## 4.3 Phase 3 acceptance criteria

All Analytics requirements must be computed locally from Room session rows:

1. History: sessions appear newest first with duration, volume, form score, and per-exercise set
   detail, with no network read or raw set payload rendered as text.
2. Weekly and monthly analytics: deterministic ISO-week and calendar-month buckets include session,
   set, rep, volume, duration, and active-day totals, with current and previous period comparison.
3. Muscle activity map: the shared anatomy canvas is coloured from catalog primary muscles at full
   credit and secondary muscles at half credit, with a legend and dual-theme semantics.
4. Statistics and achievements: totals aggregate duration, sets, reps, average form, and best Epley
   1RM; unlocked badges come from the persisted badge table.
5. Progress reports: typed insights are produced by a pure engine and mapped to string resources;
   PRs, consistency heatmap, and exercise progression remain available from existing Room flows.
6. UI compliance: the progress screen honours `LocalPhoenixColors`, uses string resources and
   semantics, exposes 48dp touch targets, and observes Room `Flow<T>` state only.
7. Privacy: no camera frames, landmarks, or raw pose streams are stored or transmitted by analytics.

## 4.4 Phase 4 acceptance criteria

All Challenges and Gamification requirements must work offline first and keep the UI Room-driven:

1. Challenges: athletes create challenges locally; creation writes Room plus `sync_outbox`; the
   backend validates squad membership and computes per-member progress from synced sessions.
2. Group goals: creation is durable offline, and the backend caches squad aggregate progress,
   contributor count, and completion state for the active window.
3. Workout battles: creation validates a distinct squad opponent, and status and winner are derived
   deterministically from server-cached progress rather than client guesses.
4. Weekly rankings: Android and Cloudflare share UTC ISO week keys; the backend ranks every squad
   member by volume and session count, and Android renders only the cached Room snapshot.
5. Personal milestones: one local timeline combines PRs, badges, first workout, consistency streaks,
   challenge completions, goal completions, battle wins, and weekly podium finishes.
6. UI compliance: the gamification screen honours `LocalPhoenixColors`, uses string resources and
   semantics, exposes 48dp touch targets, and observes Room `Flow<T>` state only.
7. Privacy and sync: no camera frames, landmarks, or raw pose streams are sent; only compact
   summaries are cached by Room, and queued writes drain through the existing outbox when a token is
   available.

## 4.5 Phase 5 acceptance criteria

All Social Fitness and Friend Groups requirements must be offline first and local-only for AI:

1. Private groups: squad creation, six-character codes, and `hypertrophy://join/<code>` deep links
   remain supported, with invite-link sharing available from the squad screen.
2. Live status: Android sends real presence transitions from the coach lifecycle; stealth mode hides
   presence and suppresses live set progress on both client and server.
3. Workout together: a host session uses the squad's cached queue, persists that state in Room, and
   launching the session opens the coach with the same exercises for every connected member.
4. Group activity feed: workout completions, PRs, challenges, goals, battles, invitations, and host
   starts produce idempotent D1 activity rows; Android caches them in Room and the squad screen
   observes the cached feed with unread state.
5. Group chat: WebSocket and REST messages write immediately to Room; the UI renders only Room
   state, so history survives process death.
6. Workout invitations: members can invite a teammate with a workout plan; invitations are queued
   through Room and `sync_outbox`, and accepting one creates a local scheduled workout that opens in
   the coach.
7. Activity notifications: new teammate activity raises a free local notification only when the
   athlete is not in stealth mode; notification permission is requested at runtime and no paid push
   service is used.
8. Privacy controls: stealth mode is persisted in Room and D1, enforced on socket presence and live
   set events, and prevents squad attribution of completed workouts.
9. Leaderboards and challenges: Phase 4 cached weekly rankings and challenge progress remain
   visible from the squad surface without introducing a second source of truth.

## 4.6 Phase 6 acceptance criteria

All Quality of Life requirements must remain offline-first, local-only for AI, and free of paid
services:

1. 3D form viewer: REMOVED on 2026-12-03. `ExerciseFormViewer.kt`, the SceneView `4.76.0`
   dependency, and every bundled GLB asset were deleted. The criterion is retired, not unmet;
   exercise detail is the Compose sheet in `:feature:workout`.
2. Smart reminders: locally scheduled, deterministic notifications use Room state, runtime
   permission, and free local alarms; no paid push dependency is introduced.
3. Health Connect reads: the app reads steps, distance, calories, and workouts with explicit user
   permission and maps them into Room-backed UI without making Health Connect the source of truth.
4. Data synchronisation: completed workouts, challenge progress, and Health Connect summaries flow
   both directions through Room and `sync_outbox`, with idempotent backend writes and no duplicate
   local rows.
5. Workout calendar: a fuller month or agenda view complements the weekly planner and exposes the
   same Room-owned sessions, rest days, and completion state.
6. Host-led preset editor: the host can reorder preset exercises and set break times before starting
   a squad session, with the plan persisted through Room and the existing host-session flow.
7. Already complete from the spec row: music control, reorderable dashboard, quick workout, and
   privacy-first AI remain working and must not regress.
8. UI compliance: all Phase 6 surfaces honour `LocalPhoenixColors`, use string resources and
   semantics, expose 48dp touch targets, and observe Room `Flow<T>` state only.
9. Privacy: no camera frames, raw landmarks, or pose streams leave the device; 3D assets, rendering,
   and all AI execution stay local.

## 5. Non-negotiable invariants

- Windows host: use `.\gradlew.bat`, never `./gradlew`.
- No paid APIs, SaaS dependencies, cloud build services, or emojis anywhere.
- UI observes Room `Flow<T>` only; network writes to Room plus `sync_outbox`.
- Camera frames stay on device and are closed immediately.
- Dual-theme support through `LocalPhoenixColors` on every screen and Canvas.
- Clerk is the only auth and the only identity; every Room row and `sync_outbox` row is scoped to the
  signed-in Clerk user id.
- Bundled fonts stay in `core/designsystem/src/main/res/font/` under their SIL OFL licences.

## 6. Verification protocol

Run from the repository root as needed:

```powershell
cd backend
npx tsc --noEmit
npx wrangler deploy --dry-run

cd ..\android
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
```

Environment note: Android builds require a local JDK 21 and Android SDK with
`platforms;android-37.0` and `build-tools;37.0.0`. `android/local.properties` is machine-local and
gitignored. CI installs the same SDK packages and uses JDK 21, matching `compileSdk = 37`, Gradle
`9.6.0`, AGP `9.4.0`, and JVM target `21`. Backend verification requires Node/npm for
`npx tsc --noEmit` and `npx wrangler deploy --dry-run`.

## 7. Progress log

- 2026-11-28: baseline audit completed; reference document created; Phase 0 UI started.
- 2026-11-28: Phase 0 UI implemented. Real Room-backed streak data replaced the home placeholder;
  fire transitions, shared plan-to-workout morph, animated ember veil, typography hierarchy,
  theme-token-only colours, 48dp touch targets, semantics, and string resources were applied across
  the app shell and participating feature screens. CI SDK packages corrected to Android 36.
- 2026-11-28: Phase 0 verification passed. `$env:JAVA_HOME='C:\Program Files\Java\jdk-21';
  .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon` exited 0 from `android`;
  `npx tsc --noEmit` and `npx wrangler deploy --dry-run` exited 0 from `backend`.
- 2026-11-28: final UI acceptance re-audit found no remaining violations. Phase 0 UI is complete;
  next sequential phase is Phase 1 AI Fitness Coach.
- 2026-11-28: Phase 1 AI Fitness Coach started. Detailed gap audit completed and Phase 1
  acceptance criteria recorded above.
- 2026-11-28: kinematics foundation hardened. Analyzers now select the clearer limb with a
  visibility margin, `UNKNOWN` maps to a safe no-angle analyzer instead of a squat fallback, and the
  rep state machine applies EMA smoothing that resets on confidence loss. Kinematics unit tests pass.
- 2026-11-28: form correction expanded to 11 exercise-aware rules across squat, hinge, push, pull,
  curl/raise, with phase gating, priority selection, per-fault throttling, and bounded cue history.
  Kinematics unit tests pass.
- 2026-11-28: exercise recognition expanded from 5 coarse patterns to 8 named local patterns with
  side-aware features, confidence stability, continuous reclassification, and explicit unknown
  handling. Auto-detect no longer stops after the first rep, and incomplete frames can no longer
  auto-complete a set. Full Android unit tests pass.
- 2026-11-28: camera assistant now gives actionable distance, angle, clipping, and lock-loss
  guidance. Set completion rejects incomplete and low-visibility frames, and the live form score
  recovers on clean full-depth reps. Full Android unit tests pass.
- 2026-11-28: camera pipeline now rotates frames into pooled bitmap buffers with pure geometry and
  immediate source recycling, releases in-flight buffers after detection, and closes the analyzer
  before the landmarker. Rotation geometry and lifecycle tests pass.
- 2026-11-28: recap history now uses immutable scheduled ids or sorted exercise ids, versioned
  escaped codec rows with legacy support, per-exercise detail, recurring fault counts, target-aware
  tempo scoring, and a user-adjustable depth target. Recap, summary, codec, key, tempo, and rotation
  tests pass.
- 2026-11-28: final Phase 1 verification passed on the exact pending source state.
  `$env:JAVA_HOME='C:\Program Files\Java\jdk-21'; .\gradlew.bat testDebugUnitTest assembleDebug`
  exited 0 from `android`; `npx tsc --noEmit` and `npx wrangler deploy --dry-run` exited 0 from
  `backend`. Phase 1 AI Fitness Coach is complete; next sequential phase is Phase 2 Planner.
- 2026-11-29: final Phase 2 verification passed on the exact pending source state. Android unit
  tests and `assembleDebug` exited 0 from `android`; TypeScript and Wrangler dry-run exited 0 from
  `backend`. Phase 2 Workout Planner is complete; next sequential phase is Phase 3 Analytics.
- 2026-11-29: final Phase 3 verification passed on the exact pending source state. Android unit
  tests and `assembleDebug` exited 0 from `android`; TypeScript and Wrangler dry-run exited 0 from
  `backend`. Phase 3 Progress Tracking and Analytics is complete; next sequential phase is Phase 4
  Gamification.
- 2026-11-29: final Phase 4 verification passed on the exact pending source state. Android unit
  tests and `assembleDebug` exited 0 from `android`; TypeScript, Wrangler dry-run, and 34 Vitest
  tests exited 0 from `backend`. Phase 4 Challenges and Gamification is complete; next sequential
  phase is Phase 5 Social Fitness and Friend Groups.
- 2026-11-29: Phase 5 backend social contracts built. D1 activity and invitation tables, idempotent
  social sync handlers, stealth enforcement, social snapshot endpoint, and Durable Object activity
  broadcast are in place. Backend verification passed: `npx tsc --noEmit`, `npx vitest run` with 39
  tests, and `npx wrangler deploy --dry-run` exited 0. Android social work remains pending; see
  `docs/PHASE_5_STATUS.md`.
- 2026-11-29: final Phase 5 verification passed on the complete source state. Android unit tests and
  `assembleDebug` exited 0 from `android`; TypeScript, Wrangler dry-run, and 40 Vitest tests exited 0
  from `backend`. Local and remote D1 migrations applied with no pending entries, both social tables
  were verified in remote D1 under the pinned Kaadz account, and `hypertrophy-api` was deployed with a
  passing production health check. Phase 5 Social Fitness and Friend Groups is complete; next
  sequential phase is Phase 6 Quality of Life. See `docs/PHASE_5_STATUS.md` for the account,
  deployment, and verification details.
- 2026-11-29: Phase 6 3D slice implemented. SceneView `4.76.0` replaced the 2D form placeholder,
  the Android baseline moved to compileSdk/targetSdk 37, Gradle 9.6.0, AGP 9.4.0, and JVM target 21,
  and 12 locally generated GLB assets were bundled. Final verification passed: Android unit tests,
  `assembleDebug`, `npx tsc --noEmit`, and `npx wrangler deploy --dry-run` exited 0. All 12 models
  were verified inside the debug APK. Manual device visual sign-off is pending with the prepared APK
  recorded in `docs/PHASE_6_STATUS.md`. Remaining Phase 6 items are reminders, Health Connect reads,
  two-way sync, calendar expansion, and the host preset editor.
- 2026-11-30: remaining Phase 6 implementation completed. Room v7 adds reminder settings, health
  summaries, sync state, and challenge progress columns. Local alarms, Health Connect reads, two-way
  sync, month/agenda calendar modes, and the host preset editor are all Room-driven and use only free
  on-device or existing backend facilities.
- 2026-11-30: Android verification passed on the exact pending source state.
  `.\gradlew.bat testDebugUnitTest --no-daemon` and `.\gradlew.bat assembleDebug --no-daemon` exited
  0 from `android`. New pure tests cover reminder planning, sync merge, and pull cursor behavior.
- 2026-11-30: backend verification is blocked in this session. `node`, `npm`, and `npx` are not
  installed or on `PATH`, so `npx tsc --noEmit` and `npx wrangler deploy --dry-run` were not run.
  Phase 6 final sign-off remains pending; see `docs/PHASE_6_STATUS.md`.
- 2026-12-03: 3D exercise form viewer removed. `ExerciseFormViewer.kt`, the SceneView dependency, the
  bundled `assets/models/` GLBs, and the exercise asset resolver were deleted and
  `tools/generate_exercise_models.py` was retired. Phase 6 records are kept as history and marked
  removed.
- 2026-12-03: auth unified on Clerk. `LocalIdentityStore` and the device-local user id were deleted;
  `SessionStore` now publishes the signed-in Clerk account id to `AuthSessionStore` and clears it on
  sign-out, and the shell starts on the auth gate whenever no session is active.
