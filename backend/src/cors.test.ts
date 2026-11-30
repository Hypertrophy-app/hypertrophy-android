import { describe, expect, it } from "vitest";

import { isAllowedOrigin } from "./cors";

describe("CORS origin policy", () => {
  const env = {
    CORS_ALLOWED_ORIGINS: "https://app.example.com, https://admin.example.com",
    CLERK_AUTHORIZED_PARTIES: "https://hypertrophy-api.watchllm.workers.dev",
  };
  const requestOrigin = "https://hypertrophy-api.watchllm.workers.dev";

  it("allows configured and same-origin callers", () => {
    expect(isAllowedOrigin("https://app.example.com", env, requestOrigin)).toBe(true);
    expect(isAllowedOrigin(requestOrigin, {}, requestOrigin)).toBe(true);
  });

  it("rejects reflected or opaque origins", () => {
    expect(isAllowedOrigin("https://attacker.example.com", env, requestOrigin)).toBe(false);
    expect(isAllowedOrigin("null", env, requestOrigin)).toBe(false);
    expect(isAllowedOrigin(undefined, env, requestOrigin)).toBe(false);
  });
});
