export const TYPED_OUTBOX_ENTITIES = new Set([
  "workout_session",
  "challenge",
  "group_goal",
  "battle",
  "privacy_settings",
  "workout_invitation",
  "invitation_response",
  "challenge_progress",
  "health_summary",
]);

/** Planner rows are durable outbox backups until a normalized table exists. */
export const OPAQUE_OUTBOX_ENTITIES = new Set(["workout_template", "scheduled_workout"]);

export function isSupportedOutboxEntity(entityType: string): boolean {
  return TYPED_OUTBOX_ENTITIES.has(entityType) || OPAQUE_OUTBOX_ENTITIES.has(entityType);
}

/**
 * The sync_outbox primary key is global. Prefixing client ids with the
 * authenticated user keeps one account from suppressing another account's
 * outbox entry or milestone emission.
 */
export function storedOutboxId(userId: string, entryId: string): string {
  return `${userId}:${entryId}`;
}
