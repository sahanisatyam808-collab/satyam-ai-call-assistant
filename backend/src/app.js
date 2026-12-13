import express from 'express';
import { rateLimit } from 'express-rate-limit';
import helmet from 'helmet';
import twilio from 'twilio';
import { constantTimeStringEqual, createSessionToken, isValidSessionToken } from './auth.js';
import { config } from './config.js';
import {
  checkDatabase,
  enqueueRecordingDeletion,
  getCall,
  listCalls,
  saveCall,
} from './database.js';
import { validateTwilioRequest, canonicalWebhookUrl } from './twilio.js';
import { retryRecordingDeletions } from './recording-cleanup.js';
import { createStreamToken } from './stream-auth.js';

const app = express();
const { VoiceResponse } = twilio.twiml;
const adminLimiter = rateLimit({
  windowMs: 60_000,
  limit: 60,
  standardHeaders: 'draft-8',
  legacyHeaders: false,
});
const loginLimiter = rateLimit({
  windowMs: 15 * 60_000,
  limit: 5,
  standardHeaders: 'draft-8',
  legacyHeaders: false,
});

app.disable('x-powered-by');
app.use(helmet());
app.use(express.urlencoded({ extended: false, limit: '32kb' }));
app.use(express.json({ limit: '16kb' }));

function isValidTwilioRequest(req, path) {
  const signature = req.get('x-twilio-signature');
  return Boolean(
    signature && validateTwilioRequest(
      config.twilioAuthToken,
      signature,
      canonicalWebhookUrl(path),
      req.body,
    ),
  );
}

function sendTwiML(res, response, status = 200) {
  res.status(status).type('text/xml').send(response.toString());
}

function requireOwner(req, res, next) {
  const token = req.get('authorization')?.replace(/^Bearer\s+/i, '');
  if (!token) return res.status(401).json({ error: 'Unauthorized' });
  if (!constantTimeStringEqual(token, config.adminApiToken) && !isValidSessionToken(token)) {
    return res.status(401).json({ error: 'Unauthorized' });
  }
  next();
}

app.post('/api/v1/auth/session', loginLimiter, (req, res) => {
  const accessCode = typeof req.body?.accessCode === 'string' ? req.body.accessCode : '';
  if (!constantTimeStringEqual(accessCode, config.ownerAccessCode)) {
    return res.set('Cache-Control', 'no-store').status(401).json({ error: 'Invalid access code' });
  }
  res.set('Cache-Control', 'no-store').json(createSessionToken());
});

app.get('/api/v1/health', async (_req, res) => {
  try {
    await checkDatabase();
    res.json({ status: 'ok', service: 'satyam-ai-call-assistant' });
  } catch (error) {
    console.error('Backend readiness check failed', { error: error.message });
    res.status(503).json({ status: 'unavailable' });
  }
});

app.get('/api/v1/calls', adminLimiter, requireOwner, async (req, res, next) => {
  try {
    const requestedLimit = Number(req.query.limit ?? 50);
    if (!Number.isInteger(requestedLimit) || requestedLimit < 1 || requestedLimit > 100) {
      return res.status(400).json({ error: 'limit must be an integer between 1 and 100' });
    }
    res.set('Cache-Control', 'no-store').json({ calls: await listCalls(requestedLimit) });
  } catch (error) {
    next(error);
  }
});

app.get('/api/v1/calls/:callSid', adminLimiter, requireOwner, async (req, res, next) => {
  try {
    const call = await getCall(req.params.callSid);
    if (!call) return res.status(404).json({ error: 'Call not found' });
    res.set('Cache-Control', 'no-store').json({ call });
  } catch (error) {
    next(error);
  }
});

app.post('/twilio/voice', async (req, res, next) => {
  if (!isValidTwilioRequest(req, '/twilio/voice')) {
    return res.status(403).send('Forbidden');
  }

  if (req.body.Direction !== 'inbound' || req.body.To !== config.twilioPhoneNumber) {
    const response = new VoiceResponse();
    response.reject({ reason: 'rejected' });
    return sendTwiML(res, response);
  }

  const callSid = req.body.CallSid;
  const caller = req.body.From;
  const calledNumber = req.body.To;
  if (!callSid || !caller) return res.status(400).send('Missing call details');

  try {
    await saveCall({
      callSid,
      caller,
      calledNumber,
      startedAt: new Date(),
      recordingConsent: false,
      recordingStatus: 'not_started',
    });

    const response = new VoiceResponse();
    const connect = response.connect();
    const streamUrl = new URL('/twilio/media-stream', config.publicBaseUrl);
    streamUrl.protocol = 'wss:';
    const stream = connect.stream({ url: streamUrl.toString() });
    stream.parameter({ name: 'caller', value: caller });
    stream.parameter({ name: 'calledNumber', value: calledNumber });
    stream.parameter({ name: 'streamToken', value: createStreamToken(callSid) });
    response.hangup();
    return sendTwiML(res, response);
  } catch (error) {
    return next(error);
  }
});

app.post('/twilio/status', async (req, res, next) => {
  if (!isValidTwilioRequest(req, '/twilio/status')) {
    return res.status(403).send('Forbidden');
  }
  if (!req.body.CallSid) return res.status(400).send('Missing call SID');

  const durationValue = req.body.CallDuration;
  const terminalStatuses = new Set(['completed', 'busy', 'failed', 'no-answer', 'canceled']);
  const isTerminal = terminalStatuses.has(req.body.CallStatus);
  const durationSeconds = /^\d+$/.test(durationValue ?? '')
    ? Number(durationValue)
    : isTerminal ? 0 : null;
  const endedAt = isTerminal ? new Date() : null;
  const startedAt = durationSeconds == null ? null : new Date(Date.now() - durationSeconds * 1000);
  try {
    await saveCall({
      callSid: req.body.CallSid,
      caller: req.body.From,
      calledNumber: req.body.To,
      startedAt,
      endedAt,
      durationSeconds,
    });
    res.sendStatus(204);
  } catch (error) {
    next(error);
  }
});

app.post('/twilio/recording-status', async (req, res, next) => {
  if (!isValidTwilioRequest(req, '/twilio/recording-status')) {
    return res.status(403).send('Forbidden');
  }

  const { CallSid: callSid, RecordingSid: recordingSid, RecordingStatus: status } = req.body;
  if (status !== 'completed' || !callSid || !recordingSid) return res.sendStatus(204);

  try {
    await enqueueRecordingDeletion(recordingSid, callSid);
    res.sendStatus(204);
    void retryRecordingDeletions();
  } catch (error) {
    next(error);
  }
});

app.use((_req, res) => {
  res.status(404).json({ error: 'Not found' });
});

app.use((error, _req, res, _next) => {
  console.error('HTTP request failed', { error: error.message });
  if (res.headersSent) return;
  const status = Number.isInteger(error.status) && error.status >= 400 && error.status < 500
    ? error.status
    : 500;
  res.status(status).json({
    error: status === 500 ? 'Internal server error' : 'Invalid request',
  });
});

export default app;
