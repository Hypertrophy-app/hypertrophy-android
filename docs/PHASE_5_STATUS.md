# Phase 5 Status - Social Fitness and Friend Groups

Status date: 2026-11-29
Phase state: in progress, paused for continuation
Current HEAD before this status commit: `9ee404a Phase 5 backend social sync and privacy`

## Built and verified

### Backend contracts

- `backend/src/social.ts` adds pure helpers for stable activity ids, stealth-aware presence, live set
  gating, invitation status normalization, and compact activity summary formatting.
- `backend/src/social.test.ts` adds five focused cases; the backend suite now has 39 passing tests.
- `backend/src/db/schema.ts` and `backend/drizzle/migrations/0003_social.sql` add:
  - `squad_activities` with composite indexes on `squad_id`, `user_id`, and `created_at`.
  - `workout_invitations` with composite indexes on `squad_id`, `status`, `from_user_id`,
    `to_user_id`, and `created_at`.
- `POST /api/sync` now handles:
  - `privacy_settings`, updating D1 stealth without trusting the socket client.
  - `workout_invitation`, validating squad membership for both members and rejecting self-invites or
    expired invitations.
  - `invitation_response`, validating ownership and open status before accepting or declining.
  - Idempotent `squad_activities` inserts for workout completions, challenges, group goals, battles,
    invitations, and invitation responses.
- `GET /api/squads/:squadId/social` returns one snapshot containing chat history, host session state,
  activity rows, and invitations for the signed-in member.
- `SquadRoomDO` now:
  - reads stealth from the verified handshake and suppresses live set progress when stealth is on.
  - masks `WORKING_OUT` and `RESTING` presence to `IDLE` for stealth users.
  - accepts `PRIVACY_UPDATE` for immediate socket state changes.
  - broadcasts idempotent activity rows through the `/activity` REST event endpoint.
- `/rooms/:squadId` reads the persisted stealth flag from D1 and passes it into the Durable Object.

### Verification already exited 0

From `backend`:

```powershell
npx tsc --noEmit
npx vitest run
npx wrangler deploy --dry-run
```

Result: TypeScript clean, 39 Vitest tests passed, Wrangler dry-run succeeded.

## Not built yet

### Android core data

- Room version 6 entities and migration for chat, presence, activities, invitations, and host session
  state.
- New `SocialDao` and Hilt provider.
- `UserDao` privacy write path that writes Room plus `sync_outbox`.
- Social outbox builders for privacy, invitations, and invitation responses.
- Cross-feature realtime bus for coach presence, live set progress, selected squad, stealth state, and
  active workout plan.
- `SocialRepository` that fetches `/api/squads/:squadId/social` and writes every payload into Room.

### Android realtime and UI

- `SquadViewModel` refactor so chat, presence, host session, activities, unread state, and invitations
  are Room `Flow<T>` state rather than in-memory socket state.
- REST snapshot write-through on squad selection.
- Invite-link sharing with `InviteCode.deepLink`.
- Invitation accept and decline actions that queue outbox rows and create a local scheduled workout.
- Local activity notifications for new teammate activity, with `POST_NOTIFICATIONS` runtime request
  and no paid push service.
- Host-session launch into `CoachRoute` using the cached queue.
- Squad strings extracted to resources, 48dp touch targets, semantics, and `LocalPhoenixColors`
  verification.

### Coach wiring

- Presence transitions from the coach lifecycle: working out, resting, idle.
- Live set progress publication with compact summaries only.
- `squadId` passed to `SessionOutboxBuilder` only when stealth is off.
- Host queue loaded from Room when a session is launched in `host:<squadId>` mode.

### Final closure

- Android unit tests for social codecs, pure helpers, and outbox builders.
- Full Android verification: `.\gradlew.bat testDebugUnitTest assembleDebug`.
- Backend reverification after any further backend edits.
- Roadmap Phase 5 status update to `10 C / 0 P / 0 M` and core total `56 C / 4 P / 2 M` only after
  all verification commands exit 0.

## Next move on resume

1. Add Room v6 social entities, migration, DAO, outbox builders, and repository in `core/data`.
2. Wire `SquadRealtimeBus` and refactor `SquadViewModel` to Room-backed state.
3. Wire coach presence, live sets, squad attribution, and host-session plan loading.
4. Add squad UI, notifications, permissions, string resources, and accessibility compliance.
5. Run Android and backend verification, then close Phase 5 in the roadmap and commit.

## Invariants to preserve

- UI observes Room `Flow<T>` only.
- Network writes go to Room; user actions write Room plus `sync_outbox`.
- No camera frames, raw landmarks, or pose streams leave the device.
- All AI, voice, pose detection, and 3D rendering stay local and free.
- No emojis in source, UI, comments, commits, or documentation.
