import { WebSocketServer, WebSocket } from 'ws';
import { config } from './config.js';
import { mulaw8kToPcm16k, pcmToMulaw8k } from './audio.js';
import { classifyConsent } from './consent.js';
import { saveCall } from './database.js';
import { connectLive, createCallSummary } from './gemini.js';
import { startRecording, stopRecording, validateTwilioRequest } from './twilio.js';

const MAX_PENDING_AUDIO_BYTES = 64_000;

function sendTwilio(socket, message) {
  if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify(message));
}

function sendGeminiText(state, text) {
  if (!state.session || state.finalizing) return;
  try {
    state.session.sendRealtimeInput({ text });
  } catch (error) {
    console.error('Could not send control text to Gemini', { callSid: state.callSid, error: error.message });
    state.socket.close(1011, 'Voice assistant input failed');
  }
}

function requestRecording(state) {
  if (state.recordingRequest) return state.recordingRequest;
  state.recordingRequest = startRecording(state.callSid);
  return state.recordingRequest;
}

function appendTranscript(state, speaker, text) {
  if (!state.recordingConsent || !text.trim()) return;
  const line = `${speaker}: ${text.trim()}`;
  const separator = state.transcript.length ? '\n' : '';
  const remaining = config.maxTranscriptChars - state.transcript.length - separator.length;
  if (remaining <= 0) return;
  state.transcript += `${separator}${line.slice(0, remaining)}`;
}

async function handleConsentTranscript(state, text) {
  if (state.finalizing) return;
  if (state.consentStatus !== 'pending') {
    appendTranscript(state, 'Caller', text);
    return;
  }

  const decision = classifyConsent(text);
  if (decision === 'unclear') return;

  if (decision === 'declined') {
    state.consentStatus = 'declined';
    sendGeminiText(state, 'The caller declined recording. Acknowledge gently and continue the conversation without saving any transcript or summary.');
    return;
  }

  state.consentStatus = 'recording_starting';
  try {
    await requestRecording(state);
    await saveCall({
      callSid: state.callSid,
      caller: state.caller,
      calledNumber: state.calledNumber,
      startedAt: state.startedAt,
      recordingSid: recording.sid,
      recordingConsent: true,
      recordingStatus: 'in_progress',
    });
    state.recordingConsent = true;
    state.consentStatus = 'granted';
    sendGeminiText(state, 'The caller has consented. Thank them, confirm that recording is now on for a brief summary, and ask how you can help.');
  } catch (error) {
    state.consentStatus = 'recording_error';
    if (state.recordingRequest) {
      try {
        const recording = await state.recordingRequest;
        if (recording?.sid) await stopRecording(recording.sid);
      } catch (cleanupError) {
        console.error('Could not stop recording after consent persistence failed', {
          callSid: state.callSid,
          error: cleanupError.message,
        });
      }
    }
    console.error('Could not start consented call recording', { callSid: state.callSid, error: error.message });
    sendGeminiText(state, 'Recording could not be started. Tell the caller clearly that no recording or summary will be saved, then continue without saving the transcript.');
  }
}

function handleGeminiMessage(state, message) {
  const content = message.serverContent;
  if (!content) return;

  const incomingText = content.inputTranscription?.text;
  if (incomingText) {
    state.consentOperation = state.consentOperation
      .then(() => handleConsentTranscript(state, incomingText))
      .catch((error) => {
        console.error('Could not process caller transcription', { callSid: state.callSid, error: error.message });
        state.socket.close(1011, 'Voice assistant input failed');
      });
  }
  const outgoingText = content.outputTranscription?.text;
  if (outgoingText) appendTranscript(state, 'SATYAM AI', outgoingText);

  if (content.interrupted) {
    sendTwilio(state.socket, { event: 'clear', streamSid: state.streamSid });
  }

  for (const part of content.modelTurn?.parts ?? []) {
    const audio = part.inlineData?.data;
    if (!audio) continue;
    const sourceRate = Number(part.inlineData.mimeType?.match(/rate=(\d+)/)?.[1] ?? 24_000);
    const payload = pcmToMulaw8k(Buffer.from(audio, 'base64'), sourceRate);
    sendTwilio(state.socket, {
      event: 'media',
      streamSid: state.streamSid,
      media: { payload },
    });
  }
}

async function finishCall(state) {
  if (!state || state.finalizing) return;
  state.finalizing = true;
  clearTimeout(state.timeout);
  await state.consentOperation;
  try {
    state.session?.close();
  } catch (error) {
    console.error('Could not close Gemini session', { callSid: state.callSid, error: error.message });
  }

  const endedAt = new Date();
  const durationSeconds = Math.max(0, Math.round((endedAt.getTime() - state.startedAt.getTime()) / 1000));
  let summary = null;
  if (state.recordingConsent && state.transcript.trim()) {
    try {
      summary = await createCallSummary(state.transcript);
    } catch (error) {
      console.error('Could not create call summary', { callSid: state.callSid, error: error.message });
    }
  }

  try {
    await saveCall({
      callSid: state.callSid,
      caller: state.caller,
      calledNumber: state.calledNumber,
      startedAt: state.startedAt,
      endedAt,
      durationSeconds,
      recordingConsent: state.recordingConsent,
      summary,
      recordingStatus: state.recordingConsent ? 'in_progress' : 'not_started',
    });
  } catch (error) {
    console.error('Could not persist completed call', { callSid: state.callSid, error: error.message });
  }
}

export function attachMediaStreams(server, { authToken, canonicalUrl }) {
  const wss = new WebSocketServer({ noServer: true, maxPayload: 64 * 1024 });

  server.on('upgrade', (request, socket, head) => {
    if (request.url !== '/twilio/media-stream') {
      socket.destroy();
      return;
    }

    const signature = request.headers['x-twilio-signature'];
    const valid = Boolean(
      signature && validateTwilioRequest(authToken, signature, canonicalUrl, {}),
    );

    if (!valid) {
      socket.write('HTTP/1.1 403 Forbidden\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }
    wss.handleUpgrade(request, socket, head, (websocket) => {
      wss.emit('connection', websocket, request);
    });
  });

  wss.on('connection', (socket) => {
    let state = null;
    let pendingAudio = [];
    let pendingAudioBytes = 0;
    socket.on('message', (raw) => {
      let event;
      try {
        event = JSON.parse(raw.toString());
      } catch {
        socket.close(1003, 'Invalid stream message');
        return;
      }

      if (event.event === 'start') {
        const start = event.start;
        if (!start?.callSid || !start?.streamSid ||
            start.mediaFormat?.encoding !== 'audio/x-mulaw' ||
            Number(start.mediaFormat?.sampleRate) !== 8_000 ||
            Number(start.mediaFormat?.channels) !== 1) {
          socket.close(1008, 'Unsupported or incomplete Twilio stream');
          return;
        }

        const parameters = start.customParameters ?? {};
        state = {
          socket,
          callSid: start.callSid,
          streamSid: start.streamSid,
          caller: parameters.caller ?? null,
          calledNumber: parameters.calledNumber ?? null,
          startedAt: new Date(),
          recordingConsent: false,
          consentStatus: 'pending',
          recordingRequest: null,
          consentOperation: Promise.resolve(),
          transcript: '',
          finalizing: false,
        };
        state.timeout = setTimeout(() => socket.close(1000, 'Call duration limit reached'), config.maxCallMs);
        state.timeout.unref();
        void connectLive(
          (message) => {
            try {
              handleGeminiMessage(state, message);
            } catch (error) {
              console.error('Could not process Gemini response', { callSid: state.callSid, error: error.message });
              socket.close(1011, 'Voice assistant response failed');
            }
          },
          (error) => {
            console.error('Gemini Live session error', { callSid: state.callSid, error: error.message });
            socket.close(1011, 'Voice assistant unavailable');
          },
          () => {
            if (!state.finalizing) {
              console.error('Gemini Live session closed unexpectedly', { callSid: state.callSid });
              socket.close(1011, 'Voice assistant disconnected');
            }
          },
        ).then((session) => {
          if (state.finalizing || socket.readyState !== WebSocket.OPEN) {
            session.close();
            return session;
          }
          state.session = session;
          session.sendRealtimeInput({
            text: 'A new incoming phone call just connected. Speak now and follow your opening instructions, starting with your AI identity disclosure and recording-consent question.',
          });
          for (const payload of pendingAudio) {
            session.sendRealtimeInput({
              audio: { data: mulaw8kToPcm16k(payload).toString('base64'), mimeType: 'audio/pcm;rate=16000' },
            });
          }
          pendingAudio = [];
          pendingAudioBytes = 0;
          return session;
        }).catch((error) => {
          console.error('Could not connect Gemini Live session', { callSid: state.callSid, error: error.message });
          socket.close(1011, 'Voice assistant unavailable');
        });
        return;
      }

      if (!state) return;
      if (event.event === 'media' && event.media?.payload) {
        try {
          if (state.session) {
            state.session.sendRealtimeInput({
              audio: { data: mulaw8kToPcm16k(event.media.payload).toString('base64'), mimeType: 'audio/pcm;rate=16000' },
            });
          } else if (pendingAudioBytes + event.media.payload.length <= MAX_PENDING_AUDIO_BYTES) {
            pendingAudio.push(event.media.payload);
            pendingAudioBytes += event.media.payload.length;
          } else {
            socket.close(1011, 'Voice assistant startup timed out');
          }
        } catch (error) {
          console.error('Could not forward caller audio to Gemini', { callSid: state.callSid, error: error.message });
          socket.close(1011, 'Voice assistant input failed');
        }
      } else if (event.event === 'stop') {
        socket.close(1000, 'Call ended');
      } else if (event.event === 'mark' && event.mark?.name === 'call-ended') {
        socket.close(1000, 'Call ended');
      }
    });

    socket.on('close', () => {
      if (state) void finishCall(state);
    });
    socket.on('error', (error) => {
      console.error('Twilio media websocket error', { callSid: state?.callSid, error: error.message });
      if (state) void finishCall(state);
    });
  });

  return wss;
}
