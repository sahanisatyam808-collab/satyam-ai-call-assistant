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

const { createStreamToken, isValidStreamToken } = await import('../src/stream-auth.js');

test('media stream token is valid for its call SID', () => {
  const now = 1_800_000_000;
  const token = createStreamToken('CA123', now);
  assert.equal(isValidStreamToken(token, 'CA123', now), true);
  assert.equal(isValidStreamToken(token, 'CA456', now), false);
  assert.equal(isValidStreamToken(token, 'CA123', now + 599), true);
  assert.equal(isValidStreamToken(token, 'CA123', now + 600), false);
});

test('tampered media stream tokens are rejected', () => {
  const now = 1_800_000_000;
  const token = createStreamToken('CA123', now);
  assert.equal(isValidStreamToken(`${token}tampered`, 'CA123', now), false);
  assert.equal(isValidStreamToken('invalid', 'CA123', now), false);
});
