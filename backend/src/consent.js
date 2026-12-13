const negativePattern = /\b(?:no|nope|nah|nahi|nahin|mat)\b|\b(?:don't|do not)\s+(?:want|record|agree|consent)\b|\bnot\s+(?:comfortable|okay|agree|consent)\b|नहीं|मत/i;
const ambiguousPattern = /\b(?:maybe|perhaps|not sure|unsure|don't know|do not know|if|unless|but|however)\b|शायद|पता नहीं/i;
const positivePattern = /\b(?:yes|yeah|yep|haan|ha|ji|okay|ok|sure|agree|consent|theek hai|manzoor)\b|हाँ|हां|जी|ठीक है|मंजूर/i;

export function classifyConsent(transcript) {
  const text = transcript.trim();
  if (!text) return 'unclear';
  if (negativePattern.test(text)) return 'declined';
  if (ambiguousPattern.test(text)) return 'unclear';
  if (positivePattern.test(text)) return 'granted';
  return 'unclear';
}
