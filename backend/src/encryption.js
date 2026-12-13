import { createCipheriv, createDecipheriv, randomBytes } from 'node:crypto';
import { config } from './config.js';

const PREFIX = 'v1';

export function encrypt(value) {
  if (value == null) return null;
  const iv = randomBytes(12);
  const cipher = createCipheriv('aes-256-gcm', config.encryptionKey, iv);
  const ciphertext = Buffer.concat([cipher.update(String(value), 'utf8'), cipher.final()]);
  return [PREFIX, iv.toString('base64'), cipher.getAuthTag().toString('base64'), ciphertext.toString('base64')].join('.');
}

export function decrypt(value) {
  if (value == null) return null;
  const [version, ivText, tagText, ciphertextText] = value.split('.');
  if (version !== PREFIX || !ivText || !tagText || !ciphertextText) {
    throw new Error('Stored encrypted value has an unsupported format');
  }
  const decipher = createDecipheriv('aes-256-gcm', config.encryptionKey, Buffer.from(ivText, 'base64'));
  decipher.setAuthTag(Buffer.from(tagText, 'base64'));
  return Buffer.concat([
    decipher.update(Buffer.from(ciphertextText, 'base64')),
    decipher.final(),
  ]).toString('utf8');
}
