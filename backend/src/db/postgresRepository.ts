import { Pool } from 'pg';
import type {
  AiModelRecord,
  AuditLogInput,
  ConversationRecord,
  MessageAttachment,
  MessageRecord,
  MessageRole,
  MessageStatus,
  ProviderRecord,
  ProviderStatus,
  ProviderType,
  SessionRecord,
  ThemeMode,
  UserRecord,
  UserSettingsRecord,
} from '../types.ts';
import type {
  CreateMessageInput,
  CreateProviderInput,
  DatabaseRepository,
  UpdateProviderInput,
  UpsertModelInput,
} from './repository.ts';

function toIso(val: Date | string | null | undefined): string {
  if (!val) return new Date().toISOString();
  return val instanceof Date ? val.toISOString() : String(val);
}

function toIsoOrNull(val: Date | string | null | undefined): string | null {
  if (!val) return null;
  return val instanceof Date ? val.toISOString() : String(val);
}

function mapUser(row: Record<string, unknown>): UserRecord {
  return {
    id: String(row.id),
    email: String(row.email),
    passwordHash: String(row.password_hash),
    displayName: String(row.display_name),
    isActive: Boolean(row.is_active),
    createdAt: toIso(row.created_at as Date | string),
    updatedAt: toIso(row.updated_at as Date | string),
  };
}

function mapSession(row: Record<string, unknown>): SessionRecord {
  return {
    id: String(row.id),
    userId: String(row.user_id),
    refreshTokenHash: String(row.refresh_token_hash),
    deviceName: String(row.device_name),
    userAgent: String(row.user_agent),
    ipAddress: String(row.ip_address),
    expiresAt: toIso(row.expires_at as Date | string),
    revokedAt: toIsoOrNull(row.revoked_at as Date | string | null),
    createdAt: toIso(row.created_at as Date | string),
    lastActiveAt: toIso(row.last_active_at as Date | string),
  };
}

function mapProvider(row: Record<string, unknown>): ProviderRecord {
  return {
    id: String(row.id),
    userId: String(row.user_id),
    name: String(row.name),
    displayName: String(row.display_name),
    providerType: String(row.provider_type) as ProviderType,
    baseUrl: String(row.base_url),
    apiKeyEncrypted: String(row.api_key_encrypted),
    apiKeyIv: String(row.api_key_iv),
    apiKeyTag: String(row.api_key_tag),
    apiKeyHint: String(row.api_key_hint),
    customHeaders: (row.custom_headers_json as Record<string, string>) ?? {},
    defaultParams: (row.default_params_json as Record<string, unknown>) ?? {},
    isEnabled: Boolean(row.is_enabled),
    lastStatus: String(row.last_status) as ProviderStatus,
    lastError: row.last_error ? String(row.last_error) : null,
    lastTestedAt: toIsoOrNull(row.last_tested_at as Date | string | null),
    createdAt: toIso(row.created_at as Date | string),
    updatedAt: toIso(row.updated_at as Date | string),
  };
}

function mapModel(row: Record<string, unknown>): AiModelRecord {
  return {
    id: String(row.id),
    userId: String(row.user_id),
    providerId: String(row.provider_id),
    providerName: row.provider_name ? String(row.provider_name) : undefined,
    modelId: String(row.model_id),
    displayName: String(row.display_name),
    isEnabled: Boolean(row.is_enabled),
    isDefault: Boolean(row.is_default),
    supportsStreaming: Boolean(row.supports_streaming),
    supportsVision: Boolean(row.supports_vision),
    supportsTools: Boolean(row.supports_tools),
    contextWindow: row.context_window !== null && row.context_window !== undefined ? Number(row.context_window) : null,
    maxOutputTokens:
      row.max_output_tokens !== null && row.max_output_tokens !== undefined
        ? Number(row.max_output_tokens)
        : null,
    source: String(row.source) as 'DISCOVERED' | 'MANUAL',
    createdAt: toIso(row.created_at as Date | string),
    updatedAt: toIso(row.updated_at as Date | string),
  };
}

function mapConversation(row: Record<string, unknown>): ConversationRecord {
  return {
    id: String(row.id),
    userId: String(row.user_id),
    title: String(row.title),
    isPinned: Boolean(row.is_pinned),
    defaultProviderId: row.default_provider_id ? String(row.default_provider_id) : null,
    defaultModelId: row.default_model_id ? String(row.default_model_id) : null,
    systemPrompt: row.system_prompt ? String(row.system_prompt) : null,
    createdAt: toIso(row.created_at as Date | string),
    updatedAt: toIso(row.updated_at as Date | string),
  };
}

function mapMessage(row: Record<string, unknown>): MessageRecord {
  return {
    id: String(row.id),
    conversationId: String(row.conversation_id),
    userId: String(row.user_id),
    role: String(row.role) as MessageRole,
    content: String(row.content),
    attachments: Array.isArray(row.attachments_json) ? (row.attachments_json as MessageAttachment[]) : [],
    providerId: row.provider_id ? String(row.provider_id) : null,
    providerName: row.provider_name ? String(row.provider_name) : null,
    modelId: row.model_id ? String(row.model_id) : null,
    status: String(row.status) as MessageStatus,
    errorMessage: row.error_message ? String(row.error_message) : null,
    promptTokens: row.prompt_tokens !== null && row.prompt_tokens !== undefined ? Number(row.prompt_tokens) : null,
    completionTokens:
      row.completion_tokens !== null && row.completion_tokens !== undefined ? Number(row.completion_tokens) : null,
    totalTokens: row.total_tokens !== null && row.total_tokens !== undefined ? Number(row.total_tokens) : null,
    latencyMs: row.latency_ms !== null && row.latency_ms !== undefined ? Number(row.latency_ms) : null,
    sequenceNum: Number(row.sequence_num),
    createdAt: toIso(row.created_at as Date | string),
  };
}

export class PostgresRepository implements DatabaseRepository {
  private readonly pool: Pool;

  constructor(pool: Pool) {
    this.pool = pool;
  }

  async createUser(email: string, passwordHash: string, displayName: string): Promise<UserRecord> {
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');
      const res = await client.query(
        `INSERT INTO users (email, password_hash, display_name)
         VALUES ($1, $2, $3)
         RETURNING *`,
        [email.toLowerCase().trim(), passwordHash, displayName.trim()]
      );
      const user = mapUser(res.rows[0]);
      await client.query(`INSERT INTO user_settings (user_id) VALUES ($1) ON CONFLICT (user_id) DO NOTHING`, [
        user.id,
      ]);
      await client.query('COMMIT');
      return user;
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  }

  async findUserByEmail(email: string): Promise<UserRecord | null> {
    const res = await this.pool.query(`SELECT * FROM users WHERE LOWER(email) = LOWER($1) LIMIT 1`, [email.trim()]);
    return res.rows[0] ? mapUser(res.rows[0]) : null;
  }

  async findUserById(userId: string): Promise<UserRecord | null> {
    const res = await this.pool.query(`SELECT * FROM users WHERE id = $1 LIMIT 1`, [userId]);
    return res.rows[0] ? mapUser(res.rows[0]) : null;
  }

  async updateUserDisplayName(userId: string, displayName: string): Promise<UserRecord | null> {
    const res = await this.pool.query(
      `UPDATE users SET display_name = $2, updated_at = NOW() WHERE id = $1 RETURNING *`,
      [userId, displayName.trim()]
    );
    return res.rows[0] ? mapUser(res.rows[0]) : null;
  }

  async updateUserPassword(userId: string, passwordHash: string): Promise<void> {
    await this.pool.query(`UPDATE users SET password_hash = $2, updated_at = NOW() WHERE id = $1`, [
      userId,
      passwordHash,
    ]);
  }

  async createSession(input: {
    userId: string;
    refreshTokenHash: string;
    deviceName: string;
    userAgent: string;
    ipAddress: string;
    expiresAt: string;
  }): Promise<SessionRecord> {
    const res = await this.pool.query(
      `INSERT INTO sessions (user_id, refresh_token_hash, device_name, user_agent, ip_address, expires_at)
       VALUES ($1, $2, $3, $4, $5, $6)
       RETURNING *`,
      [input.userId, input.refreshTokenHash, input.deviceName, input.userAgent, input.ipAddress, input.expiresAt]
    );
    return mapSession(res.rows[0]);
  }

  async findSessionById(sessionId: string): Promise<SessionRecord | null> {
    const res = await this.pool.query(`SELECT * FROM sessions WHERE id = $1 LIMIT 1`, [sessionId]);
    return res.rows[0] ? mapSession(res.rows[0]) : null;
  }

  async findSessionByRefreshHash(refreshTokenHash: string): Promise<SessionRecord | null> {
    const res = await this.pool.query(`SELECT * FROM sessions WHERE refresh_token_hash = $1 LIMIT 1`, [
      refreshTokenHash,
    ]);
    return res.rows[0] ? mapSession(res.rows[0]) : null;
  }

  async rotateSessionRefreshToken(sessionId: string, newHash: string, newExpiresAt: string): Promise<void> {
    await this.pool.query(
      `UPDATE sessions
       SET refresh_token_hash = $2, expires_at = $3, last_active_at = NOW()
       WHERE id = $1 AND revoked_at IS NULL`,
      [sessionId, newHash, newExpiresAt]
    );
  }

  async touchSession(sessionId: string): Promise<void> {
    await this.pool.query(`UPDATE sessions SET last_active_at = NOW() WHERE id = $1`, [sessionId]);
  }

  async listSessionsForUser(userId: string): Promise<SessionRecord[]> {
    const res = await this.pool.query(
      `SELECT * FROM sessions WHERE user_id = $1 AND revoked_at IS NULL ORDER BY last_active_at DESC`,
      [userId]
    );
    return res.rows.map(mapSession);
  }

  async revokeSession(userId: string, sessionId: string): Promise<boolean> {
    const res = await this.pool.query(
      `UPDATE sessions SET revoked_at = NOW() WHERE id = $1 AND user_id = $2 AND revoked_at IS NULL`,
      [sessionId, userId]
    );
    return (res.rowCount ?? 0) > 0;
  }

  async revokeAllUserSessions(userId: string): Promise<void> {
    await this.pool.query(`UPDATE sessions SET revoked_at = NOW() WHERE user_id = $1 AND revoked_at IS NULL`, [
      userId,
    ]);
  }

  async getSettings(userId: string): Promise<UserSettingsRecord> {
    const res = await this.pool.query(`SELECT * FROM user_settings WHERE user_id = $1 LIMIT 1`, [userId]);
    if (res.rows[0]) {
      const row = res.rows[0];
      return {
        userId: String(row.user_id),
        themeMode: String(row.theme_mode) as ThemeMode,
        language: String(row.language) as 'en' | 'fa',
        defaultSystemPrompt: String(row.default_system_prompt),
        temperature: Number(row.temperature),
        maxContextMessages: Number(row.max_context_messages),
        streamResponses: Boolean(row.stream_responses),
        updatedAt: toIso(row.updated_at as Date | string),
      };
    }
    const inserted = await this.pool.query(
      `INSERT INTO user_settings (user_id) VALUES ($1) ON CONFLICT (user_id) DO UPDATE SET updated_at = NOW() RETURNING *`,
      [userId]
    );
    const row = inserted.rows[0];
    return {
      userId: String(row.user_id),
      themeMode: String(row.theme_mode) as ThemeMode,
      language: String(row.language) as 'en' | 'fa',
      defaultSystemPrompt: String(row.default_system_prompt),
      temperature: Number(row.temperature),
      maxContextMessages: Number(row.max_context_messages),
      streamResponses: Boolean(row.stream_responses),
      updatedAt: toIso(row.updated_at as Date | string),
    };
  }

  async upsertSettings(
    userId: string,
    patch: Partial<Omit<UserSettingsRecord, 'userId' | 'updatedAt'>>
  ): Promise<UserSettingsRecord> {
    const current = await this.getSettings(userId);
    const next = {
      themeMode: patch.themeMode ?? current.themeMode,
      language: patch.language ?? current.language,
      defaultSystemPrompt: patch.defaultSystemPrompt ?? current.defaultSystemPrompt,
      temperature: patch.temperature ?? current.temperature,
      maxContextMessages: patch.maxContextMessages ?? current.maxContextMessages,
      streamResponses: patch.streamResponses ?? current.streamResponses,
    };
    const res = await this.pool.query(
      `INSERT INTO user_settings (user_id, theme_mode, language, default_system_prompt, temperature, max_context_messages, stream_responses, updated_at)
       VALUES ($1, $2, $3, $4, $5, $6, $7, NOW())
       ON CONFLICT (user_id) DO UPDATE SET
         theme_mode = EXCLUDED.theme_mode,
         language = EXCLUDED.language,
         default_system_prompt = EXCLUDED.default_system_prompt,
         temperature = EXCLUDED.temperature,
         max_context_messages = EXCLUDED.max_context_messages,
         stream_responses = EXCLUDED.stream_responses,
         updated_at = NOW()
       RETURNING *`,
      [
        userId,
        next.themeMode,
        next.language,
        next.defaultSystemPrompt,
        next.temperature,
        next.maxContextMessages,
        next.streamResponses,
      ]
    );
    const row = res.rows[0];
    return {
      userId: String(row.user_id),
      themeMode: String(row.theme_mode) as ThemeMode,
      language: String(row.language) as 'en' | 'fa',
      defaultSystemPrompt: String(row.default_system_prompt),
      temperature: Number(row.temperature),
      maxContextMessages: Number(row.max_context_messages),
      streamResponses: Boolean(row.stream_responses),
      updatedAt: toIso(row.updated_at as Date | string),
    };
  }

  async listProviders(userId: string): Promise<ProviderRecord[]> {
    const res = await this.pool.query(`SELECT * FROM providers WHERE user_id = $1 ORDER BY created_at DESC`, [userId]);
    return res.rows.map(mapProvider);
  }

  async getProviderById(userId: string, providerId: string): Promise<ProviderRecord | null> {
    const res = await this.pool.query(`SELECT * FROM providers WHERE id = $1 AND user_id = $2 LIMIT 1`, [
      providerId,
      userId,
    ]);
    return res.rows[0] ? mapProvider(res.rows[0]) : null;
  }

  async createProvider(input: CreateProviderInput): Promise<ProviderRecord> {
    const res = await this.pool.query(
      `INSERT INTO providers (
         user_id, name, display_name, provider_type, base_url,
         api_key_encrypted, api_key_iv, api_key_tag, api_key_hint,
         custom_headers_json, default_params_json, is_enabled
       )
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10::jsonb, $11::jsonb, $12)
       RETURNING *`,
      [
        input.userId,
        input.name,
        input.displayName,
        input.providerType,
        input.baseUrl,
        input.apiKeyEncrypted,
        input.apiKeyIv,
        input.apiKeyTag,
        input.apiKeyHint,
        JSON.stringify(input.customHeaders),
        JSON.stringify(input.defaultParams),
        input.isEnabled,
      ]
    );
    return mapProvider(res.rows[0]);
  }

  async updateProvider(
    userId: string,
    providerId: string,
    patch: UpdateProviderInput
  ): Promise<ProviderRecord | null> {
    const existing = await this.getProviderById(userId, providerId);
    if (!existing) return null;
    const res = await this.pool.query(
      `UPDATE providers SET
         name = $3,
         display_name = $4,
         provider_type = $5,
         base_url = $6,
         api_key_encrypted = $7,
         api_key_iv = $8,
         api_key_tag = $9,
         api_key_hint = $10,
         custom_headers_json = $11::jsonb,
         default_params_json = $12::jsonb,
         is_enabled = $13,
         updated_at = NOW()
       WHERE id = $1 AND user_id = $2
       RETURNING *`,
      [
        providerId,
        userId,
        patch.name ?? existing.name,
        patch.displayName ?? existing.displayName,
        patch.providerType ?? existing.providerType,
        patch.baseUrl ?? existing.baseUrl,
        patch.apiKeyEncrypted ?? existing.apiKeyEncrypted,
        patch.apiKeyIv ?? existing.apiKeyIv,
        patch.apiKeyTag ?? existing.apiKeyTag,
        patch.apiKeyHint ?? existing.apiKeyHint,
        JSON.stringify(patch.customHeaders ?? existing.customHeaders),
        JSON.stringify(patch.defaultParams ?? existing.defaultParams),
        patch.isEnabled ?? existing.isEnabled,
      ]
    );
    return res.rows[0] ? mapProvider(res.rows[0]) : null;
  }

  async updateProviderStatus(
    userId: string,
    providerId: string,
    status: ProviderStatus,
    error: string | null
  ): Promise<void> {
    await this.pool.query(
      `UPDATE providers
       SET last_status = $3, last_error = $4, last_tested_at = NOW(), updated_at = NOW()
       WHERE id = $1 AND user_id = $2`,
      [providerId, userId, status, error]
    );
  }

  async deleteProvider(userId: string, providerId: string): Promise<boolean> {
    const res = await this.pool.query(`DELETE FROM providers WHERE id = $1 AND user_id = $2`, [providerId, userId]);
    return (res.rowCount ?? 0) > 0;
  }

  async listModels(userId: string, providerId?: string): Promise<AiModelRecord[]> {
    const res = providerId
      ? await this.pool.query(
          `SELECT m.*, p.display_name AS provider_name
           FROM ai_models m
           JOIN providers p ON p.id = m.provider_id
           WHERE m.user_id = $1 AND m.provider_id = $2
           ORDER BY m.is_default DESC, m.display_name ASC`,
          [userId, providerId]
        )
      : await this.pool.query(
          `SELECT m.*, p.display_name AS provider_name
           FROM ai_models m
           JOIN providers p ON p.id = m.provider_id
           WHERE m.user_id = $1
           ORDER BY m.is_default DESC, p.display_name ASC, m.display_name ASC`,
          [userId]
        );
    return res.rows.map(mapModel);
  }

  async getModelById(userId: string, id: string): Promise<AiModelRecord | null> {
    const res = await this.pool.query(
      `SELECT m.*, p.display_name AS provider_name
       FROM ai_models m
       JOIN providers p ON p.id = m.provider_id
       WHERE m.id = $1 AND m.user_id = $2 LIMIT 1`,
      [id, userId]
    );
    return res.rows[0] ? mapModel(res.rows[0]) : null;
  }

  async findModelByProviderAndModelId(
    userId: string,
    providerId: string,
    modelId: string
  ): Promise<AiModelRecord | null> {
    const res = await this.pool.query(
      `SELECT m.*, p.display_name AS provider_name
       FROM ai_models m
       JOIN providers p ON p.id = m.provider_id
       WHERE m.user_id = $1 AND m.provider_id = $2 AND m.model_id = $3 LIMIT 1`,
      [userId, providerId, modelId]
    );
    return res.rows[0] ? mapModel(res.rows[0]) : null;
  }

  async upsertModel(input: UpsertModelInput): Promise<AiModelRecord> {
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');
      if (input.isDefault) {
        await client.query(`UPDATE ai_models SET is_default = FALSE WHERE user_id = $1`, [input.userId]);
      }
      const res = await client.query(
        `INSERT INTO ai_models (
           user_id, provider_id, model_id, display_name, is_enabled, is_default,
           supports_streaming, supports_vision, supports_tools, context_window, max_output_tokens, source
         )
         VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12)
         ON CONFLICT (provider_id, model_id) DO UPDATE SET
           display_name = EXCLUDED.display_name,
           supports_streaming = EXCLUDED.supports_streaming,
           supports_vision = EXCLUDED.supports_vision,
           supports_tools = EXCLUDED.supports_tools,
           context_window = COALESCE(EXCLUDED.context_window, ai_models.context_window),
           max_output_tokens = COALESCE(EXCLUDED.max_output_tokens, ai_models.max_output_tokens),
           is_default = CASE WHEN $6 THEN TRUE ELSE ai_models.is_default END,
           updated_at = NOW()
         RETURNING *`,
        [
          input.userId,
          input.providerId,
          input.modelId,
          input.displayName,
          input.isEnabled,
          Boolean(input.isDefault),
          input.supportsStreaming,
          input.supportsVision,
          input.supportsTools,
          input.contextWindow,
          input.maxOutputTokens,
          input.source,
        ]
      );
      await client.query('COMMIT');
      const created = await this.getModelById(input.userId, String(res.rows[0].id));
      return created ?? mapModel(res.rows[0]);
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  }

  async updateModel(
    userId: string,
    id: string,
    patch: { isEnabled?: boolean; isDefault?: boolean; displayName?: string }
  ): Promise<AiModelRecord | null> {
    const existing = await this.getModelById(userId, id);
    if (!existing) return null;
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');
      if (patch.isDefault === true) {
        await client.query(`UPDATE ai_models SET is_default = FALSE WHERE user_id = $1`, [userId]);
      }
      await client.query(
        `UPDATE ai_models SET
           is_enabled = $3,
           is_default = $4,
           display_name = $5,
           updated_at = NOW()
         WHERE id = $1 AND user_id = $2`,
        [
          id,
          userId,
          patch.isEnabled ?? existing.isEnabled,
          patch.isDefault ?? existing.isDefault,
          patch.displayName ?? existing.displayName,
        ]
      );
      await client.query('COMMIT');
      return this.getModelById(userId, id);
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  }

  async deleteModel(userId: string, id: string): Promise<boolean> {
    const res = await this.pool.query(`DELETE FROM ai_models WHERE id = $1 AND user_id = $2`, [id, userId]);
    return (res.rowCount ?? 0) > 0;
  }

  async listConversations(userId: string, search?: string): Promise<ConversationRecord[]> {
    if (search && search.trim()) {
      const q = `%${search.trim()}%`;
      const res = await this.pool.query(
        `SELECT DISTINCT c.*
         FROM conversations c
         LEFT JOIN messages m ON m.conversation_id = c.id
         WHERE c.user_id = $1 AND (c.title ILIKE $2 OR m.content ILIKE $2)
         ORDER BY c.is_pinned DESC, c.updated_at DESC`,
        [userId, q]
      );
      return res.rows.map(mapConversation);
    }
    const res = await this.pool.query(
      `SELECT * FROM conversations WHERE user_id = $1 ORDER BY is_pinned DESC, updated_at DESC`,
      [userId]
    );
    return res.rows.map(mapConversation);
  }

  async getConversationById(userId: string, conversationId: string): Promise<ConversationRecord | null> {
    const res = await this.pool.query(`SELECT * FROM conversations WHERE id = $1 AND user_id = $2 LIMIT 1`, [
      conversationId,
      userId,
    ]);
    return res.rows[0] ? mapConversation(res.rows[0]) : null;
  }

  async createConversation(input: {
    userId: string;
    title: string;
    defaultProviderId?: string | null;
    defaultModelId?: string | null;
    systemPrompt?: string | null;
  }): Promise<ConversationRecord> {
    const res = await this.pool.query(
      `INSERT INTO conversations (user_id, title, default_provider_id, default_model_id, system_prompt)
       VALUES ($1, $2, $3, $4, $5)
       RETURNING *`,
      [
        input.userId,
        input.title,
        input.defaultProviderId ?? null,
        input.defaultModelId ?? null,
        input.systemPrompt ?? null,
      ]
    );
    return mapConversation(res.rows[0]);
  }

  async updateConversation(
    userId: string,
    conversationId: string,
    patch: {
      title?: string;
      isPinned?: boolean;
      defaultProviderId?: string | null;
      defaultModelId?: string | null;
      systemPrompt?: string | null;
    }
  ): Promise<ConversationRecord | null> {
    const existing = await this.getConversationById(userId, conversationId);
    if (!existing) return null;
    const res = await this.pool.query(
      `UPDATE conversations SET
         title = $3,
         is_pinned = $4,
         default_provider_id = $5,
         default_model_id = $6,
         system_prompt = $7,
         updated_at = NOW()
       WHERE id = $1 AND user_id = $2
       RETURNING *`,
      [
        conversationId,
        userId,
        patch.title ?? existing.title,
        patch.isPinned ?? existing.isPinned,
        patch.defaultProviderId !== undefined ? patch.defaultProviderId : existing.defaultProviderId,
        patch.defaultModelId !== undefined ? patch.defaultModelId : existing.defaultModelId,
        patch.systemPrompt !== undefined ? patch.systemPrompt : existing.systemPrompt,
      ]
    );
    return res.rows[0] ? mapConversation(res.rows[0]) : null;
  }

  async deleteConversation(userId: string, conversationId: string): Promise<boolean> {
    const res = await this.pool.query(`DELETE FROM conversations WHERE id = $1 AND user_id = $2`, [
      conversationId,
      userId,
    ]);
    return (res.rowCount ?? 0) > 0;
  }

  async listMessages(userId: string, conversationId: string): Promise<MessageRecord[]> {
    const res = await this.pool.query(
      `SELECT * FROM messages
       WHERE conversation_id = $1 AND user_id = $2
       ORDER BY sequence_num ASC, created_at ASC`,
      [conversationId, userId]
    );
    return res.rows.map(mapMessage);
  }

  async createMessage(input: CreateMessageInput): Promise<MessageRecord> {
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');
      const seqRes = await client.query<{ next_seq: number }>(
        `SELECT COALESCE(MAX(sequence_num), 0) + 1 AS next_seq FROM messages WHERE conversation_id = $1`,
        [input.conversationId]
      );
      const nextSeq = Number(seqRes.rows[0]?.next_seq ?? 1);
      const res = await client.query(
        `INSERT INTO messages (
           conversation_id, user_id, role, content, attachments_json,
           provider_id, provider_name, model_id, status, error_message,
           prompt_tokens, completion_tokens, total_tokens, latency_ms, sequence_num
         )
         VALUES ($1, $2, $3, $4, $5::jsonb, $6, $7, $8, $9, $10, $11, $12, $13, $14, $15)
         RETURNING *`,
        [
          input.conversationId,
          input.userId,
          input.role,
          input.content,
          JSON.stringify(input.attachments ?? []),
          input.providerId ?? null,
          input.providerName ?? null,
          input.modelId ?? null,
          input.status,
          input.errorMessage ?? null,
          input.promptTokens ?? null,
          input.completionTokens ?? null,
          input.totalTokens ?? null,
          input.latencyMs ?? null,
          nextSeq,
        ]
      );
      await client.query(`UPDATE conversations SET updated_at = NOW() WHERE id = $1 AND user_id = $2`, [
        input.conversationId,
        input.userId,
      ]);
      await client.query('COMMIT');
      return mapMessage(res.rows[0]);
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
    }
  }

  async updateMessage(
    userId: string,
    messageId: string,
    patch: {
      content?: string;
      status?: MessageStatus;
      errorMessage?: string | null;
      promptTokens?: number | null;
      completionTokens?: number | null;
      totalTokens?: number | null;
      latencyMs?: number | null;
    }
  ): Promise<MessageRecord | null> {
    const existingRes = await this.pool.query(`SELECT * FROM messages WHERE id = $1 AND user_id = $2 LIMIT 1`, [
      messageId,
      userId,
    ]);
    if (!existingRes.rows[0]) return null;
    const existing = mapMessage(existingRes.rows[0]);
    const res = await this.pool.query(
      `UPDATE messages SET
         content = $3,
         status = $4,
         error_message = $5,
         prompt_tokens = $6,
         completion_tokens = $7,
         total_tokens = $8,
         latency_ms = $9
       WHERE id = $1 AND user_id = $2
       RETURNING *`,
      [
        messageId,
        userId,
        patch.content ?? existing.content,
        patch.status ?? existing.status,
        patch.errorMessage !== undefined ? patch.errorMessage : existing.errorMessage,
        patch.promptTokens !== undefined ? patch.promptTokens : existing.promptTokens,
        patch.completionTokens !== undefined ? patch.completionTokens : existing.completionTokens,
        patch.totalTokens !== undefined ? patch.totalTokens : existing.totalTokens,
        patch.latencyMs !== undefined ? patch.latencyMs : existing.latencyMs,
      ]
    );
    await this.pool.query(`UPDATE conversations SET updated_at = NOW() WHERE id = $1 AND user_id = $2`, [
      existing.conversationId,
      userId,
    ]);
    return res.rows[0] ? mapMessage(res.rows[0]) : null;
  }

  async writeAuditLog(entry: AuditLogInput): Promise<void> {
    await this.pool.query(
      `INSERT INTO audit_logs (user_id, event_type, resource_type, resource_id, metadata_json, ip_address)
       VALUES ($1, $2, $3, $4, $5::jsonb, $6)`,
      [
        entry.userId,
        entry.eventType,
        entry.resourceType,
        entry.resourceId ?? null,
        JSON.stringify(entry.metadata ?? {}),
        entry.ipAddress ?? '',
      ]
    );
  }
}
