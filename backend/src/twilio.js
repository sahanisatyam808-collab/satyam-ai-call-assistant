import twilio from 'twilio';
import { config } from './config.js';

export const twilioClient = twilio(config.twilioAccountSid, config.twilioAuthToken);
export const validateTwilioRequest = twilio.validateRequest;

export function canonicalWebhookUrl(path) {
  return new URL(path, config.publicBaseUrl).toString();
}

export async function startRecording(callSid) {
  return twilioClient.calls(callSid).recordings.create({
    recordingChannels: 'mono',
    recordingStatusCallback: canonicalWebhookUrl('/twilio/recording-status'),
    recordingStatusCallbackMethod: 'POST',
    recordingStatusCallbackEvent: ['completed'],
  });
}

export async function deleteRecording(recordingSid) {
  try {
    await twilioClient.recordings(recordingSid).remove();
  } catch (error) {
    if (error.status === 404 || error.code === 20404) return;
    throw error;
  }
}

export async function stopRecording(recordingSid) {
  await twilioClient.recordings(recordingSid).update({ status: 'stopped' });
}
