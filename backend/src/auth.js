import { createHmac, timingSafeEqual } from 'node:crypto';
import { config } from './config.js';

const SESSION_TTL_SECONDS = 15 * 60;
const JWT_HEADER = Buffer.from(JSON.stringify({ alg: 'HS256', typ: 'JWT' })).toString('base64url');

export function constantTimeStringEqual(first, second) {
  const firstBuffer = Buffer.from(first);
  const secondBuffer = Buffer.from(second);
  return firstBuffer.length === secondBuffer.length &&
    timingSafeEqual(firstBuffer, secondBuffer);
}

export function createSessionToken(nowSeconds = Math.floor(Date.now() / 1000)) {
  const payload = Buffer.from(JSON.stringify({
    sub: 'owner',
    iat: nowSeconds,
    exp: nowSeconds + SESSION_TTL_SECONDS,
  })).toString('base64url');
  const data = `${JWT_HEADER}.${payload}`;
  const signature = createHmac('sha256', config.sessionJwtSecret)
    .update(data)
    .digest('base64url');
  return { token: `${data}.${signature}`, expiresIn: SESSION_TTL_SECONDS };
}

export function isValidSessionToken(token, nowSeconds = Math.floor(Date.now() / 1000)) {
  const segments = token.split('.');
  if (segments.length !== 3 || segments[0] !== JWT_HEADER) return false;

  const data = `${segments[0]}.${segments[1]}`;
  const expected = createHmac('sha256', config.sessionJwtSecret)
    .update(data)
    .digest();
  let actual;
  let payload;
  try {
    actual = Buffer.from(segments[2], 'base64url');
    payload = JSON.parse(Buffer.from(segments[1], 'base64url').toString('utf8'));
  } catch {
    return false;
  }
  if (actual.length !== expected.length || !timingSafeEqual(actual, expected)) return false;
  return payload.sub === 'owner' &&
    Number.isSafeInteger(payload.iat) &&
    Number.isSafeInteger(payload.exp) &&
    payload.iat <= nowSeconds + 60 &&
    payload.exp > nowSeconds &&
    payload.exp - payload.iat === SESSION_TTL_SECONDS;
}

