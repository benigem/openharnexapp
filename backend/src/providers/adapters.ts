import { redactSecrets } from '../crypto/vault.ts';
import type { MessageAttachment, ProviderType } from '../types.ts';

export interface ProviderRequestContext {
  providerType: ProviderType;
  baseUrl: string;
  apiKey: string;
  customHeaders: Record<string, string>;
  defaultParams: Record<string, unknown>;
}

export interface DiscoveredModel {
  modelId: string;
  displayName: string;
  supportsStreaming: boolean;
  supportsVision: boolean;
  supportsTools: boolean;
  contextWindow: number | null;
  maxOutputTokens: number | null;
}

export interface ConnectionTestResult {
  ok: boolean;
  latencyMs: number;
  message: string;
  discoveredCount: number;
  httpStatus?: number;
}

export interface ChatTurnMessage {
  role: 'system' | 'user' | 'assistant';
  content: string;
  attachments?: MessageAttachment[];
}

export interface ChatCompletionRequest {
  modelId: string;
  messages: ChatTurnMessage[];
  temperature?: number;
  maxTokens?: number;
  stream: boolean;
}

export interface UsageStats {
  promptTokens: number | null;
  completionTokens: number | null;
  totalTokens: number | null;
}

export type StreamChunkCallback = (event: { type: 'delta'; text: string } | { type: 'usage'; usage: UsageStats }) => void;

export interface ProviderAdapter {
  testConnection(ctx: ProviderRequestContext, signal?: AbortSignal): Promise<ConnectionTestResult>;
  discoverModels(ctx: ProviderRequestContext, signal?: AbortSignal): Promise<DiscoveredModel[]>;
  streamChat(
    ctx: ProviderRequestContext,
    req: ChatCompletionRequest,
    onChunk: StreamChunkCallback,
    signal?: AbortSignal
  ): Promise<UsageStats>;
}

export function normalizeBaseUrl(baseUrl: string): string {
  return baseUrl.trim().replace(/\/+$/, '');
}

export function buildOpenAiEndpoint(baseUrl: string, suffix: string): string {
  const clean = normalizeBaseUrl(baseUrl)
    .replace(/\/chat\/completions$/i, '')
    .replace(/\/completions$/i, '')
    .replace(/\/models$/i, '')
    .replace(/\/+$/, '');
  if (/\/v\d+(?:beta)?(?:\/openai)?$/i.test(clean) || /\/openai$/i.test(clean)) {
    return `${clean}${suffix}`;
  }
  return `${clean}/v1${suffix}`;
}

export function buildAnthropicEndpoint(baseUrl: string, suffix: string): string {
  const clean = normalizeBaseUrl(baseUrl)
    .replace(/\/messages$/i, '')
    .replace(/\/models$/i, '')
    .replace(/\/+$/, '');
  return /\/v\d+$/i.test(clean) ? `${clean}${suffix}` : `${clean}/v1${suffix}`;
}

export function buildGeminiEndpoint(baseUrl: string, suffix: string): string {
  const clean = normalizeBaseUrl(baseUrl)
    .replace(/\/models$/i, '')
    .replace(/\/+$/, '');
  return /\/v\d+(?:beta)?$/i.test(clean) ? `${clean}${suffix}` : `${clean}/v1beta${suffix}`;
}

function formatMessageWithAttachments(msg: ChatTurnMessage): string {
  if (!msg.attachments || msg.attachments.length === 0) return msg.content;
  const attachmentBlocks = msg.attachments
    .filter((att) => att.textContent && att.textContent.trim().length > 0)
    .map((att) => `\n\n[Attached File: ${att.name} (${att.mimeType})]\n\`\`\`\n${att.textContent}\n\`\`\``)
    .join('');
  return `${msg.content}${attachmentBlocks}`;
}

async function parseErrorMessage(response: Response, apiKey: string): Promise<string> {
  const status = response.status;
  let bodyText = '';
  try {
    bodyText = await response.text();
    const json = JSON.parse(bodyText) as Record<string, unknown>;
    const errObj = json.error as Record<string, unknown> | string | undefined;
    if (typeof errObj === 'string') {
      return redactSecrets(`HTTP ${status}: ${errObj}`, [apiKey]);
    }
    if (errObj && typeof errObj === 'object' && typeof errObj.message === 'string') {
      return redactSecrets(`HTTP ${status}: ${errObj.message}`, [apiKey]);
    }
    if (typeof json.message === 'string') {
      return redactSecrets(`HTTP ${status}: ${json.message}`, [apiKey]);
    }
  } catch {
    // ignore JSON parse errors
  }
  const snippet = bodyText.slice(0, 240).trim();
  return redactSecrets(snippet ? `HTTP ${status}: ${snippet}` : `HTTP ${status} ${response.statusText}`, [apiKey]);
}

async function* iterateSseLines(body: ReadableStream<Uint8Array>): AsyncGenerator<string> {
  const reader = body.getReader();
  const decoder = new TextDecoder('utf-8');
  let buffer = '';
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      let newlineIdx = buffer.indexOf('\n');
      while (newlineIdx !== -1) {
        const line = buffer.slice(0, newlineIdx).replace(/\r$/, '');
        buffer = buffer.slice(newlineIdx + 1);
        yield line;
        newlineIdx = buffer.indexOf('\n');
      }
    }
    buffer += decoder.decode();
    if (buffer.length > 0) {
      yield buffer.replace(/\r$/, '');
    }
  } finally {
    reader.releaseLock();
  }
}

function inferCapabilities(modelId: string): { vision: boolean; tools: boolean } {
  const lower = modelId.toLowerCase();
  const vision =
    lower.includes('vision') ||
    lower.includes('gpt-4o') ||
    lower.includes('gpt-4.1') ||
    lower.includes('claude-3') ||
    lower.includes('claude-sonnet-4') ||
    lower.includes('claude-opus-4') ||
    lower.includes('gemini-1.5') ||
    lower.includes('gemini-2') ||
    lower.includes('gemini-3') ||
    lower.includes('pixtral') ||
    lower.includes('llava');
  const tools =
    !lower.includes('embed') &&
    !lower.includes('whisper') &&
    !lower.includes('tts') &&
    !lower.includes('dall-e');
  return { vision, tools };
}

class OpenAiCompatibleAdapter implements ProviderAdapter {
  private buildUrl(baseUrl: string, suffix: string): string {
    return buildOpenAiEndpoint(baseUrl, suffix);
  }

  private buildHeaders(ctx: ProviderRequestContext): Record<string, string> {
    return {
      Authorization: `Bearer ${ctx.apiKey}`,
      'Content-Type': 'application/json',
      ...ctx.customHeaders,
    };
  }

  async testConnection(ctx: ProviderRequestContext, signal?: AbortSignal): Promise<ConnectionTestResult> {
    const start = Date.now();
    try {
      const models = await this.discoverModels(ctx, signal);
      return {
        ok: true,
        latencyMs: Date.now() - start,
        message: `Connected (${models.length} models available)`,
        discoveredCount: models.length,
        httpStatus: 200,
      };
    } catch (err) {
      const msg = err instanceof Error ? err.message : 'Connection failed';
      return {
        ok: false,
        latencyMs: Date.now() - start,
        message: redactSecrets(msg, [ctx.apiKey]),
        discoveredCount: 0,
      };
    }
  }

  async discoverModels(ctx: ProviderRequestContext, signal?: AbortSignal): Promise<DiscoveredModel[]> {
    const url = this.buildUrl(ctx.baseUrl, '/models');
    const res = await fetch(url, {
      method: 'GET',
      headers: this.buildHeaders(ctx),
      signal: signal ?? AbortSignal.timeout(20_000),
    });
    if (!res.ok) {
      throw new Error(await parseErrorMessage(res, ctx.apiKey));
    }
    const payload = (await res.json()) as {
      data?: Array<{ id?: string; name?: string; context_length?: number }>;
      models?: Array<{ id?: string; name?: string; context_length?: number }>;
    };
    const list = Array.isArray(payload.data)
      ? payload.data
      : Array.isArray(payload.models)
        ? payload.models
        : [];
    return list
      .filter((m) => typeof m.id === 'string' && m.id.trim().length > 0)
      .map((m) => {
        const id = m.id!.trim();
        const caps = inferCapabilities(id);
        return {
          modelId: id,
          displayName: m.name?.trim() || id,
          supportsStreaming: true,
          supportsVision: caps.vision,
          supportsTools: caps.tools,
          contextWindow: typeof m.context_length === 'number' ? m.context_length : null,
          maxOutputTokens: null,
        };
      });
  }

  async streamChat(
    ctx: ProviderRequestContext,
    req: ChatCompletionRequest,
    onChunk: StreamChunkCallback,
    signal?: AbortSignal
  ): Promise<UsageStats> {
    const url = this.buildUrl(ctx.baseUrl, '/chat/completions');
    const isReasoningModel = /^(o1|o3|o4|deepseek-reasoner)/i.test(req.modelId);
    const buildPayload = (includeStreamOptions: boolean): Record<string, unknown> => {
      const body: Record<string, unknown> = {
        ...ctx.defaultParams,
        model: req.modelId,
        messages: req.messages.map((m) => ({
          role: m.role,
          content: formatMessageWithAttachments(m),
        })),
        stream: req.stream,
      };
      if (!isReasoningModel && typeof req.temperature === 'number') {
        body.temperature = req.temperature;
      }
      if (typeof req.maxTokens === 'number' && req.maxTokens > 0) {
        body.max_tokens = req.maxTokens;
      }
      if (includeStreamOptions) {
        body.stream_options = { include_usage: true };
      }
      return body;
    };

    const canSendStreamOptions = req.stream && !ctx.baseUrl.toLowerCase().includes('mistral.ai');
    let res = await fetch(url, {
      method: 'POST',
      headers: this.buildHeaders(ctx),
      body: JSON.stringify(buildPayload(canSendStreamOptions)),
      signal,
    });

    // Some OpenAI-compatible relays/proxies return HTTP 400/422 if stream_options is sent; retry once without it.
    if (!res.ok && canSendStreamOptions && (res.status === 400 || res.status === 422)) {
      await res.text().catch(() => '');
      res = await fetch(url, {
        method: 'POST',
        headers: this.buildHeaders(ctx),
        body: JSON.stringify(buildPayload(false)),
        signal,
      });
    }

    if (!res.ok) {
      throw new Error(await parseErrorMessage(res, ctx.apiKey));
    }

    const contentType = res.headers.get('content-type') ?? '';
    const usage: UsageStats = { promptTokens: null, completionTokens: null, totalTokens: null };

    if (!req.stream || contentType.includes('application/json')) {
      const json = (await res.json()) as {
        choices?: Array<{ message?: { content?: string }; text?: string }>;
        usage?: { prompt_tokens?: number; completion_tokens?: number; total_tokens?: number };
      };
      const text = json.choices?.[0]?.message?.content ?? json.choices?.[0]?.text ?? '';
      if (text) onChunk({ type: 'delta', text });
      if (json.usage) {
        usage.promptTokens = json.usage.prompt_tokens ?? null;
        usage.completionTokens = json.usage.completion_tokens ?? null;
        usage.totalTokens = json.usage.total_tokens ?? null;
        onChunk({ type: 'usage', usage });
      }
      return usage;
    }

    if (!res.body) {
      throw new Error('Upstream provider returned an empty response stream.');
    }

    for await (const line of iterateSseLines(res.body)) {
      const trimmed = line.trim();
      if (!trimmed || !trimmed.startsWith('data:')) continue;
      const dataStr = trimmed.slice(5).trim();
      if (dataStr === '[DONE]') break;
      try {
        const parsed = JSON.parse(dataStr) as {
          error?: { message?: string };
          choices?: Array<{ delta?: { content?: string | null; text?: string | null } }>;
          usage?: { prompt_tokens?: number; completion_tokens?: number; total_tokens?: number };
        };
        if (parsed.error?.message) {
          throw new Error(redactSecrets(parsed.error.message, [ctx.apiKey]));
        }
        const delta = parsed.choices?.[0]?.delta;
        const chunkText = delta?.content ?? delta?.text ?? '';
        if (chunkText) {
          onChunk({ type: 'delta', text: chunkText });
        }
        if (parsed.usage) {
          usage.promptTokens = parsed.usage.prompt_tokens ?? usage.promptTokens;
          usage.completionTokens = parsed.usage.completion_tokens ?? usage.completionTokens;
          usage.totalTokens = parsed.usage.total_tokens ?? usage.totalTokens;
          onChunk({ type: 'usage', usage });
        }
      } catch (err) {
        if (err instanceof SyntaxError) continue;
        throw err;
      }
    }
    return usage;
  }
}

class AnthropicAdapter implements ProviderAdapter {
  private buildUrl(baseUrl: string, suffix: string): string {
    return buildAnthropicEndpoint(baseUrl, suffix);
  }

  private buildHeaders(ctx: ProviderRequestContext): Record<string, string> {
    return {
      'x-api-key': ctx.apiKey,
      'anthropic-version': '2023-06-01',
      'content-type': 'application/json',
      ...ctx.customHeaders,
    };
  }

  async testConnection(ctx: ProviderRequestContext, signal?: AbortSignal): Promise<ConnectionTestResult> {
    const start = Date.now();
    try {
      const models = await this.discoverModels(ctx, signal);
      return {
        ok: true,
        latencyMs: Date.now() - start,
        message: `Connected to Anthropic (${models.length} models)`,
        discoveredCount: models.length,
        httpStatus: 200,
      };
    } catch (err) {
      return {
        ok: false,
        latencyMs: Date.now() - start,
        message: redactSecrets(err instanceof Error ? err.message : 'Anthropic connection failed', [ctx.apiKey]),
        discoveredCount: 0,
      };
    }
  }

  async discoverModels(ctx: ProviderRequestContext, signal?: AbortSignal): Promise<DiscoveredModel[]> {
    const url = this.buildUrl(ctx.baseUrl, '/models');
    const res = await fetch(url, {
      method: 'GET',
      headers: this.buildHeaders(ctx),
      signal: signal ?? AbortSignal.timeout(20_000),
    });
    if (!res.ok) {
      throw new Error(await parseErrorMessage(res, ctx.apiKey));
    }
    const json = (await res.json()) as { data?: Array<{ id?: string; display_name?: string }> };
    const list = Array.isArray(json.data) ? json.data : [];
    return list
      .filter((m) => typeof m.id === 'string')
      .map((m) => {
        const id = m.id!;
        const caps = inferCapabilities(id);
        return {
          modelId: id,
          displayName: m.display_name || id,
          supportsStreaming: true,
          supportsVision: caps.vision,
          supportsTools: caps.tools,
          contextWindow: 200_000,
          maxOutputTokens: 8192,
        };
      });
  }

  async streamChat(
    ctx: ProviderRequestContext,
    req: ChatCompletionRequest,
    onChunk: StreamChunkCallback,
    signal?: AbortSignal
  ): Promise<UsageStats> {
    const url = this.buildUrl(ctx.baseUrl, '/messages');
    const systemParts = req.messages.filter((m) => m.role === 'system').map((m) => m.content.trim()).filter(Boolean);
    const nonSystem = req.messages
      .filter((m) => m.role !== 'system')
      .map((m) => ({ role: m.role as 'user' | 'assistant', content: formatMessageWithAttachments(m) }));

    const body: Record<string, unknown> = {
      ...ctx.defaultParams,
      model: req.modelId,
      max_tokens: req.maxTokens ?? 4096,
      messages: nonSystem,
      stream: req.stream,
    };
    if (systemParts.length > 0) {
      body.system = systemParts.join('\n\n');
    }
    if (typeof req.temperature === 'number') {
      body.temperature = req.temperature;
    }

    const res = await fetch(url, {
      method: 'POST',
      headers: this.buildHeaders(ctx),
      body: JSON.stringify(body),
      signal,
    });

    if (!res.ok) {
      throw new Error(await parseErrorMessage(res, ctx.apiKey));
    }

    const usage: UsageStats = { promptTokens: null, completionTokens: null, totalTokens: null };
    const contentType = res.headers.get('content-type') ?? '';

    if (!req.stream || contentType.includes('application/json')) {
      const json = (await res.json()) as {
        content?: Array<{ type?: string; text?: string }>;
        usage?: { input_tokens?: number; output_tokens?: number };
      };
      const text = (json.content ?? []).filter((c) => c.type === 'text').map((c) => c.text ?? '').join('');
      if (text) onChunk({ type: 'delta', text });
      if (json.usage) {
        usage.promptTokens = json.usage.input_tokens ?? null;
        usage.completionTokens = json.usage.output_tokens ?? null;
        usage.totalTokens =
          usage.promptTokens !== null && usage.completionTokens !== null
            ? usage.promptTokens + usage.completionTokens
            : null;
        onChunk({ type: 'usage', usage });
      }
      return usage;
    }

    if (!res.body) throw new Error('Anthropic returned an empty stream.');

    for await (const line of iterateSseLines(res.body)) {
      const trimmed = line.trim();
      if (!trimmed.startsWith('data:')) continue;
      const dataStr = trimmed.slice(5).trim();
      if (!dataStr || dataStr === '[DONE]') continue;
      try {
        const parsed = JSON.parse(dataStr) as {
          type?: string;
          delta?: { type?: string; text?: string };
          message?: { usage?: { input_tokens?: number; output_tokens?: number } };
          usage?: { input_tokens?: number; output_tokens?: number };
          error?: { message?: string };
        };
        if (parsed.type === 'error' || parsed.error) {
          throw new Error(redactSecrets(parsed.error?.message ?? 'Anthropic stream error', [ctx.apiKey]));
        }
        if (parsed.type === 'message_start' && parsed.message?.usage) {
          usage.promptTokens = parsed.message.usage.input_tokens ?? usage.promptTokens;
        }
        if (parsed.type === 'content_block_delta' && parsed.delta?.text) {
          onChunk({ type: 'delta', text: parsed.delta.text });
        }
        if (parsed.type === 'message_delta' && parsed.usage) {
          usage.completionTokens = parsed.usage.output_tokens ?? usage.completionTokens;
          if (usage.promptTokens !== null && usage.completionTokens !== null) {
            usage.totalTokens = usage.promptTokens + usage.completionTokens;
          }
          onChunk({ type: 'usage', usage });
        }
      } catch (err) {
        if (err instanceof SyntaxError) continue;
        throw err;
      }
    }
    return usage;
  }
}

class GeminiAdapter implements ProviderAdapter {
  private buildUrl(baseUrl: string, path: string): string {
    return buildGeminiEndpoint(baseUrl, path);
  }

  private buildHeaders(ctx: ProviderRequestContext): Record<string, string> {
    return {
      'x-goog-api-key': ctx.apiKey,
      'Content-Type': 'application/json',
      ...ctx.customHeaders,
    };
  }

  async testConnection(ctx: ProviderRequestContext, signal?: AbortSignal): Promise<ConnectionTestResult> {
    const start = Date.now();
    try {
      const models = await this.discoverModels(ctx, signal);
      return {
        ok: true,
        latencyMs: Date.now() - start,
        message: `Connected to Gemini (${models.length} models)`,
        discoveredCount: models.length,
        httpStatus: 200,
      };
    } catch (err) {
      return {
        ok: false,
        latencyMs: Date.now() - start,
        message: redactSecrets(err instanceof Error ? err.message : 'Gemini connection failed', [ctx.apiKey]),
        discoveredCount: 0,
      };
    }
  }

  async discoverModels(ctx: ProviderRequestContext, signal?: AbortSignal): Promise<DiscoveredModel[]> {
    const url = this.buildUrl(ctx.baseUrl, '/models?pageSize=100');
    const res = await fetch(url, {
      method: 'GET',
      headers: this.buildHeaders(ctx),
      signal: signal ?? AbortSignal.timeout(20_000),
    });
    if (!res.ok) {
      throw new Error(await parseErrorMessage(res, ctx.apiKey));
    }
    const json = (await res.json()) as {
      models?: Array<{
        name?: string;
        displayName?: string;
        supportedGenerationMethods?: string[];
        inputTokenLimit?: number;
        outputTokenLimit?: number;
      }>;
    };
    const list = Array.isArray(json.models) ? json.models : [];
    return list
      .filter((m) => (m.supportedGenerationMethods ?? ['generateContent']).includes('generateContent'))
      .map((m) => {
        const modelId = (m.name ?? '').replace(/^models\//, '');
        const caps = inferCapabilities(modelId);
        return {
          modelId,
          displayName: m.displayName?.trim() || modelId,
          supportsStreaming: true,
          supportsVision: caps.vision,
          supportsTools: caps.tools,
          contextWindow: typeof m.inputTokenLimit === 'number' ? m.inputTokenLimit : null,
          maxOutputTokens: typeof m.outputTokenLimit === 'number' ? m.outputTokenLimit : null,
        };
      })
      .filter((m) => m.modelId.length > 0);
  }

  async streamChat(
    ctx: ProviderRequestContext,
    req: ChatCompletionRequest,
    onChunk: StreamChunkCallback,
    signal?: AbortSignal
  ): Promise<UsageStats> {
    const cleanModel = req.modelId.replace(/^models\//, '');
    const action = req.stream ? `streamGenerateContent?alt=sse` : `generateContent`;
    const url = this.buildUrl(ctx.baseUrl, `/models/${encodeURIComponent(cleanModel)}:${action}`);

    const systemParts = req.messages.filter((m) => m.role === 'system').map((m) => m.content.trim()).filter(Boolean);
    const contents = req.messages
      .filter((m) => m.role !== 'system')
      .map((m) => ({
        role: m.role === 'assistant' ? 'model' : 'user',
        parts: [{ text: formatMessageWithAttachments(m) }],
      }));

    const generationConfig: Record<string, unknown> = {};
    if (typeof req.temperature === 'number') generationConfig.temperature = req.temperature;
    if (typeof req.maxTokens === 'number' && req.maxTokens > 0) generationConfig.maxOutputTokens = req.maxTokens;

    const body: Record<string, unknown> = {
      contents,
      ...(Object.keys(generationConfig).length > 0 ? { generationConfig } : {}),
      ...(systemParts.length > 0
        ? { systemInstruction: { parts: [{ text: systemParts.join('\n\n') }] } }
        : {}),
    };

    const res = await fetch(url, {
      method: 'POST',
      headers: this.buildHeaders(ctx),
      body: JSON.stringify(body),
      signal,
    });
    if (!res.ok) {
      throw new Error(await parseErrorMessage(res, ctx.apiKey));
    }

    const usage: UsageStats = { promptTokens: null, completionTokens: null, totalTokens: null };
    const contentType = res.headers.get('content-type') ?? '';

    const processChunk = (json: {
      candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
      usageMetadata?: { promptTokenCount?: number; candidatesTokenCount?: number; totalTokenCount?: number };
    }) => {
      const text = (json.candidates?.[0]?.content?.parts ?? []).map((p) => p.text ?? '').join('');
      if (text) onChunk({ type: 'delta', text });
      if (json.usageMetadata) {
        usage.promptTokens = json.usageMetadata.promptTokenCount ?? usage.promptTokens;
        usage.completionTokens = json.usageMetadata.candidatesTokenCount ?? usage.completionTokens;
        usage.totalTokens = json.usageMetadata.totalTokenCount ?? usage.totalTokens;
        onChunk({ type: 'usage', usage });
      }
    };

    if (!req.stream || contentType.includes('application/json')) {
      const json = (await res.json()) as Parameters<typeof processChunk>[0];
      processChunk(json);
      return usage;
    }

    if (!res.body) throw new Error('Gemini returned an empty stream.');

    for await (const line of iterateSseLines(res.body)) {
      const trimmed = line.trim();
      if (!trimmed.startsWith('data:')) continue;
      const dataStr = trimmed.slice(5).trim();
      if (!dataStr || dataStr === '[DONE]') continue;
      try {
        processChunk(JSON.parse(dataStr) as Parameters<typeof processChunk>[0]);
      } catch {
        // skip partial/non-json chunk
      }
    }
    return usage;
  }
}

const openAiAdapter = new OpenAiCompatibleAdapter();
const anthropicAdapter = new AnthropicAdapter();
const geminiAdapter = new GeminiAdapter();

export function getProviderAdapter(providerType: ProviderType): ProviderAdapter {
  switch (providerType) {
    case 'ANTHROPIC':
      return anthropicAdapter;
    case 'GEMINI':
      return geminiAdapter;
    case 'OPENAI_COMPATIBLE':
    default:
      return openAiAdapter;
  }
}
