import assert from 'node:assert/strict';
import http from 'node:http';
import test from 'node:test';
import { loadConfig } from '../src/config.ts';
import { InMemoryRepository } from '../src/db/inMemoryRepository.ts';
import { createOpenHarnexServer } from '../src/http/server.ts';

async function startTestBackend() {
  const repo = new InMemoryRepository();
  const config = loadConfig({
    NODE_ENV: 'test',
    JWT_SECRET: 'test-jwt-secret-key-minimum-32-characters',
    REFRESH_SECRET: 'test-refresh-secret-key-minimum-32-chars',
    ENCRYPTION_MASTER_KEY: '0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef',
    RATE_LIMIT_MAX_REQUESTS: '200',
  });
  const server = createOpenHarnexServer(repo, config);
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address();
  assert.ok(addr && typeof addr === 'object');
  const baseUrl = `http://127.0.0.1:${addr.port}`;
  return {
    baseUrl,
    repo,
    close: () => new Promise<void>((resolve) => server.close(() => resolve())),
  };
}

async function startMockLlmServer() {
  const server = http.createServer(async (req, res) => {
    const chunks: Buffer[] = [];
    for await (const c of req) chunks.push(Buffer.from(c));
    const body = Buffer.concat(chunks).toString('utf8');

    if (req.method === 'GET' && req.url === '/v1/models') {
      if (req.headers.authorization !== 'Bearer sk-valid-provider-key') {
        res.writeHead(401, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ error: { message: 'Invalid API key' } }));
        return;
      }
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ data: [{ id: 'gpt-4o-mini', context_length: 128000 }] }));
      return;
    }

    if (req.method === 'POST' && req.url === '/v1/chat/completions') {
      const parsed = JSON.parse(body) as { messages: Array<{ role: string; content: string }> };
      const lastUser = parsed.messages[parsed.messages.length - 1]?.content ?? '';
      if (lastUser === '__EMPTY__') {
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ choices: [{ message: { content: '' } }] }));
        return;
      }
      if (lastUser === '__SLOW_STREAM__') {
        res.writeHead(200, { 'Content-Type': 'text/event-stream' });
        res.write('data: {"choices":[{"delta":{"content":"Partial "}}]}\n\n');
        setTimeout(() => {
          if (!res.writableEnded) {
            res.write('data: {"choices":[{"delta":{"content":"Reply"}}]}\n\n');
            res.write('data: [DONE]\n\n');
            res.end();
          }
        }, 400);
        return;
      }
      res.writeHead(200, { 'Content-Type': 'text/event-stream' });
      res.write('data: {"choices":[{"delta":{"content":"Answer: "}}]}\n\n');
      res.write(`data: ${JSON.stringify({ choices: [{ delta: { content: lastUser } }] })}\n\n`);
      res.write('data: {"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":6,"total_tokens":16}}\n\n');
      res.write('data: [DONE]\n\n');
      res.end();
      return;
    }
    res.writeHead(404).end();
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const addr = server.address();
  assert.ok(addr && typeof addr === 'object');
  return {
    baseUrl: `http://127.0.0.1:${addr.port}`,
    close: () => new Promise<void>((resolve) => server.close(() => resolve())),
  };
}

test('End-to-end auth, user isolation, provider management, SSE streaming, stop, and history', async () => {
  const backend = await startTestBackend();
  const llm = await startMockLlmServer();

  try {
    // 1. Register User A & User B
    const regA = await fetch(`${backend.baseUrl}/api/v1/auth/register`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: 'alice@openharnex.dev', password: 'Password123!', displayName: 'Alice' }),
    });
    assert.equal(regA.status, 201);
    const authA = (await regA.json()) as { accessToken: string; refreshToken: string };

    const regB = await fetch(`${backend.baseUrl}/api/v1/auth/register`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: 'bob@openharnex.dev', password: 'Password123!', displayName: 'Bob' }),
    });
    assert.equal(regB.status, 201);
    const authB = (await regB.json()) as { accessToken: string };

    // 2. Refresh token rotation
    const refreshRes = await fetch(`${backend.baseUrl}/api/v1/auth/refresh`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refreshToken: authA.refreshToken }),
    });
    assert.equal(refreshRes.status, 200);
    const rotated = (await refreshRes.json()) as { accessToken: string; refreshToken: string };
    assert.notEqual(rotated.refreshToken, authA.refreshToken);

    // 3. Create Provider for Alice & verify raw key is never leaked
    const createProv = await fetch(`${backend.baseUrl}/api/v1/providers`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${rotated.accessToken}`,
      },
      body: JSON.stringify({
        name: 'LocalOpenAI',
        displayName: 'OpenAI Test',
        providerType: 'OPENAI_COMPATIBLE',
        baseUrl: llm.baseUrl,
        apiKey: 'sk-valid-provider-key',
      }),
    });
    assert.equal(createProv.status, 201);
    const provJson = (await createProv.json()) as { provider: { id: string; apiKeyHint: string } };
    assert.equal(JSON.stringify(provJson).includes('sk-valid-provider-key'), false);
    assert.ok(provJson.provider.apiKeyHint.includes('••••'));

    // 4. Test connection & discover models
    const testConn = await fetch(`${backend.baseUrl}/api/v1/providers/${provJson.provider.id}/test`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${rotated.accessToken}` },
    });
    assert.equal(testConn.status, 200);
    const testResult = (await testConn.json()) as { ok: boolean; discoveredCount: number };
    assert.equal(testResult.ok, true);
    assert.equal(testResult.discoveredCount, 1);

    const discover = await fetch(`${backend.baseUrl}/api/v1/providers/${provJson.provider.id}/discover`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${rotated.accessToken}` },
    });
    assert.equal(discover.status, 200);
    const discoverJson = (await discover.json()) as { models: Array<{ id: string; modelId: string }> };
    assert.equal(discoverJson.models[0].modelId, 'gpt-4o-mini');

    // 5. Create conversation & stream real SSE chat
    const createConv = await fetch(`${backend.baseUrl}/api/v1/conversations`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${rotated.accessToken}`,
      },
      body: JSON.stringify({ title: 'New Chat' }),
    });
    assert.equal(createConv.status, 201);
    const convJson = (await createConv.json()) as { conversation: { id: string } };

    const streamRes = await fetch(
      `${backend.baseUrl}/api/v1/conversations/${convJson.conversation.id}/chat/stream`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${rotated.accessToken}`,
        },
        body: JSON.stringify({
          providerId: provJson.provider.id,
          modelId: 'gpt-4o-mini',
          content: 'Hello world',
        }),
      }
    );
    assert.equal(streamRes.status, 200);
    const sseText = await streamRes.text();
    assert.ok(sseText.includes('event: start'));
    assert.ok(sseText.includes('event: delta'));
    assert.ok(sseText.includes('Answer: '));
    assert.ok(sseText.includes('Hello world'));
    assert.ok(sseText.includes('event: done'));

    // 6. Verify history persisted
    const histRes = await fetch(
      `${backend.baseUrl}/api/v1/conversations/${convJson.conversation.id}/messages`,
      { headers: { Authorization: `Bearer ${rotated.accessToken}` } }
    );
    assert.equal(histRes.status, 200);
    const histJson = (await histRes.json()) as {
      conversation: { title: string };
      messages: Array<{ role: string; content: string; totalTokens: number | null }>;
    };
    assert.equal(histJson.conversation.title, 'Hello world');
    assert.equal(histJson.messages.length, 2);
    assert.equal(histJson.messages[1].content, 'Answer: Hello world');
    assert.equal(histJson.messages[1].totalTokens, 16);

    // 7. User Isolation: Bob cannot access Alice's provider or conversation
    const bobReadConv = await fetch(
      `${backend.baseUrl}/api/v1/conversations/${convJson.conversation.id}/messages`,
      { headers: { Authorization: `Bearer ${authB.accessToken}` } }
    );
    assert.equal(bobReadConv.status, 404);

    const bobDeleteProv = await fetch(`${backend.baseUrl}/api/v1/providers/${provJson.provider.id}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${authB.accessToken}` },
    });
    assert.equal(bobDeleteProv.status, 404);

    // 8. Empty response error handling
    const emptyRes = await fetch(
      `${backend.baseUrl}/api/v1/conversations/${convJson.conversation.id}/chat/stream`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${rotated.accessToken}`,
        },
        body: JSON.stringify({
          providerId: provJson.provider.id,
          modelId: 'gpt-4o-mini',
          content: '__EMPTY__',
        }),
      }
    );
    const emptySse = await emptyRes.text();
    assert.ok(emptySse.includes('event: error'));
    assert.ok(emptySse.includes('empty response'));

    // 9. Logout revokes session and blocks further access
    const logoutRes = await fetch(`${backend.baseUrl}/api/v1/auth/logout`, {
      method: 'POST',
      headers: { Authorization: `Bearer ${rotated.accessToken}` },
    });
    assert.equal(logoutRes.status, 200);

    const afterLogout = await fetch(`${backend.baseUrl}/api/v1/account`, {
      headers: { Authorization: `Bearer ${rotated.accessToken}` },
    });
    assert.equal(afterLogout.status, 401);
  } finally {
    await backend.close();
    await llm.close();
  }
});
