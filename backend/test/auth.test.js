import test from 'node:test';
import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';

Object.assign(process.env, {
  NODE_ENV: 'test',
  PUBLIC_BASE_URL: 'https://example.test',
  TWILIO_ACCOUNT_SID: 'AC00000000000000000000000000000000',
  TWILIO_AUTH_TOKEN: 'test-twilio-token',
  TWILIO_PHONE_NUMBER: '+15551234567',
  GEMINI_API_KEY: 'test-gemini-key',
  DATABASE_URL: 'postgres://test:test@localhost:5432/test',
  DATA_ENCRYPTION_KEY: randomBytes(32).toString('base64'),
  ADMIN_API_TOKEN: 'test-admin-token-value-with-more-than-32-characters',
  OWNER_ACCESS_CODE: 'test-owner-access-code-value-long-enough-to-use',
  SESSION_JWT_SECRET: 'test-session-jwt-secret-value-long-enough-to-use',
});

const { createSessionToken, isValidSessionToken } = await import('../src/auth.js');

test('owner session tokens are valid only until their expiry', () => {
  const now = 1_800_000_000;
  const { token, expiresIn } = createSessionToken(now);
  assert.equal(expiresIn, 900);
  assert.equal(isValidSessionToken(token, now), true);
  assert.equal(isValidSessionToken(token, now + 899), true);
  assert.equal(isValidSessionToken(token, now + 900), false);
});

test('tampered and malformed owner session tokens are rejected', () => {
  const { token } = createSessionToken(1_800_000_000);
  const [header, payload, signature] = token.split('.');
  const tamperedPayload = Buffer.from(
    JSON.stringify({ sub: 'attacker', iat: 1_800_000_000, exp: 1_800_000_900 }),
  ).toString('base64url');
  assert.equal(isValidSessionToken(`${header}.${tamperedPayload}.${signature}`, 1_800_000_000), false);
  assert.equal(isValidSessionToken('not-a-token'), false);
});
