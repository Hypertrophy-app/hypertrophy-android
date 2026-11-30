/** Shared exercise models are public, immutable catalog assets. */
export const SHARED_ASSET_PREFIX = "models/";

export function isSharedAssetKey(key: string): boolean {
  return key.startsWith(SHARED_ASSET_PREFIX);
}

/** Reject traversal, absolute paths, and Windows separators before key use. */
export function normalizeAssetKey(key: string): string | null {
  if (!key || key.includes("..") || key.includes("\\") || key.includes("\0")) return null;
  const normalized = key.replace(/\/{2,}/g, "/").replace(/^\/+/, "");
  return normalized || null;
}

/** Private uploads live below the authenticated user, never in a global namespace. */
export function toPrivateObjectKey(userId: string, key: string): string {
  return `${userId}/${key}`;
}

export function isPrivateObjectKey(userId: string, objectKey: string): boolean {
  return objectKey.startsWith(`${userId}/`);
}
