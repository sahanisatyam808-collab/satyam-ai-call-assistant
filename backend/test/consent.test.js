import test from 'node:test';
import assert from 'node:assert/strict';
import { classifyConsent } from '../src/consent.js';

test('consent detection accepts explicit Hindi and English agreement', () => {
  assert.equal(classifyConsent('Haan ji'), 'granted');
  assert.equal(classifyConsent('Yes, I agree'), 'granted');
  assert.equal(classifyConsent('ठीक है'), 'granted');
  assert.equal(classifyConsent('हाँ'), 'granted');
});

test('consent detection rejects negative or ambiguous responses', () => {
  assert.equal(classifyConsent('No, do not record'), 'declined');
  assert.equal(classifyConsent('नहीं'), 'declined');
  assert.equal(classifyConsent('I am not sure'), 'unclear');
  assert.equal(classifyConsent('Maybe later'), 'unclear');
  assert.equal(classifyConsent('Maybe yes'), 'unclear');
  assert.equal(classifyConsent(''), 'unclear');
});
