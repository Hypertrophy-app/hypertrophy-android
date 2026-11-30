import { describe, expect, it } from "vitest";

import { isSupportedOutboxEntity, storedOutboxId } from "./syncEntities";

describe("outbox entity support", () => {
  it("accepts typed and planner backup entities", () => {
    expect(isSupportedOutboxEntity("workout_session")).toBe(true);
    expect(isSupportedOutboxEntity("scheduled_workout")).toBe(true);
    expect(isSupportedOutboxEntity("workout_template")).toBe(true);
  });

  it("rejects everything else", () => {
    expect(isSupportedOutboxEntity("camera_frame")).toBe(false);
    expect(isSupportedOutboxEntity("unknown")).toBe(false);
  });

  it("namespaces stored outbox ids by owner", () => {
    expect(storedOutboxId("alice", "entry-1")).toBe("alice:entry-1");
    expect(storedOutboxId("bob", "entry-1")).not.toBe(storedOutboxId("alice", "entry-1"));
  });
});
