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
  UserRecord,
  UserSettingsRecord,
} from '../types.ts';

export interface CreateProviderInput {
  userId: string;
  name: string;
  displayName: string;
  providerType: ProviderType;
  baseUrl: string;
  apiKeyEncrypted: string;
  apiKeyIv: string;
  apiKeyTag: string;
  apiKeyHint: string;
  customHeaders: Record<string, string>;
  defaultParams: Record<string, unknown>;
  isEnabled: boolean;
}

export interface UpdateProviderInput {
  name?: string;
  displayName?: string;
  providerType?: ProviderType;
  baseUrl?: string;
  apiKeyEncrypted?: string;
  apiKeyIv?: string;
  apiKeyTag?: string;
  apiKeyHint?: string;
  customHeaders?: Record<string, string>;
  defaultParams?: Record<string, unknown>;
  isEnabled?: boolean;
}

export interface UpsertModelInput {
  userId: string;
  providerId: string;
  modelId: string;
  displayName: string;
  isEnabled: boolean;
  isDefault?: boolean;
  supportsStreaming: boolean;
  supportsVision: boolean;
  supportsTools: boolean;
  contextWindow: number | null;
  maxOutputTokens: number | null;
  source: 'DISCOVERED' | 'MANUAL';
}

export interface CreateMessageInput {
  conversationId: string;
  userId: string;
  role: MessageRole;
  content: string;
  attachments?: MessageAttachment[];
  providerId?: string | null;
  providerName?: string | null;
  modelId?: string | null;
  status: MessageStatus;
  errorMessage?: string | null;
  promptTokens?: number | null;
  completionTokens?: number | null;
  totalTokens?: number | null;
  latencyMs?: number | null;
}

export interface DatabaseRepository {
  // Users
  createUser(email: string, passwordHash: string, displayName: string): Promise<UserRecord>;
  findUserByEmail(email: string): Promise<UserRecord | null>;
  findUserById(userId: string): Promise<UserRecord | null>;
  updateUserDisplayName(userId: string, displayName: string): Promise<UserRecord | null>;
  updateUserPassword(userId: string, passwordHash: string): Promise<void>;

  // Sessions
  createSession(input: {
    userId: string;
    refreshTokenHash: string;
    deviceName: string;
    userAgent: string;
    ipAddress: string;
    expiresAt: string;
  }): Promise<SessionRecord>;
  findSessionById(sessionId: string): Promise<SessionRecord | null>;
  findSessionByRefreshHash(refreshTokenHash: string): Promise<SessionRecord | null>;
  rotateSessionRefreshToken(sessionId: string, newHash: string, newExpiresAt: string): Promise<void>;
  touchSession(sessionId: string): Promise<void>;
  listSessionsForUser(userId: string): Promise<SessionRecord[]>;
  revokeSession(userId: string, sessionId: string): Promise<boolean>;
  revokeAllUserSessions(userId: string): Promise<void>;

  // Settings
  getSettings(userId: string): Promise<UserSettingsRecord>;
  upsertSettings(
    userId: string,
    patch: Partial<Omit<UserSettingsRecord, 'userId' | 'updatedAt'>>
  ): Promise<UserSettingsRecord>;

  // Providers
  listProviders(userId: string): Promise<ProviderRecord[]>;
  getProviderById(userId: string, providerId: string): Promise<ProviderRecord | null>;
  createProvider(input: CreateProviderInput): Promise<ProviderRecord>;
  updateProvider(
    userId: string,
    providerId: string,
    patch: UpdateProviderInput
  ): Promise<ProviderRecord | null>;
  updateProviderStatus(
    userId: string,
    providerId: string,
    status: ProviderStatus,
    error: string | null
  ): Promise<void>;
  deleteProvider(userId: string, providerId: string): Promise<boolean>;

  // Models
  listModels(userId: string, providerId?: string): Promise<AiModelRecord[]>;
  getModelById(userId: string, id: string): Promise<AiModelRecord | null>;
  findModelByProviderAndModelId(
    userId: string,
    providerId: string,
    modelId: string
  ): Promise<AiModelRecord | null>;
  upsertModel(input: UpsertModelInput): Promise<AiModelRecord>;
  updateModel(
    userId: string,
    id: string,
    patch: { isEnabled?: boolean; isDefault?: boolean; displayName?: string }
  ): Promise<AiModelRecord | null>;
  deleteModel(userId: string, id: string): Promise<boolean>;

  // Conversations & Messages
  listConversations(userId: string, search?: string): Promise<ConversationRecord[]>;
  getConversationById(userId: string, conversationId: string): Promise<ConversationRecord | null>;
  createConversation(input: {
    userId: string;
    title: string;
    defaultProviderId?: string | null;
    defaultModelId?: string | null;
    systemPrompt?: string | null;
  }): Promise<ConversationRecord>;
  updateConversation(
    userId: string,
    conversationId: string,
    patch: {
      title?: string;
      isPinned?: boolean;
      defaultProviderId?: string | null;
      defaultModelId?: string | null;
      systemPrompt?: string | null;
    }
  ): Promise<ConversationRecord | null>;
  deleteConversation(userId: string, conversationId: string): Promise<boolean>;

  listMessages(userId: string, conversationId: string): Promise<MessageRecord[]>;
  createMessage(input: CreateMessageInput): Promise<MessageRecord>;
  updateMessage(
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
  ): Promise<MessageRecord | null>;

  // Audit
  writeAuditLog(entry: AuditLogInput): Promise<void>;
}
