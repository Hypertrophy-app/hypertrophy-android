import { describe, expect, it } from "vitest";

import {
  buildGamificationSnapshot,
  isoWeekKey,
  isoWeekRange,
  longestStreakDays,
  metricValue,
  type GamificationSession,
} from "./gamification";

function session(
  userId: string,
  day: number,
  volume: number,
  reps: number,
): GamificationSession {
  return {
    userId,
    startedAt: Date.UTC(2026, 0, day, 10),
    totalVolumeKg: volume,
    setsJson: JSON.stringify([
      { exerciseId: "squat", setIndex: 0, reps, weightKg: volume / Math.max(reps, 1) },
    ]),
  };
}

describe("isoWeekKey", () => {
  it("uses the ISO year and week, not the calendar year", () => {
    expect(isoWeekKey(Date.UTC(2026, 0, 1))).toBe("2026-W01");
    expect(isoWeekKey(Date.UTC(2026, 0, 8))).toBe("2026-W02");
    expect(isoWeekKey(Date.UTC(2027, 0, 1))).toBe("2026-W53");
  });

  it("rejects non-finite timestamps", () => {
    expect(isoWeekKey(Number.NaN)).toBe("");
    expect(isoWeekKey(Number.POSITIVE_INFINITY)).toBe("");
  });
});

describe("isoWeekRange", () => {
  it("returns an inclusive Monday-to-Sunday UTC range", () => {
    const range = isoWeekRange("2026-W01");
    expect(range.start).toBe(Date.UTC(2025, 11, 29));
    expect(range.end).toBe(Date.UTC(2026, 0, 4, 23, 59, 59, 999));
  });

  it("rejects malformed keys", () => {
    expect(() => isoWeekRange("2026-W00")).toThrow();
    expect(() => isoWeekRange("not-a-week")).toThrow();
  });
});

describe("metricValue", () => {
  const sessions = [
    session("a", 5, 100, 10),
    session("a", 6, 150, 15),
    session("a", 8, 200, 20),
    session("b", 7, 80, 8),
  ];

  it("computes every supported metric from the same session rows", () => {
    expect(metricValue(sessions, "total_volume")).toBe(530);
    expect(metricValue(sessions, "sessions")).toBe(4);
    expect(metricValue(sessions, "reps")).toBe(53);
    expect(metricValue(sessions, "streak")).toBe(4);
  });

  it("counts the longest consecutive-day run", () => {
    expect(longestStreakDays(sessions.filter((row) => row.userId === "a"))).toBe(2);
    expect(longestStreakDays([])).toBe(0);
  });
});

describe("buildGamificationSnapshot", () => {
  const members = [
    { id: "a", displayName: "Atlas" },
    { id: "b", displayName: "Bolt" },
  ];
  const sessions = [
    session("a", 5, 100, 10),
    session("a", 6, 150, 15),
    session("b", 7, 80, 8),
  ];
  const now = Date.UTC(2026, 0, 10);
  const snapshot = buildGamificationSnapshot({
    squadId: "squad-1",
    now,
    weekKey: isoWeekKey(now),
    members,
    sessions,
    challenges: [
      {
        id: "challenge-1",
        squadId: "squad-1",
        title: "Volume week",
        metricType: "total_volume",
        targetValue: 300,
        startsAt: Date.UTC(2026, 0, 1),
        endsAt: Date.UTC(2026, 0, 31),
        createdAt: now,
        createdBy: "a",
      },
    ],
    goals: [
      {
        id: "goal-1",
        squadId: "squad-1",
        title: "Squad tonnage",
        metricType: "total_volume",
        targetValue: 300,
        startsAt: Date.UTC(2026, 0, 1),
        endsAt: Date.UTC(2026, 0, 31),
        createdAt: now,
        createdBy: "a",
      },
    ],
    battles: [
      {
        id: "battle-1",
        squadId: "squad-1",
        challengerId: "a",
        opponentId: "b",
        metricType: "total_volume",
        targetValue: 200,
        startsAt: Date.UTC(2026, 0, 1),
        endsAt: Date.UTC(2026, 0, 8, 23, 59, 59),
        createdAt: now,
      },
    ],
  });

  it("ranks challenge progress and exposes the leader", () => {
    const challenge = snapshot.challenges[0];
    expect(challenge?.progress).toHaveLength(2);
    expect(challenge?.leader).toMatchObject({ userId: "a", progressValue: 250 });
    expect(challenge?.progress.map((row) => row.userId)).toEqual(["a", "b"]);
  });

  it("aggregates squad goal progress and contributor count", () => {
    expect(snapshot.groupGoals[0]).toMatchObject({
      progressValue: 330,
      contributorCount: 2,
      completed: true,
    });
  });

  it("resolves completed battle outcomes deterministically", () => {
    expect(snapshot.battles[0]).toMatchObject({
      status: "completed",
      winnerId: "a",
      challengerProgress: 250,
      opponentProgress: 80,
    });
  });

  it("produces ranked weekly standings for every member", () => {
    expect(snapshot.rankings).toHaveLength(2);
    expect(snapshot.rankings[0]).toMatchObject({
      squadId: "squad-1",
      weekKey: isoWeekKey(now),
      userId: "a",
      rank: 1,
    });
    expect(snapshot.rankings[1]).toMatchObject({ userId: "b", rank: 2 });
  });
});
