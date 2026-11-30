export type SquadActivityType =
  | "workout_session"
  | "personal_record"
  | "challenge"
  | "group_goal"
  | "battle"
  | "invitation"
  | "invitation_response"
  | "host_session"
  | "system";

export type InvitationStatus = "pending" | "accepted" | "declined";

export interface ActivityDraft {
  id: string;
  squadId: string;
  userId: string;
  type: SquadActivityType;
  title: string;
  body: string;
  payloadJson: string;
  createdAt: number;
}

/** Stable ids make every activity row idempotent across retries. */
export function activityId(type: SquadActivityType, entityId: string): string {
  return `${type}:${entityId}`.slice(0, 120);
}

function fnv1a(input: string, seed: number): string {
  let hash = seed >>> 0;
  for (let index = 0; index < input.length; index++) {
    hash ^= input.charCodeAt(index);
    hash = Math.imul(hash, 0x01000193) >>> 0;
  }
  return hash.toString(16).padStart(8, "0");
}

/**
 * Turns a private entity id into a stable opaque key. Feed rows must be
 * idempotent without publishing the underlying session id, which could be
 * replayed against the sync endpoint by another squad member.
 */
export function opaqueActivityKey(...parts: Array<string | number>): string {
  const input = parts.join("|");
  return `${fnv1a(input, 0x811c9dc5)}${fnv1a(input, 0x9e3779b9)}`;
}

/** Stealth athletes are never shown as actively training or lifting. */
export function visiblePresence(status: string, stealth: boolean): string {
  if (!stealth) return status;
  return status === "WORKING_OUT" || status === "RESTING" ? "IDLE" : status;
}

/** Live set frames are compact summaries, but stealth still suppresses them. */
export function canBroadcastLiveSet(stealth: boolean): boolean {
  return !stealth;
}

export function normalizeInvitationStatus(value: string | null | undefined): InvitationStatus {
  if (value === "accepted" || value === "declined") return value;
  return "pending";
}

export function isOpenInvitation(status: string | null | undefined): boolean {
  return normalizeInvitationStatus(status) === "pending";
}

function trimmed(value: string | null | undefined, fallback: string): string {
  const result = (value ?? "").trim();
  return result || fallback;
}

function formatKg(value: number): string {
  if (!Number.isFinite(value)) return "0";
  const rounded = Math.round(value * 10) / 10;
  return Number.isInteger(rounded) ? String(rounded) : rounded.toFixed(1);
}

export function formatWorkoutActivity(input: {
  displayName: string;
  title: string;
  totalVolumeKg: number;
  setCount: number;
}): string {
  const name = trimmed(input.displayName, "An athlete");
  const title = trimmed(input.title, "a workout");
  const sets = Math.max(0, Math.floor(input.setCount));
  return `${name} completed ${title} | ${formatKg(input.totalVolumeKg)} kg across ${sets} sets`.slice(
    0,
    500,
  );
}

export function formatNamedActivity(displayName: string, verb: string, title: string): string {
  return `${trimmed(displayName, "An athlete")} ${trimmed(verb, "updated")} ${trimmed(title, "a squad item")}`.slice(
    0,
    500,
  );
}

export function formatInvitationActivity(
  displayName: string,
  title: string,
  response: InvitationStatus = "pending",
): string {
  const verb = response === "accepted" ? "accepted" : response === "declined" ? "declined" : "sent";
  return formatNamedActivity(displayName, `${verb} an invitation for`, title);
}

/**
 * Builds a feed row without exposing exercise detail, landmarks, or camera
 * data. Only compact summary text and ids are stored.
 */
export function buildActivityDraft(input: {
  entityId: string;
  squadId: string;
  userId: string;
  type: SquadActivityType;
  title: string;
  body: string;
  payload?: Record<string, unknown>;
  createdAt: number;
}): ActivityDraft {
  return {
    id: activityId(input.type, input.entityId),
    squadId: input.squadId,
    userId: input.userId,
    type: input.type,
    title: input.title.slice(0, 120),
    body: input.body.slice(0, 500),
    payloadJson: JSON.stringify(input.payload ?? {}),
    createdAt: input.createdAt,
  };
}

/** Host starts reuse their lobby key, so retries cannot duplicate a feed row. */
export function buildHostSessionActivity(input: {
  sessionKey: string;
  squadId: string;
  userId: string;
  displayName?: string | null;
  exerciseCount: number;
  startedAt: number;
}): ActivityDraft {
  const sessionKey = input.sessionKey.trim() || String(input.startedAt);
  const count = Math.max(0, Math.floor(input.exerciseCount));
  const exerciseLabel = `${count} ${count === 1 ? "exercise" : "exercises"}`;
  const draft = buildActivityDraft({
    entityId: sessionKey,
    squadId: input.squadId,
    userId: input.userId,
    type: "host_session",
    title: "Group workout",
    body: formatNamedActivity(
      input.displayName ?? input.userId,
      "started a group session",
      exerciseLabel,
    ),
    payload: { sessionKey, startedAt: input.startedAt },
    createdAt: input.startedAt,
  });
  return { ...draft, id: activityId("host_session", sessionKey) };
}
