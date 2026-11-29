import { parseSetsJson } from "./milestones";

export type GamificationMetric = "total_volume" | "sessions" | "streak" | "reps";

export interface GamificationSession {
  userId: string;
  startedAt: number;
  totalVolumeKg: number;
  setsJson: string | null;
}

export interface GamificationMember {
  id: string;
  displayName: string;
}

export interface GamificationChallengeInput {
  id: string;
  squadId: string;
  title: string;
  metricType: GamificationMetric;
  targetValue: number;
  startsAt: number;
  endsAt: number;
  createdAt: number;
  createdBy: string;
}

export interface GamificationGoalInput {
  id: string;
  squadId: string;
  title: string;
  metricType: GamificationMetric;
  targetValue: number;
  startsAt: number;
  endsAt: number;
  createdAt: number;
  createdBy: string;
}

export interface GamificationBattleInput {
  id: string;
  squadId: string;
  challengerId: string;
  opponentId: string;
  metricType: GamificationMetric;
  targetValue: number;
  startsAt: number;
  endsAt: number;
  createdAt: number;
}

export interface GamificationProgress {
  userId: string;
  displayName: string;
  progressValue: number;
}

export interface ChallengeSnapshot extends GamificationChallengeInput {
  progress: GamificationProgress[];
  leader: GamificationProgress | null;
}

export interface GroupGoalSnapshot extends GamificationGoalInput {
  progressValue: number;
  contributorCount: number;
  completed: boolean;
}

export interface BattleSnapshot extends GamificationBattleInput {
  status: "scheduled" | "active" | "completed";
  winnerId: string | null;
  challengerProgress: number;
  opponentProgress: number;
}

export interface WeeklyRankingSnapshot {
  squadId: string;
  weekKey: string;
  userId: string;
  displayName: string;
  volumeKg: number;
  sessions: number;
  rank: number;
}

export interface GamificationSnapshot {
  generatedAt: number;
  challenges: ChallengeSnapshot[];
  groupGoals: GroupGoalSnapshot[];
  battles: BattleSnapshot[];
  rankings: WeeklyRankingSnapshot[];
}

const DAY_MS = 86_400_000;

function utcMidnight(timestamp: number): Date {
  const source = new Date(timestamp);
  return new Date(Date.UTC(source.getUTCFullYear(), source.getUTCMonth(), source.getUTCDate()));
}

/** Thursday is always inside the ISO week, so it resolves year boundaries safely. */
function isoWeekThursday(timestamp: number): Date {
  const date = utcMidnight(timestamp);
  const isoDay = date.getUTCDay() || 7;
  date.setUTCDate(date.getUTCDate() + 4 - isoDay);
  return date;
}

/** UTC ISO week key such as `2026-W49`, shared by the client and the API. */
export function isoWeekKey(timestamp: number): string {
  if (!Number.isFinite(timestamp)) return "";
  const thursday = isoWeekThursday(timestamp);
  const isoYear = thursday.getUTCFullYear();
  const firstThursday = isoWeekThursday(Date.UTC(isoYear, 0, 4));
  const week = 1 + Math.round((thursday.getTime() - firstThursday.getTime()) / (7 * DAY_MS));
  return `${isoYear}-W${String(week).padStart(2, "0")}`;
}

/** Inclusive UTC millisecond range for an ISO week key. */
export function isoWeekRange(weekKey: string): { start: number; end: number } {
  const match = /^(\d{4})-W(\d{2})$/.exec(weekKey);
  if (!match || match[1] === undefined || match[2] === undefined) {
    throw new Error(`invalid ISO week key: ${weekKey}`);
  }
  const year = Number(match[1]);
  const week = Number(match[2]);
  if (!Number.isInteger(year) || !Number.isInteger(week) || week < 1 || week > 53) {
    throw new Error(`invalid ISO week key: ${weekKey}`);
  }
  const jan4 = new Date(Date.UTC(year, 0, 4));
  const jan4IsoDay = jan4.getUTCDay() || 7;
  const weekOneMonday = jan4.getTime() - (jan4IsoDay - 1) * DAY_MS;
  const start = weekOneMonday + (week - 1) * 7 * DAY_MS;
  return { start, end: start + 7 * DAY_MS - 1 };
}

function uniqueDays(sessions: GamificationSession[]): number[] {
  const days = new Set<number>();
  for (const session of sessions) {
    if (!Number.isFinite(session.startedAt)) continue;
    days.add(Math.floor(session.startedAt / DAY_MS));
  }
  return [...days].sort((a, b) => a - b);
}

/** Longest run of consecutive training days inside the supplied window. */
export function longestStreakDays(sessions: GamificationSession[]): number {
  const days = uniqueDays(sessions);
  if (days.length === 0) return 0;
  let best = 1;
  let current = 1;
  for (let index = 1; index < days.length; index++) {
    const previous = days[index - 1];
    const day = days[index];
    if (previous === undefined || day === undefined) continue;
    current = day === previous + 1 ? current + 1 : 1;
    best = Math.max(best, current);
  }
  return best;
}

function finiteVolume(session: GamificationSession): number {
  return Number.isFinite(session.totalVolumeKg) ? session.totalVolumeKg : 0;
}

function totalReps(sessions: GamificationSession[]): number {
  let reps = 0;
  for (const session of sessions) {
    for (const set of parseSetsJson(session.setsJson)) {
      if (Number.isFinite(set.reps)) reps += set.reps;
    }
  }
  return reps;
}

/** The single metric definition used by challenges, goals, battles, and rankings. */
export function metricValue(
  sessions: GamificationSession[],
  metric: GamificationMetric,
): number {
  const usable = sessions.filter((session) => Number.isFinite(session.startedAt));
  switch (metric) {
    case "total_volume":
      return usable.reduce((sum, session) => sum + finiteVolume(session), 0);
    case "sessions":
      return usable.length;
    case "streak":
      return longestStreakDays(usable);
    case "reps":
      return totalReps(usable);
  }
}

function inWindow(
  sessions: GamificationSession[],
  startsAt: number,
  endsAt: number,
): GamificationSession[] {
  return sessions.filter(
    (session) => session.startedAt >= startsAt && session.startedAt <= endsAt,
  );
}

function labelFor(member: GamificationMember): string {
  return member.displayName.trim() || member.id;
}

/** Pure snapshot builder so progress and standings are testable without D1. */
export function buildGamificationSnapshot(input: {
  squadId: string;
  now: number;
  weekKey: string;
  members: GamificationMember[];
  sessions: GamificationSession[];
  challenges: GamificationChallengeInput[];
  goals: GamificationGoalInput[];
  battles: GamificationBattleInput[];
}): GamificationSnapshot {
  const week = isoWeekRange(input.weekKey);
  const memberIds = new Set(input.members.map((member) => member.id));
  const sessions = input.sessions.filter((session) => memberIds.has(session.userId));

  const challenges = input.challenges.map((challenge) => {
    const scoped = inWindow(sessions, challenge.startsAt, challenge.endsAt);
    const progress = input.members
      .map((member) => ({
        userId: member.id,
        displayName: labelFor(member),
        progressValue: metricValue(
          scoped.filter((session) => session.userId === member.id),
          challenge.metricType,
        ),
      }))
      .sort(
        (a, b) =>
          b.progressValue - a.progressValue || a.userId.localeCompare(b.userId),
      );
    return { ...challenge, progress, leader: progress[0] ?? null };
  });

  const groupGoals = input.goals.map((goal) => {
    const scoped = inWindow(sessions, goal.startsAt, goal.endsAt);
    const contributors = new Set(
      scoped.filter((session) => session.userId.length > 0).map((session) => session.userId),
    );
    const progressValue = metricValue(scoped, goal.metricType);
    return {
      ...goal,
      progressValue,
      contributorCount: contributors.size,
      completed: progressValue >= goal.targetValue,
    };
  });

  const battles = input.battles.map((battle) => {
    const scoped = inWindow(sessions, battle.startsAt, battle.endsAt);
    const challengerProgress = metricValue(
      scoped.filter((session) => session.userId === battle.challengerId),
      battle.metricType,
    );
    const opponentProgress = metricValue(
      scoped.filter((session) => session.userId === battle.opponentId),
      battle.metricType,
    );
    const status: BattleSnapshot["status"] =
      input.now < battle.startsAt
        ? "scheduled"
        : input.now < battle.endsAt
          ? "active"
          : "completed";
    const winnerId =
      status === "completed" && challengerProgress !== opponentProgress
        ? challengerProgress > opponentProgress
          ? battle.challengerId
          : battle.opponentId
        : null;
    return {
      ...battle,
      status,
      winnerId,
      challengerProgress,
      opponentProgress,
    };
  });

  const rankings = input.members
    .map((member) => {
      const scoped = sessions.filter(
        (session) =>
          session.userId === member.id &&
          session.startedAt >= week.start &&
          session.startedAt <= week.end,
      );
      return {
        squadId: input.squadId,
        weekKey: input.weekKey,
        userId: member.id,
        displayName: labelFor(member),
        volumeKg: metricValue(scoped, "total_volume"),
        sessions: scoped.length,
      };
    })
    .sort(
      (a, b) =>
        b.volumeKg - a.volumeKg ||
        b.sessions - a.sessions ||
        a.userId.localeCompare(b.userId),
    )
    .map((row, index) => ({ ...row, rank: index + 1 }));

  return {
    generatedAt: input.now,
    challenges,
    groupGoals,
    battles,
    rankings,
  };
}
