import { describe, expect, it } from "vitest";

import {
  isPrivateObjectKey,
  isSharedAssetKey,
  normalizeAssetKey,
  toPrivateObjectKey,
} from "./assetKeys";

describe("asset keys", () => {
  it("namespaces private assets by owner", () => {
    const objectKey = toPrivateObjectKey("user-1", "progress/front.png");
    expect(objectKey).toBe("user-1/progress/front.png");
    expect(isPrivateObjectKey("user-1", objectKey)).toBe(true);
    expect(isPrivateObjectKey("user-2", objectKey)).toBe(false);
  });

  it("keeps shared models public and immutable", () => {
    expect(isSharedAssetKey("models/ex_back_squat.glb")).toBe(true);
    expect(isSharedAssetKey("user-1/models/ex_back_squat.glb")).toBe(false);
  });

  it("rejects traversal and non-portable paths", () => {
    expect(normalizeAssetKey("../secret.png")).toBeNull();
    expect(normalizeAssetKey("a\\secret.png")).toBeNull();
    expect(normalizeAssetKey("/secret.png")).toBe("secret.png");
    expect(normalizeAssetKey("a//b.png")).toBe("a/b.png");
  });
});
