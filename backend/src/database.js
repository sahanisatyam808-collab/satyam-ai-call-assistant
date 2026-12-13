import pg from 'pg';
import { config } from './config.js';
import { decrypt, encrypt } from './encryption.js';

const { Pool } = pg;
export const pool = new Pool({
  connectionString: config.databaseUrl,
  ssl: config.databaseSsl ? { rejectUnauthorized: true } : false,
  max: 10,
  connectionTimeoutMillis: 5_000,
  idleTimeoutMillis: 30_000,
});

export async function checkDatabase() {
  await pool.query('SELECT 1');
}

export async function saveCall(call) {
  const result = await pool.query(
    `INSERT INTO calls (
       call_sid, caller_encrypted, called_number_encrypted, started_at, ended_at,
       duration_seconds, recording_consent, summary_encrypted, recording_status,
       recording_sid, updated_at
     ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,NOW())
     ON CONFLICT (call_sid) DO UPDATE SET
       caller_encrypted = COALESCE(EXCLUDED.caller_encrypted, calls.caller_encrypted),
       called_number_encrypted = COALESCE(EXCLUDED.called_number_encrypted, calls.called_number_encrypted),
       started_at = COALESCE(EXCLUDED.started_at, calls.started_at),
       ended_at = COALESCE(EXCLUDED.ended_at, calls.ended_at),
       duration_seconds = COALESCE(EXCLUDED.duration_seconds, calls.duration_seconds),
       recording_consent = calls.recording_consent OR EXCLUDED.recording_consent,
       summary_encrypted = COALESCE(EXCLUDED.summary_encrypted, calls.summary_encrypted),
       recording_sid = COALESCE(EXCLUDED.recording_sid, calls.recording_sid),
       recording_status = CASE
         WHEN EXCLUDED.recording_status = 'not_started' THEN calls.recording_status
         ELSE EXCLUDED.recording_status
       END,
       updated_at = NOW()
     RETURNING call_sid`,
    [
      call.callSid,
      encrypt(call.caller),
      encrypt(call.calledNumber),
      call.startedAt ?? null,
      call.endedAt ?? null,
      call.durationSeconds ?? null,
      Boolean(call.recordingConsent),
      encrypt(call.summary),
      call.recordingStatus ?? 'not_started',
      call.recordingSid ?? null,
    ],
  );
  return result.rows[0];
}

export async function listCalls(limit = 50) {
  const { rows } = await pool.query(
    `SELECT call_sid, caller_encrypted, called_number_encrypted, started_at, ended_at,
            duration_seconds, recording_consent, summary_encrypted, recording_status
       FROM calls
      ORDER BY COALESCE(ended_at, started_at, created_at) DESC
      LIMIT $1`,
    [limit],
  );
  return rows.map(publicCall);
}

export async function getCall(callSid) {
  const { rows } = await pool.query(
    `SELECT call_sid, caller_encrypted, called_number_encrypted, started_at, ended_at,
            duration_seconds, recording_consent, summary_encrypted, recording_status
       FROM calls WHERE call_sid = $1`,
    [callSid],
  );
  return rows[0] ? publicCall(rows[0]) : null;
}

export async function enqueueRecordingDeletion(recordingSid, callSid) {
  await pool.query(
    `INSERT INTO recording_cleanup_queue (recording_sid, call_sid)
     VALUES ($1, $2) ON CONFLICT (recording_sid) DO NOTHING`,
    [recordingSid, callSid],
  );
}

export async function pendingRecordingDeletions(limit = 10) {
  const { rows } = await pool.query(
    `SELECT recording_sid, call_sid FROM recording_cleanup_queue
     ORDER BY queued_at ASC LIMIT $1`,
    [limit],
  );
  return rows;
}

export async function endedRecordingsForCleanup(limit = 10) {
  const { rows } = await pool.query(
    `SELECT recording_sid, call_sid FROM calls
      WHERE recording_sid IS NOT NULL
        AND recording_status <> 'deleted'
        AND ended_at IS NOT NULL
      ORDER BY ended_at ASC
      LIMIT $1`,
    [limit],
  );
  return rows;
}

export async function markRecordingDeletionAttempt(recordingSid) {
  await pool.query(
    `UPDATE recording_cleanup_queue
       SET attempts = attempts + 1, last_attempt_at = NOW()
     WHERE recording_sid = $1`,
    [recordingSid],
  );
}

export async function completeRecordingDeletion(recordingSid) {
  await pool.query('DELETE FROM recording_cleanup_queue WHERE recording_sid = $1', [recordingSid]);
}

function publicCall(row) {
  return {
    callSid: row.call_sid,
    caller: decrypt(row.caller_encrypted),
    calledNumber: decrypt(row.called_number_encrypted),
    startedAt: row.started_at,
    endedAt: row.ended_at,
    durationSeconds: row.duration_seconds,
    recordingConsent: row.recording_consent,
    summary: decrypt(row.summary_encrypted),
    recordingStatus: row.recording_status,
  };
}
