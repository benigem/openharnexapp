import assert from 'node:assert/strict';
import test from 'node:test';
import {
  decryptSecret,
  encryptSecret,
  hashPassword,
  maskApiKey,
  redactSecrets,
  signJwt,
  verifyJwt,
  verifyPassword,
} from '../src/crypto/vault.ts';

test('AES-256-GCM encryptSecret and decryptSecret roundtrip', () => {
  const masterKey = '0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef';
  const apiKey = 'sk-proj-test-secret-key-1234567890';
  const encrypted = encryptSecret(apiKey, masterKey);

  assert.notEqual(encrypted.ciphertext, apiKey);
  assert.ok(encrypted.iv.length > 0);
  assert.ok(encrypted.tag.length > 0);
  assert.equal(encrypted.hint, maskApiKey(apiKey));
  assert.equal(decryptSecret(encrypted.ciphertext, encrypted.iv, encrypted.tag, masterKey), apiKey);
});

test('Password hashing uses scrypt and verifies securely', async () => {
  const hash = await hashPassword('StrongPass!2026');
  assert.ok(hash.startsWith('scrypt$'));
  assert.equal(await verifyPassword('StrongPass!2026', hash), true);
  assert.equal(await verifyPassword('WrongPass!2026', hash), false);
});

test('JWT signing and verification rejects tampered or expired tokens', () => {
  const secret = 'super-secret-signing-key-with-sufficient-entropy-32chars';
  const token = signJwt({ sub: 'user-1', sid: 'sess-1', email: 'a@b.com' }, secret, 60);
  const claims = verifyJwt(token, secret);
  assert.ok(claims);
  assert.equal(claims.sub, 'user-1');
  assert.equal(claims.sid, 'sess-1');

  assert.equal(verifyJwt(token + 'tamper', secret), null);
  assert.equal(verifyJwt(token, 'wrong-secret'), null);

  const expired = signJwt({ sub: 'user-1', sid: 'sess-1', email: 'a@b.com' }, secret, -5);
  assert.equal(verifyJwt(expired, secret), null);
});

test('redactSecrets strips sensitive API keys from error messages', () => {
  const key = 'sk-live-998877665544332211';
  const msg = redactSecrets(`Failed request with bearer ${key} on upstream`, [key]);
  assert.equal(msg.includes(key), false);
  assert.ok(msg.includes('[REDACTED_KEY]'));
});
