import {
  completeRecordingDeletion,
  endedRecordingsForCleanup,
  enqueueRecordingDeletion,
  markRecordingDeletionAttempt,
  pendingRecordingDeletions,
  saveCall,
} from './database.js';
import { deleteRecording } from './twilio.js';

let running = false;

export async function retryRecordingDeletions() {
  if (running) return;
  running = true;
  try {
    const endedRecordings = await endedRecordingsForCleanup();
    for (const recording of endedRecordings) {
      await enqueueRecordingDeletion(recording.recording_sid, recording.call_sid);
    }
    const pending = await pendingRecordingDeletions();
    for (const recording of pending) {
      try {
        await deleteRecording(recording.recording_sid);
        await saveCall({ callSid: recording.call_sid, recordingStatus: 'deleted' });
        await completeRecordingDeletion(recording.recording_sid);
      } catch (error) {
        console.error('Recording deletion retry failed', {
          callSid: recording.call_sid,
          error: error.message,
        });
        await saveCall({
          callSid: recording.call_sid,
          recordingStatus: 'deletion_pending',
        }).catch((persistError) => {
          console.error('Could not mark recording deletion as pending', {
            callSid: recording.call_sid,
            error: persistError.message,
          });
        });
        await markRecordingDeletionAttempt(recording.recording_sid).catch((persistError) => {
          console.error('Could not update recording deletion retry metadata', {
            callSid: recording.call_sid,
            error: persistError.message,
          });
        });
      }
    }
  } catch (error) {
    console.error('Could not read recording deletion queue', { error: error.message });
  } finally {
    running = false;
  }
}
