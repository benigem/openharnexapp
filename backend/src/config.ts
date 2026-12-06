import crypto from 'node:crypto';

export interface AppConfig {
  port: number;
  nodeEnv: string;
  databaseUrl: string;
  jwtSecret: string;
  refreshSecret: string;
  encryptionMasterKey: string;
  rateLimitWindowMs: number;
  rateLimitMaxRequests: number;
  corsOrigin: string;
  accessTokenTtlSeconds: number;
  refreshTokenTtlDays: number;
}

export function loadConfig(env: NodeJS.ProcessEnv = process.env): AppConfig {
  const nodeEnv = env.NODE_ENV ?? 'development';
  const isProd = nodeEnv === 'production';

  const jwtSecret = env.JWT_SECRET ?? (isProd ? '' : crypto.randomBytes(32).toString('hex'));
  const refreshSecret = env.REFRESH_SECRET ?? (isProd ? '' : crypto.randomBytes(32).toString('hex'));
  const encryptionMasterKey =
    env.ENCRYPTION_MASTER_KEY ?? (isProd ? '' : crypto.randomBytes(32).toString('hex'));

  if (isProd) {
    if (!env.DATABASE_URL) {
      throw new Error('DATABASE_URL is required in production');
    }
    if (jwtSecret.length < 32 || refreshSecret.length < 32) {
      throw new Error('JWT_SECRET and REFRESH_SECRET must be at least 32 characters in production');
    }
    if (!encryptionMasterKey || encryptionMasterKey.length < 32) {
      throw new Error('ENCRYPTION_MASTER_KEY must be at least 32 characters in production');
    }
  }

  return {
    port: Number(env.PORT ?? 8080),
    nodeEnv,
    databaseUrl: env.DATABASE_URL ?? '',
    jwtSecret,
    refreshSecret,
    encryptionMasterKey,
    rateLimitWindowMs: Number(env.RATE_LIMIT_WINDOW_MS ?? 60_000),
    rateLimitMaxRequests: Number(env.RATE_LIMIT_MAX_REQUESTS ?? 120),
    corsOrigin: env.CORS_ORIGIN ?? '*',
    accessTokenTtlSeconds: Number(env.ACCESS_TOKEN_TTL_SECONDS ?? 900),
    refreshTokenTtlDays: Number(env.REFRESH_TOKEN_TTL_DAYS ?? 30),
  };
}
