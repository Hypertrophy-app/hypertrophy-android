# Phase 5 Status - Social Fitness and Friend Groups

Status date: 2026-11-29
Phase state: complete, verification passed
Current HEAD before this status update: `228352d`; Phase 5 closure work is uncommitted.

## Closed scope

### Backend social contracts

- `backend/src/social.ts` provides stable activity ids, stealth-aware presence and live set gating,
  invitation normalization, compact activity formatting, and an idempotent host-session activity
  builder.
- `backend/src/db/schema.ts` and `backend/drizzle/migrations/0003_social.sql` define
  `squad_activities` and `workout_invitations` with composite indexes on `squad_id`, `user_id`, and
  `created_at`.
- `POST /api/sync` handles privacy settings, workout invitations, invitation responses, and
  idempotent social activity rows in one batched D1 write.
- `GET /api/squads/:squadId/social` returns one snapshot of chat, host session state, activities, and
  invitations for a verified squad member.
- `SquadRoomDO` masks stealth presence, suppresses stealth live sets, applies immediate privacy
  updates, replays host session state, and writes an `INSERT OR IGNORE` host-start activity row before
  broadcasting `ACTIVITY_EVENT`.

### Android core data

- Room version 6 adds chat, presence, activity, invitation, and host-session entities plus
  `MIGRATION_5_6`.
- `SocialDao` is the offline-first source of truth for squad surfaces and wraps invitation and
  privacy mutations with `sync_outbox` writes in transactions.
- `SocialOutboxBuilder` emits privacy, invitation, and invitation-response payloads that match the
  backend schemas.
- `SquadRealtimeBus` carries coach presence, live set progress, stealth state, selected squad, and
  published plan context across features.
- `SocialRepository` fetches the social snapshot and writes every payload into Room.

### Android realtime and UI

- `SquadViewModel` observes Room flows for chat, presence, host sessions, invitations, activity feed,
  and unread state. REST snapshots write through to Room on squad selection.
- `SquadScreen` supports invite-code sharing, invitation accept and decline, local activity
  notifications, stealth controls, host lobby launch, live status, and chat with 48dp targets,
  semantics, string resources, and `LocalPhoenixColors`.
- `SquadNotifier` posts free local notifications only when permission is granted and stealth is off;
  no push service is used.
- `POST_NOTIFICATIONS` is declared and requested at runtime.

### Coach wiring

- `CoachViewModel` publishes real presence transitions and compact live set progress, suppresses
  squad attribution when stealth is on, and loads a host session queue from Room using
  `squad:<squadId>`.
- `HypertrophyApp` opens the coach from the squad host lobby and passes the workout-open callback to
  both squad routes.

### Tests added

- `backend/src/social.test.ts` covers compact host-session activity ids and payloads in addition to
  the existing social helper cases. The backend suite has 40 passing tests.
- `SocialOutboxBuilderTest.kt` covers privacy, invitation, and invitation-response payloads.
- `SquadWireParserTest.kt` covers `ACTIVITY_EVENT` parsing and the live-set and privacy codecs.

## Verification exited 0

From `backend` with the Kaadz account pinned in `backend/wrangler.toml`:

```powershell
npx tsc --noEmit
npx vitest run
npx wrangler deploy --dry-run
npm run db:migrate:local
npm run db:migrate:remote
npx wrangler d1 migrations list hypertrophy-db --remote
npx wrangler d1 execute hypertrophy-db --remote --command "SELECT name FROM sqlite_master WHERE type='table' AND name IN ('squad_activities','workout_invitations') ORDER BY name"
```

Result: TypeScript clean, 40 Vitest tests passed, Wrangler dry-run succeeded, the local D1 migration
chain applied, all remote migrations applied with no pending entries, and both social tables verified
in remote D1.

From `android` with `JAVA_HOME=C:\Program Files\Java\jdk-21`:

```powershell
.\gradlew.bat testDebugUnitTest --console=plain
.\gradlew.bat assembleDebug --console=plain
```

Result: all Android unit tests passed and the debug APK assembled successfully. Device and emulator
checks remain deferred because they are not required by the verification protocol.

## Cloudflare account

`backend/wrangler.toml` pins `account_id = "d0255b71fe37a28634ade31a8afb60d4"` for
`kaadz@protonmail.com`. All Wrangler commands for this repository now target the account that owns
`hypertrophy-db`; no other Cloudflare account is used.

## Worker deployment

`npx wrangler deploy` succeeded from `backend` under the pinned account.

- Worker: `hypertrophy-api`
- URL: `https://hypertrophy-api.watchllm.workers.dev`
- Version ID: `a940e010-4f4d-4112-9ca4-84805ccaf106`
- Health check: `GET /health` returned `status: ok`, `service: hypertrophy-api`, and
  `environment: production`.

## Roadmap status

Phase 5 is closed at `10 C / 0 P / 0 M`. Core totals are `56 C / 4 P / 2 M`. The next sequential
phase is Phase 6 Quality of Life.

## Invariants preserved

- UI observes Room `Flow<T>` only.
- Network writes go to Room; user actions write Room plus `sync_outbox`.
- No camera frames, raw landmarks, or pose streams leave the device.
- All AI, voice, pose detection, and 3D rendering stay local and free.
- No emojis in source, UI, comments, commits, or documentation.
