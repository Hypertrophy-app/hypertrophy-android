import { describe, expect, it } from "vitest";

import { effectivePrivacy, resolvePrivacyWinner } from "./privacy";

describe("privacy resolution", () => {
  const persisted = { stealth: false, updatedAt: 1_000 };

  it("picks the newest privacy entry, not the last one received", () => {
    const winner = resolvePrivacyWinner(
      [
        { entryId: "first", updatedAt: 2_000, stealthMode: true },
        { entryId: "second", updatedAt: 1_500, stealthMode: false },
      ],
      persisted,
    );
    expect(winner?.entryId).toBe("first");
    expect(effectivePrivacy(
      [
        { entryId: "first", updatedAt: 2_000, stealthMode: true },
        { entryId: "second", updatedAt: 1_500, stealthMode: false },
      ],
      persisted,
    )).toBe(true);
  });

  it("keeps the persisted value when every entry is older", () => {
    expect(
      effectivePrivacy([{ entryId: "old", updatedAt: 900, stealthMode: false }], {
        stealth: true,
        updatedAt: 1_000,
      }),
    ).toBe(true);
  });

  it("breaks equal timestamps deterministically", () => {
    const winner = resolvePrivacyWinner(
      [
        { entryId: "b", updatedAt: 2_000, stealthMode: false },
        { entryId: "a", updatedAt: 2_000, stealthMode: true },
      ],
      persisted,
    );
    expect(winner?.entryId).toBe("a");
  });
});
