import { createHmac, timingSafeEqual } from 'node:crypto';
import { config } from './config.js';

const STREAM_TTL_SECONDS = 10 * 60;

export function createStreamToken(callSid, nowSeconds = Math.floor(Date.now() / 1000)) {
  const payload = `${callSid}.${nowSeconds + STREAM_TTL_SECONDS}`;
  const signature = createHmac('sha256', config.sessionJwtSecret)
    .update(payload)
    .digest('base64url');
  return `${Buffer.from(payload).toString('base64url')}.${signature}`;
}

export function isValidStreamToken(token, callSid, nowSeconds = Math.floor(Date.now() / 1000)) {
  if (typeof token !== 'string') return false;
  const segments = token.split('.');
  if (segments.length !== 2) return false;
  let payload;
  try {
    payload = Buffer.from(segments[0], 'base64url').toString('utf8');
  } catch {
    return false;
  }
  const separator = payload.lastIndexOf('.');
  if (separator < 1) return false;
  const tokenCallSid = payload.slice(0, separator);
  const expiryText = payload.slice(separator + 1);
  if (tokenCallSid !== callSid || !/^\d+$/.test(expiryText)) return false;
  const expiry = Number(expiryText);
  if (!Number.isSafeInteger(expiry) || expiry <= nowSeconds) return false;

  const expected = createHmac('sha256', config.sessionJwtSecret)
    .update(payload)
    .digest();
  let actual;
  try {
    actual = Buffer.from(segments[1], 'base64url');
  } catch {
    return false;
  }
  return actual.length === expected.length && timingSafeEqual(actual, expected);
}
