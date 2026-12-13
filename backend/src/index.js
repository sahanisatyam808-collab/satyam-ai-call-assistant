import { createServer } from 'node:http';
import app from './app.js';
import { config } from './config.js';
import { pool } from './database.js';
import { attachMediaStreams } from './media-stream.js';
import { retryRecordingDeletions } from './recording-cleanup.js';
import { canonicalWebhookUrl } from './twilio.js';

const server = createServer(app);
attachMediaStreams(server, {
  authToken: config.twilioAuthToken,
  canonicalUrl: canonicalWebhookUrl('/twilio/media-stream'),
});

server.listen(config.port, () => {
  console.log(`SATYAM AI backend listening on port ${config.port}`);
  void retryRecordingDeletions();
});
const cleanupTimer = setInterval(() => void retryRecordingDeletions(), 60_000);

async function shutdown(signal) {
  console.log(`Received ${signal}; shutting down`);
  clearInterval(cleanupTimer);
  server.close(async (error) => {
    if (error) console.error('HTTP server shutdown error', { error: error.message });
    await pool.end();
    process.exit(error ? 1 : 0);
  });
  setTimeout(() => process.exit(1), 10_000).unref();
}

process.on('SIGTERM', () => void shutdown('SIGTERM'));
process.on('SIGINT', () => void shutdown('SIGINT'));
