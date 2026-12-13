import 'dotenv/config';
import { Buffer } from 'node:buffer';

const required = [
  'PUBLIC_BASE_URL',
  'TWILIO_ACCOUNT_SID',
  'TWILIO_AUTH_TOKEN',
  'TWILIO_PHONE_NUMBER',
  'GEMINI_API_KEY',
  'DATABASE_URL',
  'DATA_ENCRYPTION_KEY',
  'ADMIN_API_TOKEN',
  'OWNER_ACCESS_CODE',
  'SESSION_JWT_SECRET',
];

for (const name of required) {
  if (!process.env[name]) throw new Error(`Missing required environment variable: ${name}`);
}

const publicUrl = new URL(process.env.PUBLIC_BASE_URL);
if (publicUrl.protocol !== 'https:' && process.env.NODE_ENV === 'production') {
  throw new Error('PUBLIC_BASE_URL must use HTTPS in production');
}
if (publicUrl.pathname !== '/' || publicUrl.search || publicUrl.hash) {
  throw new Error('PUBLIC_BASE_URL must be an origin with no path, query, or fragment');
}

const encryptionKey = Buffer.from(process.env.DATA_ENCRYPTION_KEY, 'base64');
if (encryptionKey.length !== 32) {
  throw new Error('DATA_ENCRYPTION_KEY must be base64 for exactly 32 bytes');
}
if (process.env.ADMIN_API_TOKEN.length < 32) {
  throw new Error('ADMIN_API_TOKEN must contain at least 32 characters');
}
if (process.env.OWNER_ACCESS_CODE.length < 32) {
  throw new Error('OWNER_ACCESS_CODE must contain at least 32 characters');
}
if (process.env.SESSION_JWT_SECRET.length < 32) {
  throw new Error('SESSION_JWT_SECRET must contain at least 32 characters');
}

function positiveInt(value, fallback, name) {
  const parsed = Number(value ?? fallback);
  if (!Number.isSafeInteger(parsed) || parsed < 1) {
    throw new Error(`${name} must be a positive integer`);
  }
  return parsed;
}

export const config = Object.freeze({
  nodeEnv: process.env.NODE_ENV ?? 'development',
  port: positiveInt(process.env.PORT, 8080, 'PORT'),
  publicBaseUrl: publicUrl.origin,
  twilioAccountSid: process.env.TWILIO_ACCOUNT_SID,
  twilioAuthToken: process.env.TWILIO_AUTH_TOKEN,
  twilioPhoneNumber: process.env.TWILIO_PHONE_NUMBER,
  geminiApiKey: process.env.GEMINI_API_KEY,
  liveModel: process.env.GEMINI_LIVE_MODEL ?? 'gemini-2.5-flash-native-audio-latest',
  summaryModel: process.env.GEMINI_SUMMARY_MODEL ?? 'gemini-2.5-flash',
  databaseUrl: process.env.DATABASE_URL,
  databaseSsl: process.env.DATABASE_SSL === 'true',
  encryptionKey,
  adminApiToken: process.env.ADMIN_API_TOKEN,
  ownerAccessCode: process.env.OWNER_ACCESS_CODE,
  sessionJwtSecret: process.env.SESSION_JWT_SECRET,
  maxCallMs: positiveInt(process.env.MAX_CALL_MINUTES, 30, 'MAX_CALL_MINUTES') * 60_000,
  maxTranscriptChars: positiveInt(process.env.MAX_TRANSCRIPT_CHARS, 24_000, 'MAX_TRANSCRIPT_CHARS'),
});
