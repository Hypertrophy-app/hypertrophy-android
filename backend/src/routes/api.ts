import { and, desc, eq, gte, inArray, lte, notInArray, sql } from "drizzle-orm";
import { Hono } from "hono";
import { z } from "zod";

import { createDb } from "../db/client";
import {
  battles,
  challenges,
  groupGoals,
  squadMembers,
  squads,
  syncOutbox,
  users,
  workoutSessions,
} from "../db/schema";
import type { Env } from "../env";
import { buildGamificationSnapshot, isoWeekKey, isoWeekRange } from "../gamification";
import { buildMilestoneCards } from "../milestones";
import type { AuthVariables } from "../middleware/auth";

type AppEnv = { Bindings: Env; Variables: AuthVariables };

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

async function ensureUser(db: ReturnType<typeof createDb>, userId: string): Promise<void> {
  const now = Date.now();
  await db
    .insert(users)
    .values({
      id: userId,
      displayName: userId,
      createdAt: now,
      updatedAt: now,
    })
    .onConflictDoNothing();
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
  for (const entry of entries) {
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
      ].filter((squadId): squadId is string => typeof squadId === "string" && squadId.length > 0),
    ),
  ];
  const membership = new Map<string, Set<string>>();
  if (requestedSquadIds.length > 0) {
    const membershipRows = await db
      .select({ squadId: squadMembers.squadId, userId: squadMembers.userId })
      .from(squadMembers)
      .where(inArray(squadMembers.squadId, requestedSquadIds));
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

  const pendingCards: { squadId: string; userId: string; body: string }[] = [];
  if (memberSquadIds.size > 0) {
    // Milestone idempotency: a retried sync reuses the outbox entry id, so an
    // id that is already persisted means the cards were already emitted.
    const priorOutboxRows = await db
      .select({ id: syncOutbox.id })
      .from(syncOutbox)
      .where(inArray(syncOutbox.id, entries.map((entry) => entry.id)));
    const alreadySyncedEntryIds = new Set(priorOutboxRows.map((row) => row.id));

    // Defensive second guard: a session that already exists (for example it
    // was written by POST /v1/workouts/sessions) must not produce cards again.
    const existingSessionIds = new Set<string>();
    if (incomingSessionIds.length > 0) {
      const existingRows = await db
        .select({ id: workoutSessions.id })
        .from(workoutSessions)
        .where(inArray(workoutSessions.id, incomingSessionIds));
      for (const row of existingRows) {
        existingSessionIds.add(row.id);
      }
    }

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
      if (alreadySyncedEntryIds.has(entryId) || existingSessionIds.has(session.id)) continue;

      const cards = buildMilestoneCards({
        displayName,
        sessionTitle: session.title,
        sets: session.sets,
        priorSetsJson,
      });
      for (const card of cards) {
        pendingCards.push({ squadId, userId: card.userId, body: card.body });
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
          id: entry.id,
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

      const squadId =
        session.squadId && memberSquadIds.has(session.squadId) ? session.squadId : null;
      const endedAt = session.endedAt ?? session.completedAt ?? session.startedAt;
      const totalVolumeKg = Math.round(
        session.sets.reduce((sum, set) => sum + set.reps * set.weightKg, 0),
      );
      statements.push(
        db
          .insert(workoutSessions)
          .values({
            id: session.id,
            userId,
            squadId,
            title: session.title,
            startedAt: session.startedAt,
            endedAt,
            durationSeconds: session.durationSeconds,
            totalVolumeKg,
            setsJson: JSON.stringify(session.sets),
            createdAt: now,
          })
          .onConflictDoUpdate({
            target: workoutSessions.id,
            set: {
              title: session.title,
              startedAt: session.startedAt,
              endedAt,
              durationSeconds: session.durationSeconds,
              totalVolumeKg,
              setsJson: JSON.stringify(session.sets),
            },
          }),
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
    }

    synced.push(entry.id);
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

  return c.json({ synced, failed, milestones, syncedAt: now });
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
    .where(eq(workoutSessions.squadId, squadId))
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
      .where(eq(squadMembers.squadId, squadId))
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
  const sessionRows = await db
    .select({
      userId: workoutSessions.userId,
      startedAt: workoutSessions.startedAt,
      totalVolumeKg: workoutSessions.totalVolumeKg,
      setsJson: workoutSessions.setsJson,
    })
    .from(workoutSessions)
    .where(
      and(
        eq(workoutSessions.squadId, squadId),
        gte(workoutSessions.startedAt, since),
        lte(workoutSessions.startedAt, now),
      ),
    )
    .limit(5_000);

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
  const key = c.req.query("key");
  if (!key || key.includes("..")) {
    return c.json({ error: "invalid_key" }, 400);
  }

  const object = await c.env.ASSETS_BUCKET.head(key);
  if (!object) {
    return c.json({ error: "not_found" }, 404);
  }
  if (object.customMetadata?.ownerId && object.customMetadata.ownerId !== c.get("userId")) {
    return c.json({ error: "forbidden" }, 403);
  }

  return c.json({
    key,
    url: `/v1/assets/${key}`,
    size: object.size,
    contentType: object.httpMetadata?.contentType ?? "application/octet-stream",
  });
});
