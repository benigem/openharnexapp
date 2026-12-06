export type ProviderType = 'OPENAI_COMPATIBLE' | 'ANTHROPIC' | 'GEMINI';
export type ProviderStatus = 'UNKNOWN' | 'CONNECTED' | 'ERROR';
export type MessageRole = 'system' | 'user' | 'assistant';
export type MessageStatus = 'streaming' | 'completed' | 'stopped' | 'error';
export type ThemeMode = 'SYSTEM' | 'DARK' | 'LIGHT';

export interface UserRecord {
  id: string;
  email: string;
  passwordHash: string;
  displayName: string;
  isActive: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface SessionRecord {
  id: string;
  userId: string;
  refreshTokenHash: string;
  deviceName: string;
  userAgent: string;
  ipAddress: string;
  expiresAt: string;
  revokedAt: string | null;
  createdAt: string;
  lastActiveAt: string;
}

export interface ProviderRecord {
  id: string;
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
  lastStatus: ProviderStatus;
  lastError: string | null;
  lastTestedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface PublicProviderDto {
  id: string;
  name: string;
  displayName: string;
  providerType: ProviderType;
  baseUrl: string;
  apiKeyHint: string;
  customHeaders: Record<string, string>;
  defaultParams: Record<string, unknown>;
  isEnabled: boolean;
  lastStatus: ProviderStatus;
  lastError: string | null;
  lastTestedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface AiModelRecord {
  id: string;
  userId: string;
  providerId: string;
  providerName?: string;
  modelId: string;
  displayName: string;
  isEnabled: boolean;
  isDefault: boolean;
  supportsStreaming: boolean;
  supportsVision: boolean;
  supportsTools: boolean;
  contextWindow: number | null;
  maxOutputTokens: number | null;
  source: 'DISCOVERED' | 'MANUAL';
  createdAt: string;
  updatedAt: string;
}

export interface ConversationRecord {
  id: string;
  userId: string;
  title: string;
  isPinned: boolean;
  defaultProviderId: string | null;
  defaultModelId: string | null;
  systemPrompt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface MessageAttachment {
  name: string;
  mimeType: string;
  textContent?: string;
  sizeBytes?: number;
}

export interface MessageRecord {
  id: string;
  conversationId: string;
  userId: string;
  role: MessageRole;
  content: string;
  attachments: MessageAttachment[];
  providerId: string | null;
  providerName: string | null;
  modelId: string | null;
  status: MessageStatus;
  errorMessage: string | null;
  promptTokens: number | null;
  completionTokens: number | null;
  totalTokens: number | null;
  latencyMs: number | null;
  sequenceNum: number;
  createdAt: string;
}

export interface UserSettingsRecord {
  userId: string;
  themeMode: ThemeMode;
  language: 'en' | 'fa';
  defaultSystemPrompt: string;
  temperature: number;
  maxContextMessages: number;
  streamResponses: boolean;
  updatedAt: string;
}

export interface AuditLogInput {
  userId: string | null;
  eventType: string;
  resourceType: string;
  resourceId?: string | null;
  metadata?: Record<string, unknown>;
  ipAddress?: string;
}
