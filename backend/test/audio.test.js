import test from 'node:test';
import assert from 'node:assert/strict';
import { decodeMulawByte, encodeMulawSample, mulaw8kToPcm16k, pcmToMulaw8k } from '../src/audio.js';

test('μ-law silence decodes to zero and encodes back to silence', () => {
  assert.equal(decodeMulawByte(0xff), 0);
  assert.equal(encodeMulawSample(0), 0xff);
});

test('Twilio 8 kHz μ-law input is converted to 16 kHz PCM', () => {
  const input = Buffer.alloc(160, 0xff).toString('base64');
  const pcm = mulaw8kToPcm16k(input);
  assert.equal(pcm.length, 640);
  assert.equal(pcm.readInt16LE(0), 0);
});

test('Gemini PCM output is encoded as 8 kHz μ-law for Twilio', () => {
  const pcm24k = Buffer.alloc(960);
  const payload = pcmToMulaw8k(pcm24k);
  assert.equal(Buffer.from(payload, 'base64').length, 160);
  assert.equal(Buffer.from(payload, 'base64')[0], 0xff);
});
