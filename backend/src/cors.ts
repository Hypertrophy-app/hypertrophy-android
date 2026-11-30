export interface CorsEnv {
  CORS_ALLOWED_ORIGINS?: string;
  CLERK_AUTHORIZED_PARTIES?: string;
}

function configuredOrigins(env: CorsEnv): string[] {
  return [env.CORS_ALLOWED_ORIGINS, env.CLERK_AUTHORIZED_PARTIES]
    .flatMap((value) => (value ?? "").split(","))
    .map((origin) => origin.trim())
    .filter((origin) => origin.length > 0);
}

/** Web origins are explicit; native clients send no Origin and need no CORS grant. */
export function isAllowedOrigin(
  origin: string | undefined,
  env: CorsEnv,
  requestOrigin: string,
): boolean {
  if (!origin || origin === "null") return false;
  if (origin === requestOrigin) return true;
  return configuredOrigins(env).includes(origin);
}
