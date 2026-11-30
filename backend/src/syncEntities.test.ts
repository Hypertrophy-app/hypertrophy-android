import { describe, expect, it } from "vitest";

import { isSupportedOutboxEntity } from "./syncEntities";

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
});
