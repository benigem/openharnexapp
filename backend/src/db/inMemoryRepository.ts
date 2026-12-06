import crypto from 'node:crypto';
import type {
  AiModelRecord,
  AuditLogInput,
  ConversationRecord,
  MessageRecord,
  MessageStatus,
  ProviderRecord,
  ProviderStatus,
  SessionRecord,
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

export class InMemoryRepository implements DatabaseRepository {
  private users = new Map<string, UserRecord>();
  private sessions = new Map<string, SessionRecord>();
  private settings = new Map<string, UserSettingsRecord>();
  private providers = new Map<string, ProviderRecord>();
  private models = new Map<string, AiModelRecord>();
  private conversations = new Map<string, ConversationRecord>();
  private messages = new Map<string, MessageRecord>();
  public auditLogs: AuditLogInput[] = [];

  async createUser(email: string, passwordHash: string, displayName: string): Promise<UserRecord> {
    const normalized = email.toLowerCase().trim();
    for (const u of this.users.values()) {
      if (u.email.toLowerCase() === normalized) {
        const err = new Error('Email already exists') as Error & { code?: string };
        err.code = '23505';
        throw err;
      }
    }
    const now = new Date().toISOString();
    const user: UserRecord = {
      id: crypto.randomUUID(),
      email: normalized,
      passwordHash,
      displayName: displayName.trim(),
      isActive: true,
      createdAt: now,
      updatedAt: now,
    };
    this.users.set(user.id, user);
    await this.getSettings(user.id);
    return { ...user };
  }

  async findUserByEmail(email: string): Promise<UserRecord | null> {
    const normalized = email.toLowerCase().trim();
    for (const u of this.users.values()) {
      if (u.email.toLowerCase() === normalized) return { ...u };
    }
    return null;
  }

  async findUserById(userId: string): Promise<UserRecord | null> {
    const u = this.users.get(userId);
    return u ? { ...u } : null;
  }

  async updateUserDisplayName(userId: string, displayName: string): Promise<UserRecord | null> {
    const u = this.users.get(userId);
    if (!u) return null;
    u.displayName = displayName.trim();
    u.updatedAt = new Date().toISOString();
    return { ...u };
  }

  async updateUserPassword(userId: string, passwordHash: string): Promise<void> {
    const u = this.users.get(userId);
    if (u) {
      u.passwordHash = passwordHash;
      u.updatedAt = new Date().toISOString();
    }
  }

  async createSession(input: {
    userId: string;
    refreshTokenHash: string;
    deviceName: string;
    userAgent: string;
    ipAddress: string;
    expiresAt: string;
  }): Promise<SessionRecord> {
    const now = new Date().toISOString();
    const session: SessionRecord = {
      id: crypto.randomUUID(),
      userId: input.userId,
      refreshTokenHash: input.refreshTokenHash,
      deviceName: input.deviceName,
      userAgent: input.userAgent,
      ipAddress: input.ipAddress,
      expiresAt: input.expiresAt,
      revokedAt: null,
      createdAt: now,
      lastActiveAt: now,
    };
    this.sessions.set(session.id, session);
    return { ...session };
  }

  async findSessionById(sessionId: string): Promise<SessionRecord | null> {
    const s = this.sessions.get(sessionId);
    return s ? { ...s } : null;
  }

  async findSessionByRefreshHash(refreshTokenHash: string): Promise<SessionRecord | null> {
    for (const s of this.sessions.values()) {
      if (s.refreshTokenHash === refreshTokenHash) return { ...s };
    }
    return null;
  }

  async rotateSessionRefreshToken(sessionId: string, newHash: string, newExpiresAt: string): Promise<void> {
    const s = this.sessions.get(sessionId);
    if (s && !s.revokedAt) {
      s.refreshTokenHash = newHash;
      s.expiresAt = newExpiresAt;
      s.lastActiveAt = new Date().toISOString();
    }
  }

  async touchSession(sessionId: string): Promise<void> {
    const s = this.sessions.get(sessionId);
    if (s) s.lastActiveAt = new Date().toISOString();
  }

  async listSessionsForUser(userId: string): Promise<SessionRecord[]> {
    return Array.from(this.sessions.values())
      .filter((s) => s.userId === userId && !s.revokedAt)
      .sort((a, b) => b.lastActiveAt.localeCompare(a.lastActiveAt))
      .map((s) => ({ ...s }));
  }

  async revokeSession(userId: string, sessionId: string): Promise<boolean> {
    const s = this.sessions.get(sessionId);
    if (!s || s.userId !== userId || s.revokedAt) return false;
    s.revokedAt = new Date().toISOString();
    return true;
  }

  async revokeAllUserSessions(userId: string): Promise<void> {
    const now = new Date().toISOString();
    for (const s of this.sessions.values()) {
      if (s.userId === userId && !s.revokedAt) {
        s.revokedAt = now;
      }
    }
  }

  async getSettings(userId: string): Promise<UserSettingsRecord> {
    let s = this.settings.get(userId);
    if (!s) {
      s = {
        userId,
        themeMode: 'SYSTEM',
        language: 'en',
        defaultSystemPrompt: '',
        temperature: 0.7,
        maxContextMessages: 24,
        streamResponses: true,
        updatedAt: new Date().toISOString(),
      };
      this.settings.set(userId, s);
    }
    return { ...s };
  }

  async upsertSettings(
    userId: string,
    patch: Partial<Omit<UserSettingsRecord, 'userId' | 'updatedAt'>>
  ): Promise<UserSettingsRecord> {
    const cur = await this.getSettings(userId);
    const next: UserSettingsRecord = {
      ...cur,
      ...patch,
      userId,
      updatedAt: new Date().toISOString(),
    };
    this.settings.set(userId, next);
    return { ...next };
  }

  async listProviders(userId: string): Promise<ProviderRecord[]> {
    return Array.from(this.providers.values())
      .filter((p) => p.userId === userId)
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
      .map((p) => ({ ...p }));
  }

  async getProviderById(userId: string, providerId: string): Promise<ProviderRecord | null> {
    const p = this.providers.get(providerId);
    return p && p.userId === userId ? { ...p } : null;
  }

  async createProvider(input: CreateProviderInput): Promise<ProviderRecord> {
    const now = new Date().toISOString();
    const record: ProviderRecord = {
      id: crypto.randomUUID(),
      userId: input.userId,
      name: input.name,
      displayName: input.displayName,
      providerType: input.providerType,
      baseUrl: input.baseUrl,
      apiKeyEncrypted: input.apiKeyEncrypted,
      apiKeyIv: input.apiKeyIv,
      apiKeyTag: input.apiKeyTag,
      apiKeyHint: input.apiKeyHint,
      customHeaders: { ...input.customHeaders },
      defaultParams: { ...input.defaultParams },
      isEnabled: input.isEnabled,
      lastStatus: 'UNKNOWN',
      lastError: null,
      lastTestedAt: null,
      createdAt: now,
      updatedAt: now,
    };
    this.providers.set(record.id, record);
    return { ...record };
  }

  async updateProvider(
    userId: string,
    providerId: string,
    patch: UpdateProviderInput
  ): Promise<ProviderRecord | null> {
    const p = this.providers.get(providerId);
    if (!p || p.userId !== userId) return null;
    const updated: ProviderRecord = {
      ...p,
      ...patch,
      customHeaders: patch.customHeaders ? { ...patch.customHeaders } : p.customHeaders,
      defaultParams: patch.defaultParams ? { ...patch.defaultParams } : p.defaultParams,
      updatedAt: new Date().toISOString(),
    };
    this.providers.set(providerId, updated);
    return { ...updated };
  }

  async updateProviderStatus(
    userId: string,
    providerId: string,
    status: ProviderStatus,
    error: string | null
  ): Promise<void> {
    const p = this.providers.get(providerId);
    if (p && p.userId === userId) {
      p.lastStatus = status;
      p.lastError = error;
      p.lastTestedAt = new Date().toISOString();
      p.updatedAt = p.lastTestedAt;
    }
  }

  async deleteProvider(userId: string, providerId: string): Promise<boolean> {
    const p = this.providers.get(providerId);
    if (!p || p.userId !== userId) return false;
    this.providers.delete(providerId);
    for (const [mid, m] of this.models.entries()) {
      if (m.providerId === providerId) this.models.delete(mid);
    }
    return true;
  }

  async listModels(userId: string, providerId?: string): Promise<AiModelRecord[]> {
    return Array.from(this.models.values())
      .filter((m) => m.userId === userId && (!providerId || m.providerId === providerId))
      .map((m) => ({
        ...m,
        providerName: this.providers.get(m.providerId)?.displayName,
      }))
      .sort((a, b) => Number(b.isDefault) - Number(a.isDefault) || a.displayName.localeCompare(b.displayName));
  }

  async getModelById(userId: string, id: string): Promise<AiModelRecord | null> {
    const m = this.models.get(id);
    if (!m || m.userId !== userId) return null;
    return { ...m, providerName: this.providers.get(m.providerId)?.displayName };
  }

  async findModelByProviderAndModelId(
    userId: string,
    providerId: string,
    modelId: string
  ): Promise<AiModelRecord | null> {
    for (const m of this.models.values()) {
      if (m.userId === userId && m.providerId === providerId && m.modelId === modelId) {
        return { ...m, providerName: this.providers.get(m.providerId)?.displayName };
      }
    }
    return null;
  }

  async upsertModel(input: UpsertModelInput): Promise<AiModelRecord> {
    if (input.isDefault) {
      for (const m of this.models.values()) {
        if (m.userId === input.userId) m.isDefault = false;
      }
    }
    const existing = await this.findModelByProviderAndModelId(input.userId, input.providerId, input.modelId);
    const now = new Date().toISOString();
    if (existing) {
      const m = this.models.get(existing.id)!;
      m.displayName = input.displayName;
      m.supportsStreaming = input.supportsStreaming;
      m.supportsVision = input.supportsVision;
      m.supportsTools = input.supportsTools;
      m.contextWindow = input.contextWindow ?? m.contextWindow;
      m.maxOutputTokens = input.maxOutputTokens ?? m.maxOutputTokens;
      if (input.isDefault) m.isDefault = true;
      m.updatedAt = now;
      return { ...m, providerName: this.providers.get(m.providerId)?.displayName };
    }
    const record: AiModelRecord = {
      id: crypto.randomUUID(),
      userId: input.userId,
      providerId: input.providerId,
      modelId: input.modelId,
      displayName: input.displayName,
      isEnabled: input.isEnabled,
      isDefault: Boolean(input.isDefault),
      supportsStreaming: input.supportsStreaming,
      supportsVision: input.supportsVision,
      supportsTools: input.supportsTools,
      contextWindow: input.contextWindow,
      maxOutputTokens: input.maxOutputTokens,
      source: input.source,
      createdAt: now,
      updatedAt: now,
    };
    this.models.set(record.id, record);
    return { ...record, providerName: this.providers.get(record.providerId)?.displayName };
  }

  async updateModel(
    userId: string,
    id: string,
    patch: { isEnabled?: boolean; isDefault?: boolean; displayName?: string }
  ): Promise<AiModelRecord | null> {
    const m = this.models.get(id);
    if (!m || m.userId !== userId) return null;
    if (patch.isDefault === true) {
      for (const other of this.models.values()) {
        if (other.userId === userId) other.isDefault = false;
      }
    }
    if (patch.isEnabled !== undefined) m.isEnabled = patch.isEnabled;
    if (patch.isDefault !== undefined) m.isDefault = patch.isDefault;
    if (patch.displayName !== undefined) m.displayName = patch.displayName;
    m.updatedAt = new Date().toISOString();
    return { ...m, providerName: this.providers.get(m.providerId)?.displayName };
  }

  async deleteModel(userId: string, id: string): Promise<boolean> {
    const m = this.models.get(id);
    if (!m || m.userId !== userId) return false;
    this.models.delete(id);
    return true;
  }

  async listConversations(userId: string, search?: string): Promise<ConversationRecord[]> {
    const q = search?.trim().toLowerCase();
    return Array.from(this.conversations.values())
      .filter((c) => {
        if (c.userId !== userId) return false;
        if (!q) return true;
        if (c.title.toLowerCase().includes(q)) return true;
        for (const m of this.messages.values()) {
          if (m.conversationId === c.id && m.content.toLowerCase().includes(q)) return true;
        }
        return false;
      })
      .sort((a, b) => Number(b.isPinned) - Number(a.isPinned) || b.updatedAt.localeCompare(a.updatedAt))
      .map((c) => ({ ...c }));
  }

  async getConversationById(userId: string, conversationId: string): Promise<ConversationRecord | null> {
    const c = this.conversations.get(conversationId);
    return c && c.userId === userId ? { ...c } : null;
  }

  async createConversation(input: {
    userId: string;
    title: string;
    defaultProviderId?: string | null;
    defaultModelId?: string | null;
    systemPrompt?: string | null;
  }): Promise<ConversationRecord> {
    const now = new Date().toISOString();
    const c: ConversationRecord = {
      id: crypto.randomUUID(),
      userId: input.userId,
      title: input.title,
      isPinned: false,
      defaultProviderId: input.defaultProviderId ?? null,
      defaultModelId: input.defaultModelId ?? null,
      systemPrompt: input.systemPrompt ?? null,
      createdAt: now,
      updatedAt: now,
    };
    this.conversations.set(c.id, c);
    return { ...c };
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
    const c = this.conversations.get(conversationId);
    if (!c || c.userId !== userId) return null;
    const updated: ConversationRecord = {
      ...c,
      ...patch,
      updatedAt: new Date().toISOString(),
    };
    this.conversations.set(conversationId, updated);
    return { ...updated };
  }

  async deleteConversation(userId: string, conversationId: string): Promise<boolean> {
    const c = this.conversations.get(conversationId);
    if (!c || c.userId !== userId) return false;
    this.conversations.delete(conversationId);
    for (const [mid, m] of this.messages.entries()) {
      if (m.conversationId === conversationId) this.messages.delete(mid);
    }
    return true;
  }

  async listMessages(userId: string, conversationId: string): Promise<MessageRecord[]> {
    return Array.from(this.messages.values())
      .filter((m) => m.conversationId === conversationId && m.userId === userId)
      .sort((a, b) => a.sequenceNum - b.sequenceNum)
      .map((m) => ({ ...m }));
  }

  async createMessage(input: CreateMessageInput): Promise<MessageRecord> {
    const existing = await this.listMessages(input.userId, input.conversationId);
    const nextSeq = (existing[existing.length - 1]?.sequenceNum ?? 0) + 1;
    const now = new Date().toISOString();
    const m: MessageRecord = {
      id: crypto.randomUUID(),
      conversationId: input.conversationId,
      userId: input.userId,
      role: input.role,
      content: input.content,
      attachments: input.attachments ?? [],
      providerId: input.providerId ?? null,
      providerName: input.providerName ?? null,
      modelId: input.modelId ?? null,
      status: input.status,
      errorMessage: input.errorMessage ?? null,
      promptTokens: input.promptTokens ?? null,
      completionTokens: input.completionTokens ?? null,
      totalTokens: input.totalTokens ?? null,
      latencyMs: input.latencyMs ?? null,
      sequenceNum: nextSeq,
      createdAt: now,
    };
    this.messages.set(m.id, m);
    const conv = this.conversations.get(input.conversationId);
    if (conv) conv.updatedAt = now;
    return { ...m };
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
    const m = this.messages.get(messageId);
    if (!m || m.userId !== userId) return null;
    const updated: MessageRecord = { ...m, ...patch };
    this.messages.set(messageId, updated);
    const conv = this.conversations.get(m.conversationId);
    if (conv) conv.updatedAt = new Date().toISOString();
    return { ...updated };
  }

  async writeAuditLog(entry: AuditLogInput): Promise<void> {
    this.auditLogs.push(entry);
  }
}
