import { describe, expect, it } from "vitest";

import {
  activityId,
  buildActivityDraft,
  buildHostSessionActivity,
  canBroadcastLiveSet,
  formatInvitationActivity,
  formatWorkoutActivity,
  isOpenInvitation,
  normalizeInvitationStatus,
  opaqueActivityKey,
  visiblePresence,
} from "./social";

describe("social helpers", () => {
  it("builds stable activity ids", () => {
    expect(activityId("workout_session", "session-1")).toBe("workout_session:session-1");
  });

  it("derives opaque keys that hide session ids", () => {
    const key = opaqueActivityKey("user-1", 42, "Back Squat", 5, 1000);
    expect(key).toMatch(/^[0-9a-f]{16}$/);
    expect(opaqueActivityKey("user-1", "session-1")).not.toContain("session-1");
    expect(opaqueActivityKey("user-1", 42, "Back Squat", 5, 1000)).toBe(key);
    expect(opaqueActivityKey("user-1", 43, "Back Squat", 5, 1000)).not.toBe(key);
  });

  it("hides active presence and live sets in stealth mode", () => {
    expect(visiblePresence("WORKING_OUT", true)).toBe("IDLE");
    expect(visiblePresence("RESTING", true)).toBe("IDLE");
    expect(visiblePresence("OFFLINE", true)).toBe("OFFLINE");
    expect(visiblePresence("WORKING_OUT", false)).toBe("WORKING_OUT");
    expect(canBroadcastLiveSet(true)).toBe(false);
    expect(canBroadcastLiveSet(false)).toBe(true);
  });

  it("normalizes invitation state", () => {
    expect(normalizeInvitationStatus(undefined)).toBe("pending");
    expect(normalizeInvitationStatus("accepted")).toBe("accepted");
    expect(normalizeInvitationStatus("declined")).toBe("declined");
    expect(normalizeInvitationStatus("other")).toBe("pending");
    expect(isOpenInvitation("pending")).toBe(true);
    expect(isOpenInvitation("accepted")).toBe(false);
  });

  it("formats compact summary text only", () => {
    const body = formatWorkoutActivity({
      displayName: "Atlas",
      title: "Push Day",
      totalVolumeKg: 1234.5,
      setCount: 9,
    });
    expect(body).toContain("Atlas completed Push Day");
    expect(body).toContain("1234.5 kg");
    expect(formatInvitationActivity("Atlas", "Push Day", "accepted")).toContain("accepted");
  });

  it("caps feed payloads", () => {
    const draft = buildActivityDraft({
      entityId: "s1",
      squadId: "squad-1",
      userId: "u1",
      type: "system",
      title: "x".repeat(500),
      body: "y".repeat(900),
      createdAt: 1,
    });
    expect(draft.title.length).toBe(120);
    expect(draft.body.length).toBe(500);
    expect(draft.payloadJson).toBe("{}");
  });

  it("builds an idempotent host session activity", () => {
    const input = {
      sessionKey: "squad-1:42",
      squadId: "squad-1",
      userId: "u1",
      displayName: "Atlas",
      exerciseCount: 3,
      startedAt: 99,
    };
    const draft = buildHostSessionActivity(input);

    expect(draft.id).toBe(activityId("host_session", "squad-1:42"));
    expect(draft.id).toBe(buildHostSessionActivity(input).id);
    expect(draft.type).toBe("host_session");
    expect(draft.body).toContain("Atlas started a group session");
    expect(draft.body).toContain("3 exercises");
    expect(JSON.parse(draft.payloadJson)).toEqual({
      sessionKey: "squad-1:42",
      startedAt: 99,
    });
    expect(draft.createdAt).toBe(99);
  });
});
