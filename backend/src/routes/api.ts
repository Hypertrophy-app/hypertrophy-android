import { and, asc, desc, eq, gt, gte, inArray, lt, lte, notInArray, or, sql } from "drizzle-orm";
import { Hono } from "hono";
import { z } from "zod";

import {
  isSharedAssetKey,
  normalizeAssetKey,
  toPrivateObjectKey,
} from "../assetKeys";
import { createDb } from "../db/client";
import { ensureUser } from "../db/users";
import {
  battles,
  challengeProgress,
  challenges,
  groupGoals,
  healthSummaries,
  squadActivities,
  squadMembers,
  squads,
  syncOutbox,
  users,
  workoutInvitations,
  workoutSessions,
} from "../db/schema";
import type { Env } from "../env";
import { buildGamificationSnapshot, isoWeekKey, isoWeekRange } from "../gamification";
import { buildMilestoneCards } from "../milestones";
import type { AuthVariables } from "../middleware/auth";
import { effectivePrivacy, resolvePrivacyWinner } from "../privacy";
import {
  isSupportedOutboxEntity,
  OPAQUE_OUTBOX_ENTITIES,
  storedOutboxId,
} from "../syncEntities";
import {
  buildActivityDraft,
  formatInvitationActivity,
  formatNamedActivity,
  formatWorkoutActivity,
  isOpenInvitation,
  normalizeInvitationStatus,
  opaqueActivityKey,
} from "../social";

type AppEnv = { Bindings: Env; Variables: AuthVariables };

/** D1 accepts at most 100 bound parameters; leave headroom for the user id. */
const D1_IN_VALUES_LIMIT = 90;

/** Client clocks are tolerated, but far-future timestamps are rejected. */
const MAX_CLIENT_FUTURE_SKEW_MS = 5 * 60 * 1000;

function isFarFuture(timestamp: number, now: number): boolean {
  return timestamp > now + MAX_CLIENT_FUTURE_SKEW_MS;
}

function chunkValues<T>(values: T[], size = D1_IN_VALUES_LIMIT): T[][] {
  const chunks: T[][] = [];
  for (let index = 0; index < values.length; index += size) {
    chunks.push(values.slice(index, index + size));
  }
  return chunks;
}

const setSchema = z.object({
  exerciseId: z.string().min(1).max(80),
  setIndex: z.number().int().min(0).max(100),
  reps: z.number().int().min(0).max(1000),
  weightKg: z.number().min(0).max(2000),
  rpe: z.number().min(0).max(10).optional(),
  completedAt: z.number().int().optional(),
});

const sessionPayloadSchema = z.object({
  id: z.string().uuid(),
  squadId: z.string().min(1).max(80).nullable().optional(),
  title: z.string().trim().min(1).max(120),
  startedAt: z.number().int().positive(),
  completedAt: z.number().int().positive().optional(),
  endedAt: z.number().int().positive().optional(),
  durationSeconds: z.number().int().nonnegative().max(604800).default(0),
  sets: z.array(setSchema).min(1).max(200),
});

const gamificationMetricSchema = z.enum(["total_volume", "sessions", "streak", "reps"]);

const challengePayloadSchema = z
  .object({
    id: z.string().uuid(),
    squadId: z.string().min(1).max(80),
    title: z.string().trim().min(1).max(120),
    metricType: gamificationMetricSchema,
    targetValue: z.number().int().positive().max(1_000_000_000),
    startsAt: z.number().int().positive(),
    endsAt: z.number().int().positive(),
  })
  .refine((value) => value.endsAt > value.startsAt, {
    message: "endsAt must be after startsAt",
    path: ["endsAt"],
  });

const groupGoalPayloadSchema = challengePayloadSchema;

const battlePayloadSchema = z
  .object({
    id: z.string().uuid(),
    squadId: z.string().min(1).max(80),
    opponentId: z.string().min(1).max(120),
    metricType: gamificationMetricSchema,
    targetValue: z.number().int().positive().max(1_000_000_000),
    startsAt: z.number().int().positive(),
    endsAt: z.number().int().positive(),
  })
  .refine((value) => value.endsAt > value.startsAt, {
    message: "endsAt must be after startsAt",
    path: ["endsAt"],
  });

const outboxEntrySchema = z.object({
  id: z.string().min(1).max(120),
  entityType: z.string().min(1).max(80),
  entityId: z.string().min(1).max(120),
  operation: z.enum(["create", "update", "delete"]),
  payload: z.unknown(),
  createdAt: z.number().int().positive(),
});

const syncSchema = z.object({
  entries: z.array(outboxEntrySchema).min(1).max(100),
});

const privacySchema = z.object({
  stealthMode: z.boolean(),
  updatedAt: z.number().int().positive().optional(),
});

const challengeProgressSchema = z.object({
  challengeId: z.string().min(1).max(120),
  squadId: z.string().min(1).max(80),
  displayName: z.string().trim().max(120).optional().default(""),
  progressValue: z.number().min(0).max(1_000_000_000),
  updatedAt: z.number().int().positive(),
  createdAt: z.number().int().positive().optional(),
});

const healthSummarySchema = z.object({
  dayEpoch: z.number().int().nonnegative(),
  steps: z.number().int().nonnegative().max(1_000_000),
  distanceMeters: z.number().min(0).max(1_000_000),
  activeCalories: z.number().min(0).max(100_000),
  workoutMinutes: z.number().int().nonnegative().max(1_440),
  updatedAt: z.number().int().positive(),
});

const workoutInvitationSchema = z
  .object({
    id: z.string().uuid(),
    squadId: z.string().min(1).max(80),
    toUserId: z.string().min(1).max(120),
    title: z.string().trim().min(1).max(120),
    note: z.string().trim().max(280).optional(),
    exercisesJson: z.string().min(2).max(20_000),
    createdAt: z.number().int().positive(),
    expiresAt: z.number().int().positive(),
  })
  .refine((value) => value.expiresAt > value.createdAt, {
    message: "expiresAt must be after createdAt",
    path: ["expiresAt"],
  });

const invitationResponseSchema = z.object({
  id: z.string().uuid(),
  invitationId: z.string().min(1).max(120),
  response: z.enum(["accepted", "declined"]),
  respondedAt: z.number().int().positive(),
});

const createSquadSchema = z.object({
  name: z.string().trim().min(2).max(60),
});

const joinSquadSchema = z.object({
  inviteCode: z.string().trim().min(4).max(40),
});

export const apiRoutes = new Hono<AppEnv>();

function newInviteCode(): string {
  return crypto.randomUUID().replace(/-/g, "").slice(0, 6).toUpperCase();
}

// Batch sync: one D1 batch per request.
apiRoutes.post("/sync", async (c) => {
  const parsed = syncSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) {
    return c.json({ error: "invalid_payload", issues: parsed.error.issues }, 400);
  }

  const db = createDb(c.env.DB);
  const userId = c.get("userId");
  const now = Date.now();
  await ensureUser(db, userId);

  const entries = parsed.data.entries;
  const synced: string[] = [];
  const failed: { id: string; error: string }[] = [];

  // Parse all typed payloads up front so squad membership and PR history can
  // be loaded with a fixed number of reads instead of one query per entry.
  const parsedSessions = new Map<string, z.infer<typeof sessionPayloadSchema>>();
  const parsedChallenges = new Map<string, z.infer<typeof challengePayloadSchema>>();
  const parsedGoals = new Map<string, z.infer<typeof groupGoalPayloadSchema>>();
  const parsedBattles = new Map<string, z.infer<typeof battlePayloadSchema>>();
  const parsedPrivacy = new Map<string, z.infer<typeof privacySchema>>();
  const parsedInvitations = new Map<string, z.infer<typeof workoutInvitationSchema>>();
  const parsedResponses = new Map<string, z.infer<typeof invitationResponseSchema>>();
  const parsedProgress = new Map<string, z.infer<typeof challengeProgressSchema>>();
  const parsedHealth = new Map<string, z.infer<typeof healthSummarySchema>>();
  for (const entry of entries) {
    if (!isSupportedOutboxEntity(entry.entityType)) {
      failed.push({ id: entry.id, error: "unsupported_entity_type" });
      continue;
    }
    if (entry.entityType === "workout_session") {
      const parsed = sessionPayloadSchema.safeParse(entry.payload);
      if (!parsed.success) {
        failed.push({ id: entry.id, error: "invalid_session_payload" });
        continue;
      }
      parsedSessions.set(entry.id, parsed.data);
    } else if (entry.entityType === "challenge") {
      const parsed = challengePayloadSchema.safeParse(entry.payload);
      if (!parsed.success) {
        failed.push({ id: entry.id, error: "invalid_challenge_payload" });
        continue;
      }
      parsedChallenges.set(entry.id, parsed.data);
    } else if (entry.entityType === "group_goal") {
      const parsed = groupGoalPayloadSchema.safeParse(entry.payload);
      if (!parsed.success) {
        failed.push({ id: entry.id, error: "invalid_group_goal_payload" });
        continue;
      }
      parsedGoals.set(entry.id, parsed.data);
    } else if (entry.entityType === "battle") {
      const parsed = battlePayloadSchema.safeParse(entry.payload);
      if (!parsed.success) {
        failed.push({ id: entry.id, error: "invalid_battle_payload" });
        continue;
      }
      parsedBattles.set(entry.id, parsed.data);
    } else if (entry.entityType === "privacy_settings") {
      const parsed = privacySchema.safeParse(entry.payload);
      if (!parsed.success) {
        failed.push({ id: entry.id, error: "invalid_privacy_payload" });
        continue;
      }
      const updatedAt = parsed.data.updatedAt ?? entry.createdAt;
      if (isFarFuture(updatedAt, now)) {
        failed.push({ id: entry.id, error: "future_privacy_timestamp" });
        continue;
      }
      parsedPrivacy.set(entry.id, { ...parsed.data, updatedAt });
    } else if (entry.entityType === "workout_invitation") {
      const parsed = workoutInvitationSchema.safeParse(entry.payload);
      if (!parsed.success) {
        failed.push({ id: entry.id, error: "invalid_invitation_payload" });
        continue;
      }
      parsedInvitations.set(entry.id, parsed.data);
    } else if (entry.entityType === "invitation_response") {
      const parsed = invitationResponseSchema.safeParse(entry.payload);
      if (!parsed.success) {
        failed.push({ id: entry.id, error: "invalid_invitation_response_payload" });
        continue;
      }
      parsedResponses.set(entry.id, parsed.data);
    } else if (entry.entityType === "challenge_progress") {
      const parsed = challengeProgressSchema.safeParse(entry.payload);
      if (!parsed.success) {
        failed.push({ id: entry.id, error: "invalid_challenge_progress_payload" });
        continue;
      }
      if (isFarFuture(parsed.data.updatedAt, now)) {
        failed.push({ id: entry.id, error: "future_progress_timestamp" });
        continue;
      }
      parsedProgress.set(entry.id, parsed.data);
    } else if (entry.entityType === "health_summary") {
      const parsed = healthSummarySchema.safeParse(entry.payload);
      if (!parsed.success) {
        failed.push({ id: entry.id, error: "invalid_health_summary_payload" });
        continue;
      }
      if (isFarFuture(parsed.data.updatedAt, now)) {
        failed.push({ id: entry.id, error: "future_health_timestamp" });
        continue;
      }
      parsedHealth.set(entry.id, parsed.data);
    }
  }

  // A client-supplied squadId is only trusted when the authenticated user is
  // actually a member. Battles additionally require the opponent to be a member.
  const requestedSquadIds = [
    ...new Set(
      [
        ...[...parsedSessions.values()].map((session) => session.squadId),
        ...[...parsedChallenges.values()].map((challenge) => challenge.squadId),
        ...[...parsedGoals.values()].map((goal) => goal.squadId),
        ...[...parsedBattles.values()].map((battle) => battle.squadId),
        ...[...parsedInvitations.values()].map((invitation) => invitation.squadId),
        ...[...parsedProgress.values()].map((progress) => progress.squadId),
      ].filter((squadId): squadId is string => typeof squadId === "string" && squadId.length > 0),
    ),
  ];
  const membership = new Map<string, Set<string>>();
  for (const squadIds of chunkValues(requestedSquadIds)) {
    const membershipRows = await db
      .select({ squadId: squadMembers.squadId, userId: squadMembers.userId })
      .from(squadMembers)
      .where(inArray(squadMembers.squadId, squadIds));
    for (const row of membershipRows) {
      const usersInSquad = membership.get(row.squadId) ?? new Set<string>();
      usersInSquad.add(row.userId);
      membership.set(row.squadId, usersInSquad);
    }
  }
  const isMember = (squadId: string, memberId: string): boolean =>
    membership.get(squadId)?.has(memberId) ?? false;
  const memberSquadIds = new Set(
    [...membership.entries()]
      .filter(([, members]) => members.has(userId))
      .map(([squadId]) => squadId),
  );

  const incomingSessionIds = [
    ...new Set([...parsedSessions.values()].map((session) => session.id)),
  ];
  const existingSessionOwners = new Map<string, string>();
  for (const ids of chunkValues(incomingSessionIds)) {
    const rows = await db
      .select({ id: workoutSessions.id, userId: workoutSessions.userId })
      .from(workoutSessions)
      .where(inArray(workoutSessions.id, ids));
    for (const row of rows) existingSessionOwners.set(row.id, row.userId);
  }

  // Privacy is read from D1, never from the client, so stealth survives a
  // reconnect and cannot be bypassed by a crafted socket frame.
  const privacyRows = await db
    .select({ stealth: users.privacyStealthMode, updatedAt: users.updatedAt })
    .from(users)
    .where(eq(users.id, userId))
    .limit(1);
  const persistedPrivacyRow = privacyRows[0];
  const persistedPrivacy = {
    stealth: persistedPrivacyRow?.stealth ?? false,
    updatedAt: persistedPrivacyRow?.updatedAt ?? 0,
  };
  const privacyCandidates = [...parsedPrivacy.entries()].map(([entryId, privacy]) => ({
    entryId,
    updatedAt: privacy.updatedAt ?? now,
    stealthMode: privacy.stealthMode,
  }));
  const winningPrivacy = resolvePrivacyWinner(privacyCandidates, persistedPrivacy);
  // One effective value for the whole batch: a privacy toggle in this upload
  // must suppress every activity emitted by the same upload.
  const effectiveStealth = effectivePrivacy(privacyCandidates, persistedPrivacy);

  const existingInvitations = new Map<
    string,
    {
      id: string;
      squadId: string;
      fromUserId: string;
      toUserId: string;
      title: string;
      status: string;
    }
  >();
  const invitationIds = [...new Set([...parsedResponses.values()].map((response) => response.invitationId))];
  for (const ids of chunkValues(invitationIds)) {
    const rows = await db
      .select({
        id: workoutInvitations.id,
        squadId: workoutInvitations.squadId,
        fromUserId: workoutInvitations.fromUserId,
        toUserId: workoutInvitations.toUserId,
        title: workoutInvitations.title,
        status: workoutInvitations.status,
      })
      .from(workoutInvitations)
      .where(inArray(workoutInvitations.id, ids));
    for (const row of rows) existingInvitations.set(row.id, row);
  }

  // Progress rows must belong to the challenge they claim, not merely to a
  // squad the caller joined. The conditional upserts below enforce newer-wins
  // inside D1 so concurrent batches cannot rewind a row.
  const challengeSquads = new Map<string, string>();
  const progressChallengeIds = [
    ...new Set([...parsedProgress.values()].map((progress) => progress.challengeId)),
  ];
  for (const ids of chunkValues(progressChallengeIds)) {
    const rows = await db
      .select({ id: challenges.id, squadId: challenges.squadId })
      .from(challenges)
      .where(inArray(challenges.id, ids));
    for (const row of rows) challengeSquads.set(row.id, row.squadId);
  }
  // A batch may create a challenge and report progress for it together.
  for (const challenge of parsedChallenges.values()) {
    challengeSquads.set(challenge.id, challenge.squadId);
  }

  const pendingCards: { squadId: string; userId: string; body: string }[] = [];
  const activityDrafts: ReturnType<typeof buildActivityDraft>[] = [];
  if (memberSquadIds.size > 0) {
    // Milestone idempotency: a retried sync reuses the outbox entry id, so an
    // id that is already persisted means the cards were already emitted.
    const alreadySyncedEntryIds = new Set<string>();
    const storedEntryIds = entries.map((entry) => storedOutboxId(userId, entry.id));
    for (const ids of chunkValues(storedEntryIds)) {
      const priorOutboxRows = await db
        .select({ id: syncOutbox.id })
        .from(syncOutbox)
        .where(inArray(syncOutbox.id, ids));
      for (const row of priorOutboxRows) alreadySyncedEntryIds.add(row.id);
    }

    // Defensive second guard: a session that already exists (for example it
    // was written by POST /v1/workouts/sessions) must not produce cards again.
    const existingSessionIds = new Set(existingSessionOwners.keys());

    // Sync writes are batched, so the incoming rows are invisible to this
    // query. Excluding every incoming session id also stops an entry from
    // being compared against itself when one payload contains several
    // sessions. Bounded to recent history to keep the read cheap.
    const historyRows = await db
      .select({ setsJson: workoutSessions.setsJson })
      .from(workoutSessions)
      .where(
        incomingSessionIds.length > 0
          ? and(eq(workoutSessions.userId, userId), notInArray(workoutSessions.id, incomingSessionIds))
          : eq(workoutSessions.userId, userId),
      )
      .orderBy(desc(workoutSessions.createdAt))
      .limit(500);
    const priorSetsJson = historyRows.map((row) => row.setsJson);

    const [userRow] = await db
      .select({ displayName: users.displayName })
      .from(users)
      .where(eq(users.id, userId))
      .limit(1);
    const displayName = userRow?.displayName?.trim() || userId;

    for (const [entryId, session] of parsedSessions) {
      const squadId =
        session.squadId && memberSquadIds.has(session.squadId) ? session.squadId : null;
      if (!squadId) continue;
      if (
        alreadySyncedEntryIds.has(storedOutboxId(userId, entryId)) ||
        existingSessionIds.has(session.id)
      ) {
        continue;
      }

      if (!effectiveStealth) {
        const cards = buildMilestoneCards({
          displayName,
          sessionTitle: session.title,
          sets: session.sets,
          priorSetsJson,
        });
        for (const card of cards) {
          pendingCards.push({ squadId, userId: card.userId, body: card.body });
        }
        const totalVolumeKg = session.sets.reduce(
          (sum, set) => sum + set.reps * set.weightKg,
          0,
        );
        activityDrafts.push(
          buildActivityDraft({
            entityId: opaqueActivityKey(
              userId,
              session.startedAt,
              session.title,
              session.sets.length,
              totalVolumeKg,
            ),
            squadId,
            userId,
            type: "workout_session",
            title: session.title,
            body: formatWorkoutActivity({
              displayName,
              title: session.title,
              totalVolumeKg,
              setCount: session.sets.length,
            }),
            payload: { totalVolumeKg, setCount: session.sets.length },
            createdAt: now,
          }),
        );
      }
    }
  }

  const statements: any[] = [];
  for (const entry of entries) {
    // Always record the outbox entry idempotently.
    statements.push(
      db
        .insert(syncOutbox)
        .values({
          id: storedOutboxId(userId, entry.id),
          userId,
          entityType: entry.entityType,
          entityId: entry.entityId,
          operation: entry.operation,
          payloadJson: JSON.stringify(entry.payload ?? null),
          createdAt: entry.createdAt,
        })
        .onConflictDoNothing(),
    );

    if (entry.entityType === "workout_session") {
      const session = parsedSessions.get(entry.id);
      if (!session) continue; // Already reported in `failed`.
      const ownerId = existingSessionOwners.get(session.id);
      if (ownerId && ownerId !== userId) {
        failed.push({ id: entry.id, error: "not_owner" });
        continue;
      }

      const squadId =
        session.squadId && memberSquadIds.has(session.squadId) ? session.squadId : null;
      const endedAt = session.endedAt ?? session.completedAt ?? session.startedAt;
      const totalVolumeKg = Math.round(
        session.sets.reduce((sum, set) => sum + set.reps * set.weightKg, 0),
      );
      const values = {
        title: session.title,
        startedAt: session.startedAt,
        endedAt,
        durationSeconds: session.durationSeconds,
        totalVolumeKg,
        setsJson: JSON.stringify(session.sets),
      };
      statements.push(
        db
          .insert(workoutSessions)
          .values({ id: session.id, userId, squadId, ...values, createdAt: now })
          .onConflictDoNothing(),
      );
      // The update is scoped to the owner as well, closing the race where a
      // session id is learned between the ownership read and this batch.
      statements.push(
        db
          .update(workoutSessions)
          .set(values)
          .where(and(eq(workoutSessions.id, session.id), eq(workoutSessions.userId, userId))),
      );
    } else if (entry.entityType === "challenge") {
      const challenge = parsedChallenges.get(entry.id);
      if (!challenge) continue; // Already reported in `failed`.
      if (!isMember(challenge.squadId, userId)) {
        failed.push({ id: entry.id, error: "not_a_squad_member" });
        continue;
      }
      statements.push(
        db
          .insert(challenges)
          .values({
            id: challenge.id,
            squadId: challenge.squadId,
            title: challenge.title,
            metricType: challenge.metricType,
            targetValue: challenge.targetValue,
            startsAt: challenge.startsAt,
            endsAt: challenge.endsAt,
            createdAt: now,
            createdBy: userId,
          })
          .onConflictDoNothing(),
      );
      if (!effectiveStealth) {
        activityDrafts.push(
          buildActivityDraft({
            entityId: challenge.id,
            squadId: challenge.squadId,
            userId,
            type: "challenge",
            title: challenge.title,
            body: formatNamedActivity(userId, "started a challenge", challenge.title),
            payload: { challengeId: challenge.id },
            createdAt: now,
          }),
        );
      }
    } else if (entry.entityType === "group_goal") {
      const goal = parsedGoals.get(entry.id);
      if (!goal) continue;
      if (!isMember(goal.squadId, userId)) {
        failed.push({ id: entry.id, error: "not_a_squad_member" });
        continue;
      }
      statements.push(
        db
          .insert(groupGoals)
          .values({
            id: goal.id,
            squadId: goal.squadId,
            title: goal.title,
            metricType: goal.metricType,
            targetValue: goal.targetValue,
            startsAt: goal.startsAt,
            endsAt: goal.endsAt,
            createdAt: now,
            createdBy: userId,
          })
          .onConflictDoNothing(),
      );
      if (!effectiveStealth) {
        activityDrafts.push(
          buildActivityDraft({
            entityId: goal.id,
            squadId: goal.squadId,
            userId,
            type: "group_goal",
            title: goal.title,
            body: formatNamedActivity(userId, "started a group goal", goal.title),
            payload: { goalId: goal.id },
            createdAt: now,
          }),
        );
      }
    } else if (entry.entityType === "battle") {
      const battle = parsedBattles.get(entry.id);
      if (!battle) continue;
      if (
        battle.opponentId === userId ||
        !isMember(battle.squadId, userId) ||
        !isMember(battle.squadId, battle.opponentId)
      ) {
        failed.push({ id: entry.id, error: "invalid_battle_participants" });
        continue;
      }
      statements.push(
        db
          .insert(battles)
          .values({
            id: battle.id,
            squadId: battle.squadId,
            challengerId: userId,
            opponentId: battle.opponentId,
            metricType: battle.metricType,
            targetValue: battle.targetValue,
            startsAt: battle.startsAt,
            endsAt: battle.endsAt,
            createdAt: now,
          })
          .onConflictDoNothing(),
      );
      if (!effectiveStealth) {
        activityDrafts.push(
          buildActivityDraft({
            entityId: battle.id,
            squadId: battle.squadId,
            userId,
            type: "battle",
            title: battle.metricType,
            body: formatNamedActivity(userId, "challenged", battle.opponentId),
            payload: { battleId: battle.id },
            createdAt: now,
          }),
        );
      }
    } else if (entry.entityType === "privacy_settings") {
      const privacy = parsedPrivacy.get(entry.id);
      if (!privacy) continue;
      // Only the newest valid entry wins, and the D1 predicate prevents a
      // concurrent older request from rewinding the toggle.
      if (
        winningPrivacy?.entryId === entry.id &&
        (privacy.updatedAt ?? 0) > persistedPrivacy.updatedAt
      ) {
        statements.push(
          db
            .update(users)
            .set({ privacyStealthMode: privacy.stealthMode, updatedAt: privacy.updatedAt ?? now })
            .where(
              and(
                eq(users.id, userId),
                lt(users.updatedAt, privacy.updatedAt ?? now),
              ),
            ),
        );
      }
    } else if (entry.entityType === "workout_invitation") {
      const invitation = parsedInvitations.get(entry.id);
      if (!invitation) continue;
      if (
        invitation.toUserId === userId ||
        invitation.expiresAt <= now ||
        !isMember(invitation.squadId, userId) ||
        !isMember(invitation.squadId, invitation.toUserId)
      ) {
        failed.push({ id: entry.id, error: "invalid_invitation_participants" });
        continue;
      }
      statements.push(
        db
          .insert(workoutInvitations)
          .values({
            id: invitation.id,
            squadId: invitation.squadId,
            fromUserId: userId,
            toUserId: invitation.toUserId,
            title: invitation.title,
            note: invitation.note ?? null,
            exercisesJson: invitation.exercisesJson,
            status: "pending",
            createdAt: invitation.createdAt,
            expiresAt: invitation.expiresAt,
          })
          .onConflictDoNothing(),
      );
      if (!effectiveStealth) {
        activityDrafts.push(
          buildActivityDraft({
            entityId: invitation.id,
            squadId: invitation.squadId,
            userId,
            type: "invitation",
            title: invitation.title,
            body: formatInvitationActivity(userId, invitation.title),
            payload: { invitationId: invitation.id },
            createdAt: now,
          }),
        );
      }
    } else if (entry.entityType === "invitation_response") {
      const response = parsedResponses.get(entry.id);
      if (!response) continue;
      const invitation = existingInvitations.get(response.invitationId);
      if (
        !invitation ||
        invitation.toUserId !== userId ||
        !isOpenInvitation(invitation.status) ||
        !isMember(invitation.squadId, userId)
      ) {
        failed.push({ id: entry.id, error: "invalid_invitation_response" });
        continue;
      }
      statements.push(
        db
          .update(workoutInvitations)
          .set({ status: response.response, respondedAt: response.respondedAt })
          .where(
            and(
              eq(workoutInvitations.id, invitation.id),
              eq(workoutInvitations.toUserId, userId),
              eq(workoutInvitations.status, "pending"),
            ),
          ),
      );
      if (!effectiveStealth) {
        activityDrafts.push(
          buildActivityDraft({
            entityId: `response:${invitation.id}`,
            squadId: invitation.squadId,
            userId,
            type: "invitation_response",
            title: invitation.title,
            body: formatInvitationActivity(userId, invitation.title, normalizeInvitationStatus(response.response)),
            payload: { invitationId: invitation.id, status: response.response },
            createdAt: response.respondedAt,
          }),
        );
      }
    } else if (entry.entityType === "challenge_progress") {
      const progress = parsedProgress.get(entry.id);
      if (!progress) continue;
      if (!isMember(progress.squadId, userId)) {
        failed.push({ id: entry.id, error: "not_a_squad_member" });
        continue;
      }
      if (challengeSquads.get(progress.challengeId) !== progress.squadId) {
        failed.push({ id: entry.id, error: "invalid_challenge_progress" });
        continue;
      }
      statements.push(
        db
          .insert(challengeProgress)
          .values({
            challengeId: progress.challengeId,
            userId,
            squadId: progress.squadId,
            displayName: progress.displayName,
            progressValue: progress.progressValue,
            updatedAt: progress.updatedAt,
            createdAt: progress.createdAt ?? progress.updatedAt,
          })
          .onConflictDoUpdate({
            target: [challengeProgress.challengeId, challengeProgress.userId],
            set: {
              squadId: progress.squadId,
              displayName: progress.displayName,
              progressValue: progress.progressValue,
              updatedAt: progress.updatedAt,
            },
            where: sql`${challengeProgress.updatedAt} < excluded.updated_at`,
          }),
      );
    } else if (entry.entityType === "health_summary") {
      const summary = parsedHealth.get(entry.id);
      if (!summary) continue;
      statements.push(
        db
          .insert(healthSummaries)
          .values({
            userId,
            dayEpoch: summary.dayEpoch,
            steps: summary.steps,
            distanceMeters: summary.distanceMeters,
            activeCalories: summary.activeCalories,
            workoutMinutes: summary.workoutMinutes,
            updatedAt: summary.updatedAt,
          })
          .onConflictDoUpdate({
            target: [healthSummaries.userId, healthSummaries.dayEpoch],
            set: {
              steps: summary.steps,
              distanceMeters: summary.distanceMeters,
              activeCalories: summary.activeCalories,
              workoutMinutes: summary.workoutMinutes,
              updatedAt: summary.updatedAt,
            },
            where: sql`${healthSummaries.updatedAt} < excluded.updated_at`,
          }),
      );
    } else if (OPAQUE_OUTBOX_ENTITIES.has(entry.entityType)) {
      // The durable outbox row written above is the backup for planner data.
    } else {
      failed.push({ id: entry.id, error: "unsupported_entity_type" });
      continue;
    }

    synced.push(entry.id);
  }

  for (const draft of activityDrafts) {
    statements.push(
      db
        .insert(squadActivities)
        .values({
          id: draft.id,
          squadId: draft.squadId,
          userId: draft.userId,
          type: draft.type,
          title: draft.title,
          body: draft.body,
          payloadJson: draft.payloadJson,
          createdAt: draft.createdAt,
        })
        .onConflictDoNothing(),
    );
  }

  if (statements.length > 0) {
    await db.batch(statements as any);
  }

  // Milestone cards are best-effort: a Durable Object hiccup must never fail
  // an otherwise durable sync, so errors are logged and swallowed.
  const milestones: string[] = [];
  for (const card of pendingCards) {
    try {
      const stub = c.env.SQUAD_ROOM.get(c.env.SQUAD_ROOM.idFromName(card.squadId));
      const response = await stub.fetch("https://squad-room.internal/messages", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({
          squadId: card.squadId,
          userId: card.userId,
          body: card.body,
        }),
      });
      if (!response.ok) {
        console.error("milestone_post_failed", card.squadId, response.status);
        continue;
      }
      milestones.push(card.body);
    } catch (error) {
      console.error("milestone_post_failed", card.squadId, String(error));
    }
  }

  // Activity events are best-effort realtime detail; the durable feed row is
  // already written to D1, so a socket failure never loses the notification.
  for (const draft of activityDrafts) {
    try {
      const stub = c.env.SQUAD_ROOM.get(c.env.SQUAD_ROOM.idFromName(draft.squadId));
      const response = await stub.fetch("https://squad-room.internal/activity", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ squadId: draft.squadId, activity: draft }),
      });
      if (!response.ok) {
        console.error("activity_post_failed", draft.squadId, response.status);
      }
    } catch (error) {
      console.error("activity_post_failed", draft.squadId, String(error));
    }
  }

  return c.json({ synced, failed, milestones, syncedAt: now });
});

/**
 * Pulls only rows owned by the authenticated user. The client merges this
 * snapshot into Room with a durable cursor, so the UI never reads the network.
 *
 * Rows are paged internally so a single response never silently drops rows
 * beyond a fixed page size. pulledAt only advances past data that was fully
 * returned; when a safety cap is hit, the cursor stops at the last returned
 * row so the next poll continues without skipping data.
 */
apiRoutes.get("/sync/pull", async (c) => {
  const rawSince = Number(c.req.query("since") ?? "0");
  if (!Number.isFinite(rawSince) || rawSince < 0) {
    return c.json({ error: "invalid_cursor" }, 400);
  }
  const since = Math.floor(rawSince);
  const db = createDb(c.env.DB);
  const userId = c.get("userId");
  const now = Date.now();
  const pageSize = 200;
  const maxRowsPerTable = 2000;

  const sessionRows: Array<typeof workoutSessions.$inferSelect> = [];
  let sessionCursor = since;
  let sessionsExhausted = true;
  for (let page = 0; page < Math.ceil(maxRowsPerTable / pageSize); page++) {
    const rows = await db
      .select()
      .from(workoutSessions)
      .where(and(eq(workoutSessions.userId, userId), gt(workoutSessions.createdAt, sessionCursor)))
      .orderBy(asc(workoutSessions.createdAt), asc(workoutSessions.id))
      .limit(pageSize);
    if (rows.length === 0) break;
    for (const row of rows) sessionRows.push(row);
    sessionCursor = rows[rows.length - 1]!.createdAt;
    sessionsExhausted = rows.length < pageSize;
    if (sessionsExhausted) break;
  }

  const progressRows: Array<typeof challengeProgress.$inferSelect> = [];
  let progressCursor = since;
  let progressExhausted = true;
  for (let page = 0; page < Math.ceil(maxRowsPerTable / pageSize); page++) {
    const rows = await db
      .select()
      .from(challengeProgress)
      .where(and(eq(challengeProgress.userId, userId), gt(challengeProgress.updatedAt, progressCursor)))
      .orderBy(asc(challengeProgress.updatedAt), asc(challengeProgress.challengeId))
      .limit(pageSize);
    if (rows.length === 0) break;
    for (const row of rows) progressRows.push(row);
    progressCursor = rows[rows.length - 1]!.updatedAt;
    progressExhausted = rows.length < pageSize;
    if (progressExhausted) break;
  }

  const healthRows: Array<typeof healthSummaries.$inferSelect> = [];
  let healthCursor = since;
  let healthExhausted = true;
  for (let page = 0; page < Math.ceil(maxRowsPerTable / pageSize); page++) {
    const rows = await db
      .select()
      .from(healthSummaries)
      .where(and(eq(healthSummaries.userId, userId), gt(healthSummaries.updatedAt, healthCursor)))
      .orderBy(asc(healthSummaries.updatedAt), asc(healthSummaries.dayEpoch))
      .limit(pageSize);
    if (rows.length === 0) break;
    for (const row of rows) healthRows.push(row);
    healthCursor = rows[rows.length - 1]!.updatedAt;
    healthExhausted = rows.length < pageSize;
    if (healthExhausted) break;
  }

  // Backward-compatible cursor: old clients advance by pulledAt only. When any
  // table hit the safety cap, stop at the earliest incomplete table cursor so
  // the next poll continues without skipping rows.
  let pulledAt = now;
  if (!sessionsExhausted || !progressExhausted || !healthExhausted) {
    const caps = [
      sessionsExhausted ? Number.POSITIVE_INFINITY : sessionCursor,
      progressExhausted ? Number.POSITIVE_INFINITY : progressCursor,
      healthExhausted ? Number.POSITIVE_INFINITY : healthCursor,
    ];
    pulledAt = Math.min(...caps);
  }

  return c.json({
    since,
    pulledAt,
    hasMore: !sessionsExhausted || !progressExhausted || !healthExhausted,
    sessions: sessionRows.map((row) => ({
      id: row.id,
      squadId: row.squadId,
      title: row.title,
      startedAt: row.startedAt,
      endedAt: row.endedAt,
      durationSeconds: row.durationSeconds,
      totalVolumeKg: row.totalVolumeKg,
      avgFormScore: row.avgFormScore,
      aiRecapText: row.aiRecapText,
      setsJson: row.setsJson,
      createdAt: row.createdAt,
    })),
    challengeProgress: progressRows.map((row) => ({
      challengeId: row.challengeId,
      userId: row.userId,
      squadId: row.squadId,
      displayName: row.displayName,
      progressValue: row.progressValue,
      updatedAt: row.updatedAt,
      createdAt: row.createdAt,
    })),
    healthSummaries: healthRows.map((row) => ({
      userId: row.userId,
      dayEpoch: row.dayEpoch,
      steps: row.steps,
      distanceMeters: row.distanceMeters,
      activeCalories: row.activeCalories,
      workoutMinutes: row.workoutMinutes,
      updatedAt: row.updatedAt,
    })),
  });
});

/**
 * One offline snapshot per squad. The UI only ever reads Room; this endpoint
 * exists so the repository can write socket history, the host queue, activity,
 * and invitations into Room in a single refresh.
 */
apiRoutes.get("/squads/:squadId/social", async (c) => {
  const db = createDb(c.env.DB);
  const userId = c.get("userId");
  const squadId = c.req.param("squadId");

  const [membership] = await db
    .select({ userId: squadMembers.userId })
    .from(squadMembers)
    .where(and(eq(squadMembers.squadId, squadId), eq(squadMembers.userId, userId)))
    .limit(1);
  if (!membership) {
    return c.json({ error: "not_a_squad_member" }, 403);
  }

  const stub = c.env.SQUAD_ROOM.get(c.env.SQUAD_ROOM.idFromName(squadId));
  const [messagesResponse, sessionResponse] = await Promise.all([
    stub.fetch("https://squad-room.internal/messages?squadId=" + encodeURIComponent(squadId)),
    stub.fetch("https://squad-room.internal/session?squadId=" + encodeURIComponent(squadId)),
  ]);
  const messagesPayload = messagesResponse.ok ? await messagesResponse.json() : { messages: [] };
  const sessionPayload = sessionResponse.ok ? await sessionResponse.json() : { session: null };

  const activities = await db
    .select({
      id: squadActivities.id,
      squadId: squadActivities.squadId,
      userId: squadActivities.userId,
      type: squadActivities.type,
      title: squadActivities.title,
      body: squadActivities.body,
      payloadJson: squadActivities.payloadJson,
      createdAt: squadActivities.createdAt,
    })
    .from(squadActivities)
    .leftJoin(users, eq(users.id, squadActivities.userId))
    .where(
      and(
        eq(squadActivities.squadId, squadId),
        or(eq(squadActivities.userId, "system"), eq(users.privacyStealthMode, false)),
      ),
    )
    .orderBy(desc(squadActivities.createdAt))
    .limit(50);
  const invitations = await db
    .select()
    .from(workoutInvitations)
    .where(
      and(
        eq(workoutInvitations.squadId, squadId),
        or(
          eq(workoutInvitations.toUserId, userId),
          eq(workoutInvitations.fromUserId, userId),
        ),
      ),
    )
    .orderBy(desc(workoutInvitations.createdAt))
    .limit(50);

  return c.json({
    messages: Array.isArray((messagesPayload as any).messages) ? (messagesPayload as any).messages : [],
    activities,
    invitations,
    session: (sessionPayload as any).session ?? null,
  });
});

// Squad management
apiRoutes.get("/squads", async (c) => {
  const db = createDb(c.env.DB);
  const userId = c.get("userId");

  const rows = await db
    .select({
      id: squads.id,
      name: squads.name,
      ownerId: squads.ownerId,
      createdAt: squads.createdAt,
      inviteCode: squads.inviteCode,
      role: squadMembers.role,
    })
    .from(squadMembers)
    .innerJoin(squads, eq(squads.id, squadMembers.squadId))
    .where(eq(squadMembers.userId, userId))
    .orderBy(desc(squads.createdAt))
    .limit(50);

  return c.json({ squads: rows });
});

apiRoutes.post("/squads", async (c) => {
  const parsed = createSquadSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) {
    return c.json({ error: "invalid_payload", issues: parsed.error.issues }, 400);
  }

  const db = createDb(c.env.DB);
  const userId = c.get("userId");
  const now = Date.now();
  await ensureUser(db, userId);

  const id = crypto.randomUUID();
  let inviteCode = newInviteCode();
  // Best-effort uniqueness; collisions are astronomically unlikely.
  for (let i = 0; i < 3; i++) {
    const existing = await db
      .select({ id: squads.id })
      .from(squads)
      .where(eq(squads.inviteCode, inviteCode))
      .limit(1);
    if (existing.length === 0) break;
    inviteCode = newInviteCode();
  }

  await db.batch([
    db.insert(squads).values({
      id,
      name: parsed.data.name,
      inviteCode,
      ownerId: userId,
      createdAt: now,
    }),
    db.insert(squadMembers).values({
      squadId: id,
      userId,
      role: "owner",
      joinedAt: now,
    }),
  ]);

  return c.json({ id, name: parsed.data.name, inviteCode, ownerId: userId, createdAt: now }, 201);
});

apiRoutes.post("/squads/join", async (c) => {
  const parsed = joinSquadSchema.safeParse(await c.req.json().catch(() => null));
  if (!parsed.success) {
    return c.json({ error: "invalid_payload", issues: parsed.error.issues }, 400);
  }

  const db = createDb(c.env.DB);
  const userId = c.get("userId");
  const now = Date.now();
  await ensureUser(db, userId);

  const squad = await db
    .select({ id: squads.id, name: squads.name })
    .from(squads)
    .where(eq(squads.inviteCode, parsed.data.inviteCode))
    .limit(1);

  if (squad.length === 0) {
    return c.json({ error: "invalid_invite_code" }, 404);
  }

  const foundSquad = squad[0];
  if (!foundSquad) {
    return c.json({ error: "invalid_invite_code" }, 404);
  }

  const squadId = foundSquad.id;
  await db
    .insert(squadMembers)
    .values({ squadId, userId, role: "athlete", joinedAt: now })
    .onConflictDoNothing();

  return c.json({ squadId, name: foundSquad.name, joinedAt: now }, 200);
});

apiRoutes.get("/squads/:id/leaderboard", async (c) => {
  const squadId = c.req.param("id");
  const db = createDb(c.env.DB);
  const userId = c.get("userId");

  // Membership check.
  const membership = await db
    .select({ role: squadMembers.role })
    .from(squadMembers)
    .where(and(eq(squadMembers.squadId, squadId), eq(squadMembers.userId, userId)))
    .limit(1);
  if (membership.length === 0) {
    return c.json({ error: "not_a_squad_member" }, 403);
  }

  const rows = await db
    .select({
      userId: workoutSessions.userId,
      totalVolumeKg: sql<number>`COALESCE(SUM(${workoutSessions.totalVolumeKg}), 0)`,
      sessionCount: sql<number>`COUNT(${workoutSessions.id})`,
      lastSessionAt: sql<number>`MAX(${workoutSessions.createdAt})`,
    })
    .from(workoutSessions)
    .innerJoin(users, eq(users.id, workoutSessions.userId))
    .where(and(eq(workoutSessions.squadId, squadId), eq(users.privacyStealthMode, false)))
    .groupBy(workoutSessions.userId)
    .orderBy(desc(sql`SUM(${workoutSessions.totalVolumeKg})`))
    .limit(50);

  // Enrich with display names.
  const userIds = rows.map((r) => r.userId);
  const userRows =
    userIds.length > 0
      ? await db
          .select({ id: users.id, displayName: users.displayName, avatarUrl: users.avatarUrl })
          .from(users)
          .where(sql`${users.id} IN (${sql.join(userIds.map((id) => sql`${id}`), sql`, `)})`)
      : [];
  const userMap = new Map(userRows.map((u) => [u.id, u]));

  const leaderboard = rows.map((r, index) => ({
    rank: index + 1,
    userId: r.userId,
    displayName: userMap.get(r.userId)?.displayName ?? r.userId,
    avatarUrl: userMap.get(r.userId)?.avatarUrl ?? null,
    totalVolumeKg: Number(r.totalVolumeKg ?? 0),
    sessionCount: Number(r.sessionCount ?? 0),
    lastSessionAt: r.lastSessionAt ?? null,
  }));

  return c.json({ squadId, leaderboard });
});

apiRoutes.get("/squads/:squadId/gamification", async (c) => {
  const squadId = c.req.param("squadId");
  const db = createDb(c.env.DB);
  const userId = c.get("userId");
  const now = Date.now();

  const membership = await db
    .select({ role: squadMembers.role })
    .from(squadMembers)
    .where(and(eq(squadMembers.squadId, squadId), eq(squadMembers.userId, userId)))
    .limit(1);
  if (membership.length === 0) {
    return c.json({ error: "not_a_squad_member" }, 403);
  }

  const weekKey = c.req.query("weekKey")?.trim() || isoWeekKey(now);
  let week: { start: number; end: number };
  try {
    week = isoWeekRange(weekKey);
  } catch {
    return c.json({ error: "invalid_week_key" }, 400);
  }

  const [challengeRows, goalRows, battleRows, memberRows] = await Promise.all([
    db
      .select()
      .from(challenges)
      .where(eq(challenges.squadId, squadId))
      .orderBy(desc(challenges.createdAt))
      .limit(50),
    db
      .select()
      .from(groupGoals)
      .where(eq(groupGoals.squadId, squadId))
      .orderBy(desc(groupGoals.createdAt))
      .limit(50),
    db
      .select()
      .from(battles)
      .where(eq(battles.squadId, squadId))
      .orderBy(desc(battles.createdAt))
      .limit(50),
    db
      .select({ id: users.id, displayName: users.displayName })
      .from(squadMembers)
      .innerJoin(users, eq(users.id, squadMembers.userId))
      .where(and(eq(squadMembers.squadId, squadId), eq(users.privacyStealthMode, false)))
      .limit(100),
  ]);

  const contestStarts = [
    week.start,
    now - 90 * 86_400_000,
    ...challengeRows.map((row) => row.startsAt),
    ...goalRows.map((row) => row.startsAt),
    ...battleRows.map((row) => row.startsAt),
  ];
  const since = Math.min(...contestStarts);
  const sessionRows: Array<{
    userId: string;
    startedAt: number;
    totalVolumeKg: number;
    setsJson: string;
  }> = [];
  let lastStartedAt = since - 1;
  let lastId = "";
  for (let page = 0; page < 200; page++) {
    const rows = await db
      .select({
        id: workoutSessions.id,
        userId: workoutSessions.userId,
        startedAt: workoutSessions.startedAt,
        totalVolumeKg: workoutSessions.totalVolumeKg,
        setsJson: workoutSessions.setsJson,
      })
      .from(workoutSessions)
      .innerJoin(users, eq(users.id, workoutSessions.userId))
      .where(
        and(
          eq(workoutSessions.squadId, squadId),
          eq(users.privacyStealthMode, false),
          gte(workoutSessions.startedAt, since),
          lte(workoutSessions.startedAt, now),
          or(
            gt(workoutSessions.startedAt, lastStartedAt),
            and(eq(workoutSessions.startedAt, lastStartedAt), gt(workoutSessions.id, lastId)),
          ),
        ),
      )
      .orderBy(asc(workoutSessions.startedAt), asc(workoutSessions.id))
      .limit(500);
    if (rows.length === 0) break;
    for (const row of rows) {
      sessionRows.push({
        userId: row.userId,
        startedAt: row.startedAt,
        totalVolumeKg: row.totalVolumeKg,
        setsJson: row.setsJson,
      });
      lastStartedAt = row.startedAt;
      lastId = row.id;
    }
    if (rows.length < 500) break;
  }

  const snapshot = buildGamificationSnapshot({
    squadId,
    now,
    weekKey,
    members: memberRows.map((row) => ({
      id: row.id,
      displayName: row.displayName || row.id,
    })),
    sessions: sessionRows.map((row) => ({
      userId: row.userId,
      startedAt: row.startedAt,
      totalVolumeKg: row.totalVolumeKg,
      setsJson: row.setsJson,
    })),
    challenges: challengeRows,
    goals: goalRows,
    battles: battleRows,
  });

  return c.json(snapshot);
});

// R2 asset URL resolver.
apiRoutes.get("/assets/resolve", async (c) => {
  const key = normalizeAssetKey(c.req.query("key") ?? "");
  if (!key) {
    return c.json({ error: "invalid_key" }, 400);
  }

  const userId = c.get("userId");
  const shared = isSharedAssetKey(key);
  const objectKey = shared ? key : toPrivateObjectKey(userId, key);
  let object = await c.env.ASSETS_BUCKET.head(objectKey);
  if (!object && !shared) {
    const legacy = await c.env.ASSETS_BUCKET.head(key);
    if (legacy?.customMetadata?.ownerId === userId) object = legacy;
  }
  if (!object) {
    return c.json({ error: "not_found" }, 404);
  }
  if (!shared && object.customMetadata?.ownerId !== userId) {
    return c.json({ error: "forbidden" }, 403);
  }

  return c.json({
    key,
    url: `/v1/assets/${key.split("/").map(encodeURIComponent).join("/")}`,
    size: object.size,
    contentType: object.httpMetadata?.contentType ?? "application/octet-stream",
  });
});
