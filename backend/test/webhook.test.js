import test from 'node:test';
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { randomBytes } from 'node:crypto';

const authToken = 'test-twilio-auth-token';
const publicUrl = 'https://calls.example.test';
Object.assign(process.env, {
  NODE_ENV: 'test',
  PUBLIC_BASE_URL: publicUrl,
  TWILIO_ACCOUNT_SID: 'AC00000000000000000000000000000000',
  TWILIO_AUTH_TOKEN: authToken,
  TWILIO_PHONE_NUMBER: '+15551234567',
  GEMINI_API_KEY: 'test-gemini-key',
  DATABASE_URL: 'postgres://test:test@localhost:5432/test',
  DATA_ENCRYPTION_KEY: randomBytes(32).toString('base64'),
  ADMIN_API_TOKEN: 'test-admin-token-value-with-more-than-32-characters',
});

const [{ default: app }, { default: twilio }] = await Promise.all([
  import('../src/app.js'),
  import('twilio'),
]);

async function postVoice(body, signature) {
  const server = createServer(app);
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  try {
    return await fetch(`http://127.0.0.1:${server.address().port}/twilio/voice`, {
      method: 'POST',
      headers: {
        'content-type': 'application/x-www-form-urlencoded',
        ...(signature ? { 'x-twilio-signature': signature } : {}),
      },
      body: new URLSearchParams(body),
    });
  } finally {
    await new Promise((resolve, reject) => {
      server.close((error) => error ? reject(error) : resolve());
    });
  }
}

test('voice webhook rejects requests without a valid Twilio signature', async () => {
  const response = await postVoice({ Direction: 'inbound' });
  assert.equal(response.status, 403);
});

test('voice webhook rejects signed outbound calls instead of streaming them', async () => {
  const body = {
    Direction: 'outbound-api',
    To: '+15551234567',
    From: '+15557654321',
    CallSid: 'CA00000000000000000000000000000000',
  };
  const signature = twilio.getExpectedTwilioSignature(
    authToken,
    `${publicUrl}/twilio/voice`,
    body,
  );
  const response = await postVoice(body, signature);
  const xml = await response.text();
  assert.equal(response.status, 200);
  assert.match(xml, /<Reject/);
  assert.doesNotMatch(xml, /<Connect>/);
});
