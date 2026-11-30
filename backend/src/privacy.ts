export interface PrivacyState {
  stealth: boolean;
  updatedAt: number;
}

export interface PrivacyEntry {
  entryId: string;
  updatedAt: number;
  stealthMode: boolean;
}

/** Resolves one newest-wins privacy entry for a batch of outbox mutations. */
export function resolvePrivacyWinner(
  entries: PrivacyEntry[],
  persisted: PrivacyState,
): PrivacyEntry | null {
  const ordered = [...entries].sort(
    (a, b) => b.updatedAt - a.updatedAt || a.entryId.localeCompare(b.entryId),
  );
  return ordered.find((entry) => entry.updatedAt > persisted.updatedAt) ?? null;
}

export function effectivePrivacy(entries: PrivacyEntry[], persisted: PrivacyState): boolean {
  return resolvePrivacyWinner(entries, persisted)?.stealthMode ?? persisted.stealth;
}
