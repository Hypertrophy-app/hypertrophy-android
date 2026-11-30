import { createDb } from "./client";
import { users } from "./schema";

/**
 * Every authenticated write path shares this guard. D1 enforces foreign keys,
 * so a first workout or first squad must create the user row before any child
 * row is written.
 */
export async function ensureUser(
  db: ReturnType<typeof createDb>,
  userId: string,
  now: number = Date.now(),
): Promise<void> {
  await db
    .insert(users)
    .values({
      id: userId,
      displayName: userId,
      createdAt: now,
      // A brand-new account must accept its first client-authored privacy
      // toggle. Starting at zero keeps the first newer-wins comparison valid.
      updatedAt: 0,
    })
    .onConflictDoNothing();
}
