CREATE TABLE IF NOT EXISTS calls (
  call_sid TEXT PRIMARY KEY,
  caller_encrypted TEXT,
  called_number_encrypted TEXT,
  started_at TIMESTAMPTZ,
  ended_at TIMESTAMPTZ,
  duration_seconds INTEGER,
  recording_consent BOOLEAN NOT NULL DEFAULT FALSE,
  recording_sid TEXT,
  summary_encrypted TEXT,
  recording_status TEXT NOT NULL DEFAULT 'not_started',
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE calls ADD COLUMN IF NOT EXISTS recording_sid TEXT;

CREATE INDEX IF NOT EXISTS calls_ended_at_idx ON calls (ended_at DESC);

CREATE TABLE IF NOT EXISTS recording_cleanup_queue (
  recording_sid TEXT PRIMARY KEY,
  call_sid TEXT NOT NULL,
  attempts INTEGER NOT NULL DEFAULT 0,
  queued_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  last_attempt_at TIMESTAMPTZ
);
