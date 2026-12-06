import assert from 'node:assert/strict';
import http from 'node:http';
import test from 'node:test';
import { getProviderAdapter } from '../src/providers/adapters.ts';

async function withMockUpstream(
  handler: (req: http.IncomingMessage, res: http.ServerResponse, body: string) => void,
  fn: (baseUrl: string) => Promise<void>
): Promise<void> {
  const server = http.createServer(async (req, res) => {
    const chunks: Buffer[] = [];
    for await (const chunk of req) chunks.push(Buffer.from(chunk));
    handler(req, res, Buffer.concat(chunks).toString('utf8'));
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address();
  assert.ok(addr && typeof addr === 'object');
  try {
    await fn(`http://127.0.0.1:${addr.port}`);
  } finally {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  }
}

test('OpenAI-compatible adapter tests connection, discovers models, and streams SSE deltas', async () => {
  await withMockUpstream((req, res, body) => {
    if (req.headers.authorization !== 'Bearer sk-test-openai-key') {
      res.writeHead(401, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ error: { message: 'Incorrect API key sk-test-openai-key provided' } }));
      return;
    }
    if (req.method === 'GET' && req.url === '/v1/models') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ data: [{ id: 'gpt-4o', context_length: 128000 }, { id: 'gpt-4o-mini' }] }));
      return;
    }
    if (req.method === 'POST' && req.url === '/v1/chat/completions') {
      const parsed = JSON.parse(body) as { model: string; messages: unknown[] };
      assert.equal(parsed.model, 'gpt-4o');
      res.writeHead(200, { 'Content-Type': 'text/event-stream' });
      res.write('data: {"choices":[{"delta":{"content":"Hello "}}]}\n\n');
      res.write('data: {"choices":[{"delta":{"content":"OpenHarnex"}}]}\n\n');
      res.write('data: {"choices":[],"usage":{"prompt_tokens":12,"completion_tokens":4,"total_tokens":16}}\n\n');
      res.write('data: [DONE]\n\n');
      res.end();
      return;
    }
    res.writeHead(404).end();
  }, async (baseUrl) => {
    const adapter = getProviderAdapter('OPENAI_COMPATIBLE');
    const ctx = {
      providerType: 'OPENAI_COMPATIBLE' as const,
      baseUrl,
      apiKey: 'sk-test-openai-key',
      customHeaders: {},
      defaultParams: {},
    };

    const testRes = await adapter.testConnection(ctx);
    assert.equal(testRes.ok, true);
    assert.equal(testRes.discoveredCount, 2);

    const models = await adapter.discoverModels(ctx);
    assert.equal(models.length, 2);
    assert.equal(models[0].supportsVision, true);

    const chunks: string[] = [];
    const usage = await adapter.streamChat(
      ctx,
      { modelId: 'gpt-4o', messages: [{ role: 'user', content: 'Hi' }], stream: true },
      (ev) => {
        if (ev.type === 'delta') chunks.push(ev.text);
      }
    );
    assert.equal(chunks.join(''), 'Hello OpenHarnex');
    assert.equal(usage.totalTokens, 16);

    const badRes = await adapter.testConnection({ ...ctx, apiKey: 'sk-wrong-key' });
    assert.equal(badRes.ok, false);
    assert.equal(badRes.message.includes('sk-wrong-key'), false);
  });
});

test('Anthropic adapter streams messages and parses input/output token usage', async () => {
  await withMockUpstream((req, res) => {
    assert.equal(req.headers['x-api-key'], 'sk-ant-test');
    if (req.method === 'POST' && req.url === '/v1/messages') {
      res.writeHead(200, { 'Content-Type': 'text/event-stream' });
      res.write('data: {"type":"message_start","message":{"usage":{"input_tokens":15}}}\n\n');
      res.write('data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"Claude "}}\n\n');
      res.write('data: {"type":"content_block_delta","delta":{"type":"text_delta","text":"ready"}}\n\n');
      res.write('data: {"type":"message_delta","usage":{"output_tokens":7}}\n\n');
      res.end();
      return;
    }
    res.writeHead(404).end();
  }, async (baseUrl) => {
    const adapter = getProviderAdapter('ANTHROPIC');
    const chunks: string[] = [];
    const usage = await adapter.streamChat(
      {
        providerType: 'ANTHROPIC',
        baseUrl,
        apiKey: 'sk-ant-test',
        customHeaders: {},
        defaultParams: {},
      },
      {
        modelId: 'claude-3-7-sonnet',
        messages: [
          { role: 'system', content: 'Be concise.' },
          { role: 'user', content: 'Ping' },
        ],
        stream: true,
      },
      (ev) => {
        if (ev.type === 'delta') chunks.push(ev.text);
      }
    );
    assert.equal(chunks.join(''), 'Claude ready');
    assert.equal(usage.promptTokens, 15);
    assert.equal(usage.completionTokens, 7);
    assert.equal(usage.totalTokens, 22);
  });
});

test('Gemini adapter streams SSE via x-goog-api-key header without exposing key in URL', async () => {
  await withMockUpstream((req, res) => {
    assert.equal(req.headers['x-goog-api-key'], 'AIzaTestSecretKey');
    assert.equal(req.url?.includes('AIzaTestSecretKey'), false);
    if (req.method === 'POST' && req.url?.includes(':streamGenerateContent')) {
      res.writeHead(200, { 'Content-Type': 'text/event-stream' });
      res.write('data: {"candidates":[{"content":{"parts":[{"text":"Gemini "}]}}]}\n\n');
      res.write(
        'data: {"candidates":[{"content":{"parts":[{"text":"stream"}]}}],"usageMetadata":{"promptTokenCount":9,"candidatesTokenCount":5,"totalTokenCount":14}}\n\n'
      );
      res.end();
      return;
    }
    res.writeHead(404).end();
  }, async (baseUrl) => {
    const adapter = getProviderAdapter('GEMINI');
    const chunks: string[] = [];
    const usage = await adapter.streamChat(
      {
        providerType: 'GEMINI',
        baseUrl,
        apiKey: 'AIzaTestSecretKey',
        customHeaders: {},
        defaultParams: {},
      },
      {
        modelId: 'gemini-2.5-flash',
        messages: [{ role: 'user', content: 'Hello' }],
        stream: true,
      },
      (ev) => {
        if (ev.type === 'delta') chunks.push(ev.text);
      }
    );
    assert.equal(chunks.join(''), 'Gemini stream');
    assert.equal(usage.totalTokens, 14);
  });
});

test('OpenAI adapter normalizes pasted /chat/completions URLs and retries without stream_options on HTTP 400', async () => {
  let attempt = 0;
  await withMockUpstream((req, res, body) => {
    assert.equal(req.url, '/v1/chat/completions');
    const parsed = JSON.parse(body) as { stream_options?: unknown };
    attempt += 1;
    if (attempt === 1 && parsed.stream_options) {
      res.writeHead(400, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ error: { message: 'Unknown field: stream_options' } }));
      return;
    }
    res.writeHead(200, { 'Content-Type': 'text/event-stream' });
    res.write('data: {"choices":[{"delta":{"content":"Fallback OK"}}]}\n\n');
    res.write('data: [DONE]\n\n');
    res.end();
  }, async (baseUrl) => {
    const adapter = getProviderAdapter('OPENAI_COMPATIBLE');
    const chunks: string[] = [];
    await adapter.streamChat(
      {
        providerType: 'OPENAI_COMPATIBLE',
        baseUrl: `${baseUrl}/v1/chat/completions/`,
        apiKey: 'sk-proxy-test',
        customHeaders: {},
        defaultParams: {},
      },
      {
        modelId: 'custom-model',
        messages: [{ role: 'user', content: 'Test' }],
        stream: true,
      },
      (ev) => {
        if (ev.type === 'delta') chunks.push(ev.text);
      }
    );
    assert.equal(attempt, 2);
    assert.equal(chunks.join(''), 'Fallback OK');
  });
});

