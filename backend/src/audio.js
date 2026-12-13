const MULAW_BIAS = 0x84;
const MULAW_CLIP = 32635;

export function decodeMulawByte(value) {
  const byte = (~value) & 0xff;
  const sign = byte & 0x80;
  const exponent = (byte >> 4) & 0x07;
  const mantissa = byte & 0x0f;
  let sample = ((mantissa << 3) + MULAW_BIAS) << exponent;
  sample -= MULAW_BIAS;
  return sign ? -sample : sample;
}

export function encodeMulawSample(sample) {
  const sign = sample < 0 ? 0x80 : 0;
  let magnitude = Math.min(Math.abs(sample), MULAW_CLIP) + MULAW_BIAS;
  let exponent = 7;
  for (let mask = 0x4000; exponent > 0 && (magnitude & mask) === 0; mask >>= 1) {
    exponent -= 1;
  }
  const mantissa = (magnitude >> (exponent + 3)) & 0x0f;
  return (~(sign | (exponent << 4) | mantissa)) & 0xff;
}

function resamplePcm16(input, sourceRate, targetRate) {
  if (input.length === 0) return Buffer.alloc(0);
  const sourceSamples = input.length >> 1;
  const targetSamples = Math.max(1, Math.round(sourceSamples * targetRate / sourceRate));
  const output = Buffer.alloc(targetSamples * 2);

  for (let i = 0; i < targetSamples; i += 1) {
    const position = i * sourceRate / targetRate;
    const left = Math.min(Math.floor(position), sourceSamples - 1);
    const right = Math.min(left + 1, sourceSamples - 1);
    const fraction = position - left;
    const a = input.readInt16LE(left * 2);
    const b = input.readInt16LE(right * 2);
    output.writeInt16LE(Math.round(a + (b - a) * fraction), i * 2);
  }
  return output;
}

export function mulaw8kToPcm16k(payload) {
  const mulaw = Buffer.from(payload, 'base64');
  const pcm8k = Buffer.alloc(mulaw.length * 2);
  for (let i = 0; i < mulaw.length; i += 1) {
    pcm8k.writeInt16LE(decodeMulawByte(mulaw[i]), i * 2);
  }
  return resamplePcm16(pcm8k, 8_000, 16_000);
}

export function pcmToMulaw8k(pcm, sourceRate = 24_000) {
  const mono8k = resamplePcm16(pcm, sourceRate, 8_000);
  const mulaw = Buffer.alloc(mono8k.length / 2);
  for (let i = 0; i < mulaw.length; i += 1) {
    mulaw[i] = encodeMulawSample(mono8k.readInt16LE(i * 2));
  }
  return mulaw.toString('base64');
}
