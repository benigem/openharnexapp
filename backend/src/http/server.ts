import http from 'node:http';
import { URL } from 'node:url';
import type { AppConfig } from '../config.ts';
import {
  decryptSecret,
  encryptSecret,
  generateRefreshToken,
  hashPassword,
  hashToken,
  redactSecrets,
  signJwt,
  verifyJwt,
  verifyPassword,
} from '../crypto/vault.ts';
import type { DatabaseRepository } from '../db/repository.ts';
import { getProviderAdapter, type ChatTurnMessage } from '../providers/adapters.ts';
import type {
  MessageAttachment,
  ProviderRecord,
  ProviderType,
  PublicProviderDto,
  ThemeMode,
} from '../types.ts';
import { SlidingWindowRateLimiter } from './rateLimit.ts';

class HttpError extends Error {
  readonly status: number;
  constructor(status: number, message: string) {
    super(message);
    this.status = status;
  }
}

function toPublicProvider(p: ProviderRecord): PublicProviderDto {
  return {
    id: p.id,
    name: p.name,
    displayName: p.displayName,
    providerType: p.providerType,
    baseUrl: p.baseUrl,
    apiKeyHint: p.apiKeyHint,
    customHeaders: p.customHeaders,
    defaultParams: p.defaultParams,
    isEnabled: p.isEnabled,
    lastStatus: p.lastStatus,
    lastError: p.lastError,
    lastTestedAt: p.lastTestedAt,
    createdAt: p.createdAt,
    updatedAt: p.updatedAt,
  };
}

function getClientIp(req: http.IncomingMessage): string {
  const fwd = req.headers['x-forwarded-for'];
  if (typeof fwd === 'string' && fwd.trim()) {
    return fwd.split(',')[0].trim();
  }
  return req.socket.remoteAddress ?? 'unknown';
}

function validateProviderBaseUrl(rawUrl: string): string {
  let parsed: URL;
  try {
    parsed = new URL(rawUrl.trim());
  } catch {
    throw new HttpError(400, 'Invalid base URL format.');
  }
  if (parsed.protocol !== 'https:' && parsed.protocol !== 'http:') {
    throw new HttpError(400, 'Base URL must use http or https protocol.');
  }
  const host = parsed.hostname.toLowerCase();
  if (host === '169.254.169.254' || host === 'metadata.google.internal') {
    throw new HttpError(400, 'Metadata endpoints are blocked for security.');
  }
  return parsed.toString().replace(/\/+$/, '');
}

function validateEmail(email: unknown): string {
  if (typeof email !== 'string') throw new HttpError(400, 'Email is required.');
  const clean = email.trim().toLowerCase();
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(clean) || clean.length > 254) {
    throw new HttpError(400, 'Invalid email address.');
  }
  return clean;
}

function validatePassword(password: unknown): string {
  if (typeof password !== 'string' || password.length < 8 || password.length > 128) {
    throw new HttpError(400, 'Password must be between 8 and 128 characters.');
  }
  return password;
}

async function readJsonBody(req: http.IncomingMessage, maxBytes = 2 * 1024 * 1024): Promise<Record<string, unknown>> {
  const chunks: Buffer[] = [];
  let total = 0;
  for await (const chunk of req) {
    const buf = Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk);
    total += buf.length;
    if (total > maxBytes) {
      throw new HttpError(413, 'Request payload too large.');
    }
    chunks.push(buf);
  }
  if (chunks.length === 0) return {};
  const raw = Buffer.concat(chunks).toString('utf8').trim();
  if (!raw) return {};
  try {
    const parsed = JSON.parse(raw);
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      throw new HttpError(400, 'JSON body must be an object.');
    }
    return parsed as Record<string, unknown>;
  } catch (err) {
    if (err instanceof HttpError) throw err;
    throw new HttpError(400, 'Malformed JSON body.');
  }
}

function sendJson(res: http.ServerResponse, status: number, payload: unknown, corsOrigin: string): void {
  const body = JSON.stringify(payload);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'X-Content-Type-Options': 'nosniff',
    'X-Frame-Options': 'DENY',
    'Referrer-Policy': 'no-referrer',
    'Access-Control-Allow-Origin': corsOrigin,
    'Access-Control-Allow-Headers': 'Authorization, Content-Type, X-Device-Name',
    'Access-Control-Allow-Methods': 'GET, POST, PATCH, DELETE, OPTIONS',
  });
  res.end(body);
}

function sendSseEvent(res: http.ServerResponse, event: string, data: unknown): void {
  if (res.writableEnded || res.destroyed) return;
  res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
}

export function createOpenHarnexServer(repo: DatabaseRepository, config: AppConfig): http.Server {
  const generalLimiter = new SlidingWindowRateLimiter(config.rateLimitWindowMs, config.rateLimitMaxRequests);
  const authLimiter = new SlidingWindowRateLimiter(config.rateLimitWindowMs, Math.min(30, config.rateLimitMaxRequests));

  const requireAuth = async (req: http.IncomingMessage): Promise<{ userId: string; sessionId: string; email: string }> => {
    const authHeader = req.headers.authorization;
    if (!authHeader || !authHeader.startsWith('Bearer ')) {
      throw new HttpError(401, 'Missing or invalid Authorization header.');
    }
    const token = authHeader.slice(7).trim();
    const claims = verifyJwt(token, config.jwtSecret);
    if (!claims) {
      throw new HttpError(401, 'Invalid or expired access token.');
    }
    const session = await repo.findSessionById(claims.sid);
    if (!session || session.userId !== claims.sub || session.revokedAt !== null) {
      throw new HttpError(401, 'Session has been revoked.');
    }
    if (new Date(session.expiresAt).getTime() <= Date.now()) {
      throw new HttpError(401, 'Session expired.');
    }
    void repo.touchSession(session.id);
    return { userId: claims.sub, sessionId: claims.sid, email: claims.email };
  };

  return http.createServer(async (req, res) => {
    const method = (req.method ?? 'GET').toUpperCase();
    const ip = getClientIp(req);

    if (method === 'OPTIONS') {
      res.writeHead(204, {
        'Access-Control-Allow-Origin': config.corsOrigin,
        'Access-Control-Allow-Headers': 'Authorization, Content-Type, X-Device-Name',
        'Access-Control-Allow-Methods': 'GET, POST, PATCH, DELETE, OPTIONS',
      });
      res.end();
      return;
    }

    try {
      const url = new URL(req.url ?? '/', `http://${req.headers.host ?? 'localhost'}`);
      const pathname = url.pathname;

      const rateResult = pathname.startsWith('/api/v1/auth/')
        ? authLimiter.check(`auth:${ip}`)
        : generalLimiter.check(`api:${ip}`);

      if (!rateResult.allowed) {
        res.setHeader('Retry-After', String(Math.ceil(rateResult.resetMs / 1000)));
        throw new HttpError(429, 'Too many requests. Please try again shortly.');
      }

      // Health
      if (method === 'GET' && pathname === '/health') {
        sendJson(res, 200, { status: 'ok', service: 'openharnex-backend', timestamp: new Date().toISOString() }, config.corsOrigin);
        return;
      }

      // Register
      if (method === 'POST' && pathname === '/api/v1/auth/register') {
        const body = await readJsonBody(req);
        const email = validateEmail(body.email);
        const password = validatePassword(body.password);
        const displayName =
          typeof body.displayName === 'string' && body.displayName.trim().length > 0
            ? body.displayName.trim().slice(0, 80)
            : email.split('@')[0];

        const existing = await repo.findUserByEmail(email);
        if (existing) {
          throw new HttpError(409, 'An account with this email already exists.');
        }

        const passwordHash = await hashPassword(password);
        const user = await repo.createUser(email, passwordHash, displayName);
        const refreshToken = generateRefreshToken();
        const refreshHash = hashToken(refreshToken, config.refreshSecret);
        const expiresAt = new Date(Date.now() + config.refreshTokenTtlDays * 86_400_000).toISOString();
        const deviceName =
          typeof body.deviceName === 'string' && body.deviceName.trim()
            ? body.deviceName.trim().slice(0, 80)
            : String(req.headers['x-device-name'] ?? 'OpenHarnex Client').slice(0, 80);

        const session = await repo.createSession({
          userId: user.id,
          refreshTokenHash: refreshHash,
          deviceName,
          userAgent: String(req.headers['user-agent'] ?? '').slice(0, 200),
          ipAddress: ip,
          expiresAt,
        });

        const accessToken = signJwt({ sub: user.id, sid: session.id, email: user.email }, config.jwtSecret, config.accessTokenTtlSeconds);
        await repo.writeAuditLog({
          userId: user.id,
          eventType: 'AUTH_REGISTER',
          resourceType: 'user',
          resourceId: user.id,
          ipAddress: ip,
        });

        sendJson(
          res,
          201,
          {
            accessToken,
            refreshToken,
            expiresInSeconds: config.accessTokenTtlSeconds,
            user: { id: user.id, email: user.email, displayName: user.displayName, createdAt: user.createdAt },
            sessionId: session.id,
          },
          config.corsOrigin
        );
        return;
      }

      // Login
      if (method === 'POST' && pathname === '/api/v1/auth/login') {
        const body = await readJsonBody(req);
        const email = validateEmail(body.email);
        const password = typeof body.password === 'string' ? body.password : '';
        const user = await repo.findUserByEmail(email);
        if (!user || !user.isActive || !(await verifyPassword(password, user.passwordHash))) {
          throw new HttpError(401, 'Invalid email or password.');
        }

        const refreshToken = generateRefreshToken();
        const refreshHash = hashToken(refreshToken, config.refreshSecret);
        const expiresAt = new Date(Date.now() + config.refreshTokenTtlDays * 86_400_000).toISOString();
        const deviceName =
          typeof body.deviceName === 'string' && body.deviceName.trim()
            ? body.deviceName.trim().slice(0, 80)
            : String(req.headers['x-device-name'] ?? 'OpenHarnex Client').slice(0, 80);

        const session = await repo.createSession({
          userId: user.id,
          refreshTokenHash: refreshHash,
          deviceName,
          userAgent: String(req.headers['user-agent'] ?? '').slice(0, 200),
          ipAddress: ip,
          expiresAt,
        });

        const accessToken = signJwt({ sub: user.id, sid: session.id, email: user.email }, config.jwtSecret, config.accessTokenTtlSeconds);
        await repo.writeAuditLog({
          userId: user.id,
          eventType: 'AUTH_LOGIN',
          resourceType: 'session',
          resourceId: session.id,
          ipAddress: ip,
        });

        sendJson(
          res,
          200,
          {
            accessToken,
            refreshToken,
            expiresInSeconds: config.accessTokenTtlSeconds,
            user: { id: user.id, email: user.email, displayName: user.displayName, createdAt: user.createdAt },
            sessionId: session.id,
          },
          config.corsOrigin
        );
        return;
      }

      // Refresh
      if (method === 'POST' && pathname === '/api/v1/auth/refresh') {
        const body = await readJsonBody(req);
        const rawRefresh = typeof body.refreshToken === 'string' ? body.refreshToken.trim() : '';
        if (!rawRefresh) throw new HttpError(400, 'Refresh token is required.');

        const hash = hashToken(rawRefresh, config.refreshSecret);
        const session = await repo.findSessionByRefreshHash(hash);
        if (!session || session.revokedAt !== null || new Date(session.expiresAt).getTime() <= Date.now()) {
          throw new HttpError(401, 'Invalid or expired refresh token.');
        }

        const user = await repo.findUserById(session.userId);
        if (!user || !user.isActive) {
          throw new HttpError(401, 'Account is disabled or not found.');
        }

        const nextRefresh = generateRefreshToken();
        const nextHash = hashToken(nextRefresh, config.refreshSecret);
        const nextExpiresAt = new Date(Date.now() + config.refreshTokenTtlDays * 86_400_000).toISOString();
        await repo.rotateSessionRefreshToken(session.id, nextHash, nextExpiresAt);

        const accessToken = signJwt({ sub: user.id, sid: session.id, email: user.email }, config.jwtSecret, config.accessTokenTtlSeconds);
        sendJson(
          res,
          200,
          {
            accessToken,
            refreshToken: nextRefresh,
            expiresInSeconds: config.accessTokenTtlSeconds,
            user: { id: user.id, email: user.email, displayName: user.displayName, createdAt: user.createdAt },
            sessionId: session.id,
          },
          config.corsOrigin
        );
        return;
      }

      // Logout
      if (method === 'POST' && pathname === '/api/v1/auth/logout') {
        const auth = await requireAuth(req);
        await repo.revokeSession(auth.userId, auth.sessionId);
        await repo.writeAuditLog({
          userId: auth.userId,
          eventType: 'AUTH_LOGOUT',
          resourceType: 'session',
          resourceId: auth.sessionId,
          ipAddress: ip,
        });
        sendJson(res, 200, { ok: true }, config.corsOrigin);
        return;
      }

      // Authenticated routes below
      const auth = await requireAuth(req);

      // Account
      if (method === 'GET' && pathname === '/api/v1/account') {
        const user = await repo.findUserById(auth.userId);
        if (!user) throw new HttpError(404, 'User not found.');
        sendJson(
          res,
          200,
          { id: user.id, email: user.email, displayName: user.displayName, createdAt: user.createdAt },
          config.corsOrigin
        );
        return;
      }

      if (method === 'PATCH' && pathname === '/api/v1/account') {
        const body = await readJsonBody(req);
        const displayName = typeof body.displayName === 'string' ? body.displayName.trim() : '';
        if (displayName.length < 1 || displayName.length > 80) {
          throw new HttpError(400, 'Display name must be between 1 and 80 characters.');
        }
        const updated = await repo.updateUserDisplayName(auth.userId, displayName);
        if (!updated) throw new HttpError(404, 'User not found.');
        sendJson(
          res,
          200,
          { id: updated.id, email: updated.email, displayName: updated.displayName, createdAt: updated.createdAt },
          config.corsOrigin
        );
        return;
      }

      if (method === 'POST' && pathname === '/api/v1/account/password') {
        const body = await readJsonBody(req);
        const currentPassword = typeof body.currentPassword === 'string' ? body.currentPassword : '';
        const newPassword = validatePassword(body.newPassword);
        const user = await repo.findUserById(auth.userId);
        if (!user || !(await verifyPassword(currentPassword, user.passwordHash))) {
          throw new HttpError(401, 'Current password is incorrect.');
        }
        const nextHash = await hashPassword(newPassword);
        await repo.updateUserPassword(auth.userId, nextHash);
        await repo.writeAuditLog({
          userId: auth.userId,
          eventType: 'ACCOUNT_PASSWORD_CHANGED',
          resourceType: 'user',
          resourceId: auth.userId,
          ipAddress: ip,
        });
        sendJson(res, 200, { ok: true }, config.corsOrigin);
        return;
      }

      // Sessions
      if (method === 'GET' && pathname === '/api/v1/sessions') {
        const sessions = await repo.listSessionsForUser(auth.userId);
        sendJson(
          res,
          200,
          {
            sessions: sessions.map((s) => ({
              id: s.id,
              deviceName: s.deviceName,
              ipAddress: s.ipAddress,
              createdAt: s.createdAt,
              lastActiveAt: s.lastActiveAt,
              expiresAt: s.expiresAt,
              isCurrent: s.id === auth.sessionId,
            })),
          },
          config.corsOrigin
        );
        return;
      }

      const sessionMatch = /^\/api\/v1\/sessions\/([^/]+)$/.exec(pathname);
      if (method === 'DELETE' && sessionMatch) {
        const ok = await repo.revokeSession(auth.userId, sessionMatch[1]);
        if (!ok) throw new HttpError(404, 'Session not found.');
        sendJson(res, 200, { ok: true }, config.corsOrigin);
        return;
      }

      // Settings
      if (method === 'GET' && pathname === '/api/v1/settings') {
        const settings = await repo.getSettings(auth.userId);
        sendJson(res, 200, settings, config.corsOrigin);
        return;
      }

      if (method === 'PATCH' && pathname === '/api/v1/settings') {
        const body = await readJsonBody(req);
        const patch: {
          themeMode?: ThemeMode;
          language?: 'en' | 'fa';
          defaultSystemPrompt?: string;
          temperature?: number;
          maxContextMessages?: number;
          streamResponses?: boolean;
        } = {};
        if (body.themeMode !== undefined) {
          if (body.themeMode !== 'SYSTEM' && body.themeMode !== 'DARK' && body.themeMode !== 'LIGHT') {
            throw new HttpError(400, 'Invalid themeMode.');
          }
          patch.themeMode = body.themeMode;
        }
        if (body.language !== undefined) {
          if (body.language !== 'en' && body.language !== 'fa') {
            throw new HttpError(400, 'Invalid language.');
          }
          patch.language = body.language;
        }
        if (typeof body.defaultSystemPrompt === 'string') {
          patch.defaultSystemPrompt = body.defaultSystemPrompt.slice(0, 4000);
        }
        if (typeof body.temperature === 'number' && body.temperature >= 0 && body.temperature <= 2) {
          patch.temperature = body.temperature;
        }
        if (
          typeof body.maxContextMessages === 'number' &&
          Number.isInteger(body.maxContextMessages) &&
          body.maxContextMessages >= 2 &&
          body.maxContextMessages <= 100
        ) {
          patch.maxContextMessages = body.maxContextMessages;
        }
        if (typeof body.streamResponses === 'boolean') {
          patch.streamResponses = body.streamResponses;
        }
        const updated = await repo.upsertSettings(auth.userId, patch);
        sendJson(res, 200, updated, config.corsOrigin);
        return;
      }

      // Providers
      if (method === 'GET' && pathname === '/api/v1/providers') {
        const list = await repo.listProviders(auth.userId);
        sendJson(res, 200, { providers: list.map(toPublicProvider) }, config.corsOrigin);
        return;
      }

      if (method === 'POST' && pathname === '/api/v1/providers') {
        const body = await readJsonBody(req);
        const name = typeof body.name === 'string' ? body.name.trim() : '';
        const displayName =
          typeof body.displayName === 'string' && body.displayName.trim() ? body.displayName.trim() : name;
        const providerType = body.providerType as ProviderType;
        if (!name) throw new HttpError(400, 'Provider name is required.');
        if (providerType !== 'OPENAI_COMPATIBLE' && providerType !== 'ANTHROPIC' && providerType !== 'GEMINI') {
          throw new HttpError(400, 'Invalid providerType.');
        }
        const baseUrl = validateProviderBaseUrl(String(body.baseUrl ?? ''));
        const apiKey = typeof body.apiKey === 'string' ? body.apiKey.trim() : '';
        if (!apiKey) throw new HttpError(400, 'API key is required.');

        const encrypted = encryptSecret(apiKey, config.encryptionMasterKey);
        const customHeaders =
          body.customHeaders && typeof body.customHeaders === 'object' && !Array.isArray(body.customHeaders)
            ? Object.fromEntries(
                Object.entries(body.customHeaders as Record<string, unknown>).map(([k, v]) => [k, String(v)])
              )
            : {};
        const defaultParams =
          body.defaultParams && typeof body.defaultParams === 'object' && !Array.isArray(body.defaultParams)
            ? (body.defaultParams as Record<string, unknown>)
            : {};

        const provider = await repo.createProvider({
          userId: auth.userId,
          name,
          displayName,
          providerType,
          baseUrl,
          apiKeyEncrypted: encrypted.ciphertext,
          apiKeyIv: encrypted.iv,
          apiKeyTag: encrypted.tag,
          apiKeyHint: encrypted.hint,
          customHeaders,
          defaultParams,
          isEnabled: typeof body.isEnabled === 'boolean' ? body.isEnabled : true,
        });

        if (Array.isArray(body.initialModels)) {
          for (const rawModel of body.initialModels) {
            if (typeof rawModel === 'string' && rawModel.trim()) {
              await repo.upsertModel({
                userId: auth.userId,
                providerId: provider.id,
                modelId: rawModel.trim(),
                displayName: rawModel.trim(),
                isEnabled: true,
                supportsStreaming: true,
                supportsVision: false,
                supportsTools: true,
                contextWindow: null,
                maxOutputTokens: null,
                source: 'MANUAL',
              });
            }
          }
        }

        await repo.writeAuditLog({
          userId: auth.userId,
          eventType: 'PROVIDER_CREATED',
          resourceType: 'provider',
          resourceId: provider.id,
          metadata: { providerType, name },
          ipAddress: ip,
        });

        sendJson(res, 201, { provider: toPublicProvider(provider) }, config.corsOrigin);
        return;
      }

      const providerMatch = /^\/api\/v1\/providers\/([^/]+)$/.exec(pathname);
      if (providerMatch) {
        const providerId = providerMatch[1];
        if (method === 'PATCH') {
          const body = await readJsonBody(req);
          const patch: Parameters<DatabaseRepository['updateProvider']>[2] = {};
          if (typeof body.name === 'string' && body.name.trim()) patch.name = body.name.trim();
          if (typeof body.displayName === 'string' && body.displayName.trim()) {
            patch.displayName = body.displayName.trim();
          }
          if (body.providerType !== undefined) {
            const pt = body.providerType as ProviderType;
            if (pt !== 'OPENAI_COMPATIBLE' && pt !== 'ANTHROPIC' && pt !== 'GEMINI') {
              throw new HttpError(400, 'Invalid providerType.');
            }
            patch.providerType = pt;
          }
          if (typeof body.baseUrl === 'string') {
            patch.baseUrl = validateProviderBaseUrl(body.baseUrl);
          }
          if (typeof body.apiKey === 'string' && body.apiKey.trim()) {
            const encrypted = encryptSecret(body.apiKey.trim(), config.encryptionMasterKey);
            patch.apiKeyEncrypted = encrypted.ciphertext;
            patch.apiKeyIv = encrypted.iv;
            patch.apiKeyTag = encrypted.tag;
            patch.apiKeyHint = encrypted.hint;
          }
          if (typeof body.isEnabled === 'boolean') patch.isEnabled = body.isEnabled;
          if (body.customHeaders && typeof body.customHeaders === 'object' && !Array.isArray(body.customHeaders)) {
            patch.customHeaders = Object.fromEntries(
              Object.entries(body.customHeaders as Record<string, unknown>).map(([k, v]) => [k, String(v)])
            );
          }
          if (body.defaultParams && typeof body.defaultParams === 'object' && !Array.isArray(body.defaultParams)) {
            patch.defaultParams = body.defaultParams as Record<string, unknown>;
          }

          const updated = await repo.updateProvider(auth.userId, providerId, patch);
          if (!updated) throw new HttpError(404, 'Provider not found.');
          sendJson(res, 200, { provider: toPublicProvider(updated) }, config.corsOrigin);
          return;
        }
        if (method === 'DELETE') {
          const ok = await repo.deleteProvider(auth.userId, providerId);
          if (!ok) throw new HttpError(404, 'Provider not found.');
          sendJson(res, 200, { ok: true }, config.corsOrigin);
          return;
        }
      }

      const providerTestMatch = /^\/api\/v1\/providers\/([^/]+)\/test$/.exec(pathname);
      if (method === 'POST' && providerTestMatch) {
        const provider = await repo.getProviderById(auth.userId, providerTestMatch[1]);
        if (!provider) throw new HttpError(404, 'Provider not found.');

        const apiKey = decryptSecret(
          provider.apiKeyEncrypted,
          provider.apiKeyIv,
          provider.apiKeyTag,
          config.encryptionMasterKey
        );
        const adapter = getProviderAdapter(provider.providerType);
        const result = await adapter.testConnection({
          providerType: provider.providerType,
          baseUrl: provider.baseUrl,
          apiKey,
          customHeaders: provider.customHeaders,
          defaultParams: provider.defaultParams,
        });

        await repo.updateProviderStatus(
          auth.userId,
          provider.id,
          result.ok ? 'CONNECTED' : 'ERROR',
          result.ok ? null : result.message
        );
        sendJson(res, 200, result, config.corsOrigin);
        return;
      }

      const providerDiscoverMatch = /^\/api\/v1\/providers\/([^/]+)\/discover$/.exec(pathname);
      if (method === 'POST' && providerDiscoverMatch) {
        const provider = await repo.getProviderById(auth.userId, providerDiscoverMatch[1]);
        if (!provider) throw new HttpError(404, 'Provider not found.');

        const apiKey = decryptSecret(
          provider.apiKeyEncrypted,
          provider.apiKeyIv,
          provider.apiKeyTag,
          config.encryptionMasterKey
        );
        const adapter = getProviderAdapter(provider.providerType);
        try {
          const discovered = await adapter.discoverModels({
            providerType: provider.providerType,
            baseUrl: provider.baseUrl,
            apiKey,
            customHeaders: provider.customHeaders,
            defaultParams: provider.defaultParams,
          });
          const saved = [];
          for (const item of discovered) {
            saved.push(
              await repo.upsertModel({
                userId: auth.userId,
                providerId: provider.id,
                modelId: item.modelId,
                displayName: item.displayName,
                isEnabled: true,
                supportsStreaming: item.supportsStreaming,
                supportsVision: item.supportsVision,
                supportsTools: item.supportsTools,
                contextWindow: item.contextWindow,
                maxOutputTokens: item.maxOutputTokens,
                source: 'DISCOVERED',
              })
            );
          }
          await repo.updateProviderStatus(auth.userId, provider.id, 'CONNECTED', null);
          sendJson(res, 200, { models: saved, count: saved.length }, config.corsOrigin);
        } catch (err) {
          const safeMsg = redactSecrets(err instanceof Error ? err.message : 'Discovery failed', [apiKey]);
          await repo.updateProviderStatus(auth.userId, provider.id, 'ERROR', safeMsg);
          throw new HttpError(502, safeMsg);
        }
        return;
      }

      // Models
      if (method === 'GET' && pathname === '/api/v1/models') {
        const providerId = url.searchParams.get('providerId') ?? undefined;
        const models = await repo.listModels(auth.userId, providerId);
        sendJson(res, 200, { models }, config.corsOrigin);
        return;
      }

      if (method === 'POST' && pathname === '/api/v1/models') {
        const body = await readJsonBody(req);
        const providerId = typeof body.providerId === 'string' ? body.providerId : '';
        const modelId = typeof body.modelId === 'string' ? body.modelId.trim() : '';
        if (!providerId || !modelId) {
          throw new HttpError(400, 'providerId and modelId are required.');
        }
        const provider = await repo.getProviderById(auth.userId, providerId);
        if (!provider) throw new HttpError(404, 'Provider not found.');

        const created = await repo.upsertModel({
          userId: auth.userId,
          providerId,
          modelId,
          displayName:
            typeof body.displayName === 'string' && body.displayName.trim() ? body.displayName.trim() : modelId,
          isEnabled: typeof body.isEnabled === 'boolean' ? body.isEnabled : true,
          isDefault: typeof body.isDefault === 'boolean' ? body.isDefault : false,
          supportsStreaming: typeof body.supportsStreaming === 'boolean' ? body.supportsStreaming : true,
          supportsVision: typeof body.supportsVision === 'boolean' ? body.supportsVision : false,
          supportsTools: typeof body.supportsTools === 'boolean' ? body.supportsTools : true,
          contextWindow: typeof body.contextWindow === 'number' ? body.contextWindow : null,
          maxOutputTokens: typeof body.maxOutputTokens === 'number' ? body.maxOutputTokens : null,
          source: 'MANUAL',
        });
        sendJson(res, 201, { model: created }, config.corsOrigin);
        return;
      }

      const modelMatch = /^\/api\/v1\/models\/([^/]+)$/.exec(pathname);
      if (modelMatch) {
        const id = modelMatch[1];
        if (method === 'PATCH') {
          const body = await readJsonBody(req);
          const updated = await repo.updateModel(auth.userId, id, {
            isEnabled: typeof body.isEnabled === 'boolean' ? body.isEnabled : undefined,
            isDefault: typeof body.isDefault === 'boolean' ? body.isDefault : undefined,
            displayName: typeof body.displayName === 'string' ? body.displayName.trim() : undefined,
          });
          if (!updated) throw new HttpError(404, 'Model not found.');
          sendJson(res, 200, { model: updated }, config.corsOrigin);
          return;
        }
        if (method === 'DELETE') {
          const ok = await repo.deleteModel(auth.userId, id);
          if (!ok) throw new HttpError(404, 'Model not found.');
          sendJson(res, 200, { ok: true }, config.corsOrigin);
          return;
        }
      }

      // Conversations
      if (method === 'GET' && pathname === '/api/v1/conversations') {
        const search = url.searchParams.get('q') ?? undefined;
        const conversations = await repo.listConversations(auth.userId, search);
        sendJson(res, 200, { conversations }, config.corsOrigin);
        return;
      }

      if (method === 'POST' && pathname === '/api/v1/conversations') {
        const body = await readJsonBody(req);
        const title =
          typeof body.title === 'string' && body.title.trim() ? body.title.trim().slice(0, 120) : 'New Chat';
        const conversation = await repo.createConversation({
          userId: auth.userId,
          title,
          defaultProviderId: typeof body.defaultProviderId === 'string' ? body.defaultProviderId : null,
          defaultModelId: typeof body.defaultModelId === 'string' ? body.defaultModelId : null,
          systemPrompt: typeof body.systemPrompt === 'string' ? body.systemPrompt : null,
        });
        sendJson(res, 201, { conversation }, config.corsOrigin);
        return;
      }

      const convMatch = /^\/api\/v1\/conversations\/([^/]+)$/.exec(pathname);
      if (convMatch) {
        const convId = convMatch[1];
        if (method === 'PATCH') {
          const body = await readJsonBody(req);
          const updated = await repo.updateConversation(auth.userId, convId, {
            title: typeof body.title === 'string' && body.title.trim() ? body.title.trim().slice(0, 120) : undefined,
            isPinned: typeof body.isPinned === 'boolean' ? body.isPinned : undefined,
            defaultProviderId:
              body.defaultProviderId !== undefined
                ? (body.defaultProviderId as string | null)
                : undefined,
            defaultModelId:
              body.defaultModelId !== undefined ? (body.defaultModelId as string | null) : undefined,
            systemPrompt: body.systemPrompt !== undefined ? (body.systemPrompt as string | null) : undefined,
          });
          if (!updated) throw new HttpError(404, 'Conversation not found.');
          sendJson(res, 200, { conversation: updated }, config.corsOrigin);
          return;
        }
        if (method === 'DELETE') {
          const ok = await repo.deleteConversation(auth.userId, convId);
          if (!ok) throw new HttpError(404, 'Conversation not found.');
          sendJson(res, 200, { ok: true }, config.corsOrigin);
          return;
        }
      }

      const convMessagesMatch = /^\/api\/v1\/conversations\/([^/]+)\/messages$/.exec(pathname);
      if (method === 'GET' && convMessagesMatch) {
        const conv = await repo.getConversationById(auth.userId, convMessagesMatch[1]);
        if (!conv) throw new HttpError(404, 'Conversation not found.');
        const messages = await repo.listMessages(auth.userId, conv.id);
        sendJson(res, 200, { conversation: conv, messages }, config.corsOrigin);
        return;
      }

      const chatStreamMatch = /^\/api\/v1\/conversations\/([^/]+)\/chat\/stream$/.exec(pathname);
      if (method === 'POST' && chatStreamMatch) {
        const conv = await repo.getConversationById(auth.userId, chatStreamMatch[1]);
        if (!conv) throw new HttpError(404, 'Conversation not found.');

        const body = await readJsonBody(req);
        const prompt = typeof body.content === 'string' ? body.content.trim() : '';
        const attachments = Array.isArray(body.attachments) ? (body.attachments as MessageAttachment[]) : [];
        if (!prompt && attachments.length === 0) {
          throw new HttpError(400, 'Message content or attachment is required.');
        }

        const providerId = typeof body.providerId === 'string' ? body.providerId : conv.defaultProviderId;
        const modelId = typeof body.modelId === 'string' ? body.modelId.trim() : conv.defaultModelId;
        if (!providerId || !modelId) {
          throw new HttpError(400, 'Provider and model must be selected.');
        }

        const provider = await repo.getProviderById(auth.userId, providerId);
        if (!provider) throw new HttpError(404, 'Selected provider not found.');
        if (!provider.isEnabled) throw new HttpError(400, 'Selected provider is disabled.');

        const settings = await repo.getSettings(auth.userId);
        const existingMessages = await repo.listMessages(auth.userId, conv.id);

        if (existingMessages.length === 0 && conv.title === 'New Chat' && prompt) {
          const autoTitle = prompt.replace(/\s+/g, ' ').slice(0, 48);
          await repo.updateConversation(auth.userId, conv.id, {
            title: autoTitle,
            defaultProviderId: provider.id,
            defaultModelId: modelId,
          });
        } else {
          await repo.updateConversation(auth.userId, conv.id, {
            defaultProviderId: provider.id,
            defaultModelId: modelId,
          });
        }

        const userMsg = await repo.createMessage({
          conversationId: conv.id,
          userId: auth.userId,
          role: 'user',
          content: prompt,
          attachments,
          providerId: provider.id,
          providerName: provider.displayName,
          modelId,
          status: 'completed',
        });

        const assistantMsg = await repo.createMessage({
          conversationId: conv.id,
          userId: auth.userId,
          role: 'assistant',
          content: '',
          providerId: provider.id,
          providerName: provider.displayName,
          modelId,
          status: 'streaming',
        });

        res.writeHead(200, {
          'Content-Type': 'text/event-stream; charset=utf-8',
          'Cache-Control': 'no-cache, no-transform',
          Connection: 'keep-alive',
          'X-Accel-Buffering': 'no',
          'Access-Control-Allow-Origin': config.corsOrigin,
        });

        sendSseEvent(res, 'start', {
          userMessage: userMsg,
          assistantMessageId: assistantMsg.id,
        });

        const abortController = new AbortController();
        let clientAborted = false;
        req.on('close', () => {
          if (!res.writableEnded) {
            clientAborted = true;
            abortController.abort();
          }
        });

        const apiKey = decryptSecret(
          provider.apiKeyEncrypted,
          provider.apiKeyIv,
          provider.apiKeyTag,
          config.encryptionMasterKey
        );

        const maxHistory = settings.maxContextMessages;
        const recentTurns = [...existingMessages, userMsg]
          .filter((m) => m.status === 'completed' || m.status === 'stopped')
          .filter((m) => m.content.trim().length > 0 || m.attachments.length > 0)
          .slice(-maxHistory)
          .map<ChatTurnMessage>((m) => ({
            role: m.role,
            content: m.content,
            attachments: m.attachments,
          }));

        const systemPrompt = (conv.systemPrompt || settings.defaultSystemPrompt || '').trim();
        const llmMessages: ChatTurnMessage[] = systemPrompt
          ? [{ role: 'system', content: systemPrompt }, ...recentTurns]
          : recentTurns;

        const adapter = getProviderAdapter(provider.providerType);
        const startMs = Date.now();
        let accumulated = '';
        let promptTokens: number | null = null;
        let completionTokens: number | null = null;
        let totalTokens: number | null = null;

        try {
          const finalUsage = await adapter.streamChat(
            {
              providerType: provider.providerType,
              baseUrl: provider.baseUrl,
              apiKey,
              customHeaders: provider.customHeaders,
              defaultParams: provider.defaultParams,
            },
            {
              modelId,
              messages: llmMessages,
              temperature: typeof body.temperature === 'number' ? body.temperature : settings.temperature,
              maxTokens: typeof body.maxTokens === 'number' ? body.maxTokens : undefined,
              stream: typeof body.stream === 'boolean' ? body.stream : settings.streamResponses,
            },
            (chunk) => {
              if (chunk.type === 'delta' && chunk.text) {
                accumulated += chunk.text;
                sendSseEvent(res, 'delta', { text: chunk.text });
              } else if (chunk.type === 'usage') {
                promptTokens = chunk.usage.promptTokens ?? promptTokens;
                completionTokens = chunk.usage.completionTokens ?? completionTokens;
                totalTokens = chunk.usage.totalTokens ?? totalTokens;
              }
            },
            abortController.signal
          );

          promptTokens = finalUsage.promptTokens ?? promptTokens;
          completionTokens = finalUsage.completionTokens ?? completionTokens;
          totalTokens = finalUsage.totalTokens ?? totalTokens;

          if (!accumulated.trim()) {
            throw new Error('Provider returned an empty response.');
          }

          const saved = await repo.updateMessage(auth.userId, assistantMsg.id, {
            content: accumulated,
            status: 'completed',
            promptTokens,
            completionTokens,
            totalTokens,
            latencyMs: Date.now() - startMs,
          });
          await repo.updateProviderStatus(auth.userId, provider.id, 'CONNECTED', null);
          sendSseEvent(res, 'done', { message: saved });
          res.end();
        } catch (err) {
          const latencyMs = Date.now() - startMs;
          if (clientAborted || abortController.signal.aborted) {
            const saved = await repo.updateMessage(auth.userId, assistantMsg.id, {
              content: accumulated,
              status: 'stopped',
              promptTokens,
              completionTokens,
              totalTokens,
              latencyMs,
            });
            sendSseEvent(res, 'stopped', { message: saved });
            res.end();
            return;
          }

          const safeError = redactSecrets(err instanceof Error ? err.message : 'Streaming failed', [apiKey]);
          await repo.updateProviderStatus(auth.userId, provider.id, 'ERROR', safeError);
          const saved = await repo.updateMessage(auth.userId, assistantMsg.id, {
            content: accumulated,
            status: 'error',
            errorMessage: safeError,
            promptTokens,
            completionTokens,
            totalTokens,
            latencyMs,
          });
          sendSseEvent(res, 'error', { error: safeError, message: saved });
          res.end();
        }
        return;
      }

      throw new HttpError(404, `Route not found: ${method} ${pathname}`);
    } catch (err) {
      if (err instanceof HttpError) {
        sendJson(res, err.status, { error: err.message }, config.corsOrigin);
        return;
      }
      const msg = err instanceof Error ? err.message : 'Internal server error';
      sendJson(res, 500, { error: msg }, config.corsOrigin);
    }
  });
}
