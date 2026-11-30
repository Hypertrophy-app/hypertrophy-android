import {
  index,
  integer,
  primaryKey,
  real,
  sqliteTable,
  text,
} from "drizzle-orm/sqlite-core";

export const users = sqliteTable(
  "users",
  {
    id: text("id").primaryKey(),
    username: text("username"),
    displayName: text("display_name").notNull(),
    avatarUrl: text("avatar_url"),
    streakCount: integer("streak_count").notNull().default(0),
    lastWorkoutDate: integer("last_workout_date"),
    privacyStealthMode: integer("privacy_stealth_mode", { mode: "boolean" }).notNull().default(false),
    dashboardLayoutJson: text("dashboard_layout_json"),
    createdAt: integer("created_at").notNull(),
    updatedAt: integer("updated_at").notNull(),
  },
  (table) => [
    index("users_created_at_idx").on(table.createdAt),
    index("users_username_idx").on(table.username),
  ],
);

export const exercises = sqliteTable(
  "exercises",
  {
    id: text("id").primaryKey(),
    name: text("name").notNull(),
    primaryMuscle: text("primary_muscle").notNull(),
    secondaryMusclesJson: text("secondary_muscles_json"),
    equipment: text("equipment").notNull(),
    difficulty: text("difficulty", { enum: ["beginner", "intermediate", "advanced"] })
      .notNull()
      .default("intermediate"),
    instructionsJson: text("instructions_json"),
    glbAssetKey: text("glb_asset_key"),
    kinematicProfileType: text("kinematic_profile_type", {
      enum: ["SQUAT", "HINGE", "HORIZONTAL_PUSH", "VERTICAL_PUSH", "PULL", "ISOLATION"],
    }).notNull(),
    createdAt: integer("created_at").notNull(),
  },
  (table) => [
    index("exercises_primary_muscle_idx").on(table.primaryMuscle),
    index("exercises_kinematic_idx").on(table.kinematicProfileType),
  ],
);

export const workoutTemplates = sqliteTable(
  "workout_templates",
  {
    id: text("id").primaryKey(),
    userId: text("user_id")
      .notNull()
      .references(() => users.id),
    title: text("title").notNull(),
    exercisesJson: text("exercises_json").notNull(),
    isPublic: integer("is_public", { mode: "boolean" }).notNull().default(false),
    createdAt: integer("created_at").notNull(),
    updatedAt: integer("updated_at").notNull(),
  },
  (table) => [
    index("workout_templates_user_updated_idx").on(table.userId, table.updatedAt),
    index("workout_templates_public_updated_idx").on(table.isPublic, table.updatedAt),
  ],
);

export const workoutSessions = sqliteTable(
  "workout_sessions",
  {
    id: text("id").primaryKey(),
    userId: text("user_id")
      .notNull()
      .references(() => users.id),
    squadId: text("squad_id"),
    title: text("title").notNull(),
    startedAt: integer("started_at").notNull(),
    endedAt: integer("ended_at").notNull(),
    durationSeconds: integer("duration_seconds").notNull().default(0),
    totalVolumeKg: integer("total_volume_kg").notNull().default(0),
    avgFormScore: integer("avg_form_score"),
    aiRecapText: text("ai_recap_text"),
    setsJson: text("sets_json").notNull(),
    createdAt: integer("created_at").notNull(),
  },
  (table) => [
    index("workout_sessions_user_created_idx").on(table.userId, table.createdAt),
    index("workout_sessions_squad_created_idx").on(table.squadId, table.createdAt),
    index("workout_sessions_created_at_idx").on(table.createdAt),
  ],
);

export const personalRecords = sqliteTable(
  "personal_records",
  {
    id: text("id").primaryKey(),
    userId: text("user_id")
      .notNull()
      .references(() => users.id),
    exerciseId: text("exercise_id")
      .notNull()
      .references(() => exercises.id),
    maxWeightKg: integer("max_weight_kg").notNull().default(0),
    maxReps: integer("max_reps").notNull().default(0),
    estimated1rm: integer("estimated_1rm").notNull().default(0),
    achievedAt: integer("achieved_at").notNull(),
  },
  (table) => [
    index("personal_records_user_exercise_idx").on(table.userId, table.exerciseId),
    index("personal_records_achieved_idx").on(table.achievedAt),
  ],
);

export const squads = sqliteTable(
  "squads",
  {
    id: text("id").primaryKey(),
    name: text("name").notNull(),
    inviteCode: text("invite_code").notNull().unique(),
    ownerId: text("owner_id")
      .notNull()
      .references(() => users.id),
    createdAt: integer("created_at").notNull(),
  },
  (table) => [
    index("squads_owner_created_idx").on(table.ownerId, table.createdAt),
    index("squads_created_at_idx").on(table.createdAt),
  ],
);

export const squadMembers = sqliteTable(
  "squad_members",
  {
    squadId: text("squad_id")
      .notNull()
      .references(() => squads.id),
    userId: text("user_id")
      .notNull()
      .references(() => users.id),
    role: text("role", { enum: ["owner", "coach", "athlete"] })
      .notNull()
      .default("athlete"),
    joinedAt: integer("joined_at").notNull(),
  },
  (table) => [
    primaryKey({ columns: [table.squadId, table.userId] }),
    index("squad_members_squad_joined_idx").on(table.squadId, table.joinedAt),
    index("squad_members_user_joined_idx").on(table.userId, table.joinedAt),
  ],
);

export const squadActivities = sqliteTable(
  "squad_activities",
  {
    id: text("id").primaryKey(),
    squadId: text("squad_id")
      .notNull()
      .references(() => squads.id),
    userId: text("user_id")
      .notNull()
      .references(() => users.id),
    type: text("type").notNull(),
    title: text("title").notNull(),
    body: text("body").notNull(),
    payloadJson: text("payload_json").notNull().default("{}"),
    createdAt: integer("created_at").notNull(),
  },
  (table) => [
    index("squad_activities_squad_created_idx").on(table.squadId, table.createdAt),
    index("squad_activities_user_created_idx").on(table.userId, table.createdAt),
    index("squad_activities_squad_user_created_idx").on(table.squadId, table.userId, table.createdAt),
  ],
);

export const workoutInvitations = sqliteTable(
  "workout_invitations",
  {
    id: text("id").primaryKey(),
    squadId: text("squad_id")
      .notNull()
      .references(() => squads.id),
    fromUserId: text("from_user_id")
      .notNull()
      .references(() => users.id),
    toUserId: text("to_user_id")
      .notNull()
      .references(() => users.id),
    title: text("title").notNull(),
    note: text("note"),
    exercisesJson: text("exercises_json").notNull(),
    status: text("status", { enum: ["pending", "accepted", "declined"] })
      .notNull()
      .default("pending"),
    createdAt: integer("created_at").notNull(),
    expiresAt: integer("expires_at").notNull(),
    respondedAt: integer("responded_at"),
  },
  (table) => [
    index("workout_invitations_squad_created_idx").on(table.squadId, table.createdAt),
    index("workout_invitations_squad_status_created_idx").on(table.squadId, table.status, table.createdAt),
    index("workout_invitations_from_created_idx").on(table.fromUserId, table.createdAt),
    index("workout_invitations_to_created_idx").on(table.toUserId, table.createdAt),
  ],
);

export const challenges = sqliteTable(
  "challenges",
  {
    id: text("id").primaryKey(),
    squadId: text("squad_id")
      .notNull()
      .references(() => squads.id),
    title: text("title").notNull(),
    metricType: text("metric_type", {
      enum: ["total_volume", "sessions", "streak", "reps"],
    }).notNull(),
    targetValue: integer("target_value").notNull(),
    startsAt: integer("starts_at").notNull(),
    endsAt: integer("ends_at").notNull(),
    createdAt: integer("created_at").notNull(),
    createdBy: text("created_by").notNull().default(""),
  },
  (table) => [
    index("challenges_squad_ends_idx").on(table.squadId, table.endsAt),
    index("challenges_squad_created_idx").on(table.squadId, table.createdAt),
    index("challenges_created_by_created_idx").on(table.createdBy, table.createdAt),
  ],
);

export const groupGoals = sqliteTable(
  "group_goals",
  {
    id: text("id").primaryKey(),
    squadId: text("squad_id")
      .notNull()
      .references(() => squads.id),
    title: text("title").notNull(),
    metricType: text("metric_type", {
      enum: ["total_volume", "sessions", "streak", "reps"],
    }).notNull(),
    targetValue: integer("target_value").notNull(),
    startsAt: integer("starts_at").notNull(),
    endsAt: integer("ends_at").notNull(),
    createdAt: integer("created_at").notNull(),
    createdBy: text("created_by").notNull().default(""),
  },
  (table) => [
    index("group_goals_squad_ends_idx").on(table.squadId, table.endsAt),
    index("group_goals_squad_created_idx").on(table.squadId, table.createdAt),
    index("group_goals_created_by_created_idx").on(table.createdBy, table.createdAt),
  ],
);

export const battles = sqliteTable(
  "battles",
  {
    id: text("id").primaryKey(),
    squadId: text("squad_id")
      .notNull()
      .references(() => squads.id),
    challengerId: text("challenger_id")
      .notNull()
      .references(() => users.id),
    opponentId: text("opponent_id")
      .notNull()
      .references(() => users.id),
    metricType: text("metric_type", {
      enum: ["total_volume", "sessions", "streak", "reps"],
    }).notNull(),
    targetValue: integer("target_value").notNull(),
    startsAt: integer("starts_at").notNull(),
    endsAt: integer("ends_at").notNull(),
    createdAt: integer("created_at").notNull(),
  },
  (table) => [
    index("battles_squad_ends_idx").on(table.squadId, table.endsAt),
    index("battles_squad_created_idx").on(table.squadId, table.createdAt),
    index("battles_challenger_created_idx").on(table.challengerId, table.createdAt),
    index("battles_opponent_created_idx").on(table.opponentId, table.createdAt),
  ],
);

export const userBadges = sqliteTable(
  "user_badges",
  {
    userId: text("user_id")
      .notNull()
      .references(() => users.id),
    badgeCode: text("badge_code").notNull(),
    unlockedAt: integer("unlocked_at").notNull(),
  },
  (table) => [
    primaryKey({ columns: [table.userId, table.badgeCode] }),
    index("user_badges_unlocked_idx").on(table.unlockedAt),
  ],
);

export const challengeProgress = sqliteTable(
  "challenge_progress",
  {
    challengeId: text("challenge_id").notNull(),
    userId: text("user_id")
      .notNull()
      .references(() => users.id),
    squadId: text("squad_id").notNull(),
    displayName: text("display_name").notNull().default(""),
    progressValue: real("progress_value").notNull().default(0),
    updatedAt: integer("updated_at").notNull(),
    createdAt: integer("created_at").notNull(),
  },
  (table) => [
    primaryKey({ columns: [table.challengeId, table.userId] }),
    index("challenge_progress_squad_created_idx").on(table.squadId, table.createdAt),
    index("challenge_progress_challenge_idx").on(table.challengeId),
    index("challenge_progress_user_updated_idx").on(table.userId, table.updatedAt),
  ],
);

export const healthSummaries = sqliteTable(
  "health_summaries",
  {
    userId: text("user_id")
      .notNull()
      .references(() => users.id),
    dayEpoch: integer("day_epoch").notNull(),
    steps: integer("steps").notNull().default(0),
    distanceMeters: real("distance_meters").notNull().default(0),
    activeCalories: real("active_calories").notNull().default(0),
    workoutMinutes: integer("workout_minutes").notNull().default(0),
    updatedAt: integer("updated_at").notNull(),
  },
  (table) => [
    primaryKey({ columns: [table.userId, table.dayEpoch] }),
    index("health_summaries_user_updated_idx").on(table.userId, table.updatedAt),
    index("health_summaries_day_epoch_idx").on(table.dayEpoch),
  ],
);

export const syncOutbox = sqliteTable(
  "sync_outbox",
  {
    id: text("id").primaryKey(),
    userId: text("user_id").notNull(),
    entityType: text("entity_type").notNull(),
    entityId: text("entity_id").notNull(),
    operation: text("operation", { enum: ["create", "update", "delete"] }).notNull(),
    payloadJson: text("payload_json").notNull(),
    attempts: integer("attempts").notNull().default(0),
    createdAt: integer("created_at").notNull(),
    syncedAt: integer("synced_at"),
  },
  (table) => [
    index("sync_outbox_user_created_idx").on(table.userId, table.createdAt),
    index("sync_outbox_synced_created_idx").on(table.syncedAt, table.createdAt),
  ],
);

export type UserRow = typeof users.$inferSelect;
export type ExerciseRow = typeof exercises.$inferSelect;
export type WorkoutSessionRow = typeof workoutSessions.$inferSelect;
export type WorkoutSessionInsert = typeof workoutSessions.$inferInsert;
export type SquadRow = typeof squads.$inferSelect;
