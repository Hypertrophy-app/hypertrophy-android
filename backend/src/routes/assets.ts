import { Hono } from "hono";

import {
  isSharedAssetKey,
  normalizeAssetKey,
  toPrivateObjectKey,
} from "../assetKeys";
import type { Env } from "../env";
import type { AuthVariables } from "../middleware/auth";

type AppEnv = { Bindings: Env; Variables: AuthVariables };

export const assetRoutes = new Hono<AppEnv>();

const MAX_UPLOAD_BYTES = 25 * 1024 * 1024;
const SHARED_CACHE_CONTROL = "public, max-age=31536000, immutable";
const PRIVATE_CACHE_CONTROL = "private, max-age=31536000, immutable";

assetRoutes.put("/:key{.+}", async (c) => {
  const key = normalizeAssetKey(c.req.param("key") ?? "");
  if (!key) {
    return c.json({ error: "invalid_key" }, 400);
  }
  if (isSharedAssetKey(key)) {
    return c.json({ error: "shared_asset_immutable" }, 403);
  }

  const contentLength = Number(c.req.header("content-length") ?? "0");
  if (contentLength > MAX_UPLOAD_BYTES) {
    return c.json({ error: "asset_too_large" }, 413);
  }

  const body = await c.req.arrayBuffer();
  if (body.byteLength === 0 || body.byteLength > MAX_UPLOAD_BYTES) {
    return c.json({ error: "invalid_body" }, 400);
  }

  const userId = c.get("userId");
  const objectKey = toPrivateObjectKey(userId, key);
  const contentType = c.req.header("content-type") ?? "application/octet-stream";
  const object = await c.env.ASSETS_BUCKET.put(objectKey, body, {
    httpMetadata: {
      contentType,
      cacheControl: PRIVATE_CACHE_CONTROL,
    },
    customMetadata: {
      ownerId: userId,
    },
  });

  return c.json({ key: object?.key ?? objectKey, size: body.byteLength, contentType }, 201);
});

assetRoutes.get("/:key{.+}", async (c) => {
  const key = normalizeAssetKey(c.req.param("key") ?? "");
  if (!key) {
    return c.json({ error: "invalid_key" }, 400);
  }

  const userId = c.get("userId");
  const shared = isSharedAssetKey(key);
  const objectKey = shared ? key : toPrivateObjectKey(userId, key);
  let object = await c.env.ASSETS_BUCKET.get(objectKey);
  if (!object && !shared) {
    const legacy = await c.env.ASSETS_BUCKET.get(key);
    if (legacy?.customMetadata?.ownerId === userId) object = legacy;
  }
  if (!object) {
    return c.json({ error: "not_found" }, 404);
  }

  if (!shared && object.customMetadata?.ownerId !== userId) {
    return c.json({ error: "forbidden" }, 403);
  }

  const headers = new Headers();
  object.writeHttpMetadata(headers);
  headers.set("etag", object.httpEtag);
  if (shared) headers.set("cache-control", SHARED_CACHE_CONTROL);
  return new Response(object.body, { headers });
});

assetRoutes.delete("/:key{.+}", async (c) => {
  const key = normalizeAssetKey(c.req.param("key") ?? "");
  if (!key) {
    return c.json({ error: "invalid_key" }, 400);
  }
  if (isSharedAssetKey(key)) {
    return c.json({ error: "shared_asset_immutable" }, 403);
  }

  const userId = c.get("userId");
  const objectKey = toPrivateObjectKey(userId, key);
  let deleteKey = objectKey;
  let object = await c.env.ASSETS_BUCKET.head(objectKey);
  if (!object) {
    const legacy = await c.env.ASSETS_BUCKET.head(key);
    if (legacy?.customMetadata?.ownerId === userId) {
      object = legacy;
      deleteKey = key;
    }
  }
  if (!object) {
    return c.json({ error: "not_found" }, 404);
  }

  await c.env.ASSETS_BUCKET.delete(deleteKey);
  return c.body(null, 204);
});
