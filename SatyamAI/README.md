# SATYAM AI — Incoming-call assistant starter

**Goal:** When another person calls the owner's phone, SATYAM AI should be able to handle that incoming call with a disclosed, soft and caring Hindi/Hinglish AI voice. When the owner places an outgoing call, the owner speaks personally; SATYAM AI does not place or speak on outgoing calls.

## Important: what this ZIP is (and is not)

This ZIP is a cleaned Android project starter for the agreed **incoming-calls-only** product. It is **not yet a working AI phone-answering app** and it does not contain a built APK. The current app screen explains the product scope and connection status. Do not present the prototype screen as proof that calls are being answered.

A real implementation needs a supported call-routing/telephony service and a voice backend (speech-to-text, AI response generation, text-to-speech). Android apps cannot freely capture both sides of ordinary cellular-call audio. Merely becoming the default dialer or answering a call does not grant that audio access. A compliant cloud-telephony/call-forwarding design may be needed, with carrier availability, costs, caller disclosure, and consent considered.

## Product behavior

- Incoming calls from other people: intended to be handled by SATYAM AI once telephony and backend integration are implemented.
- Outgoing calls placed by the owner: owner talks normally; AI does not take over.
- Voice: soft/caring female-sounding Hindi and Hinglish.
- Identity: the assistant must disclose that it is an AI.
- Recording: disabled by default; only enable where lawful and after clear caller consent.

## Build the Android starter APK

1. Open this `SatyamAI` folder in Android Studio (JDK 17).
2. Install Android SDK Platform 35 and the Android 35 build tools if prompted.
3. Sync Gradle.
4. Select **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
5. Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`.

The repository's GitHub Actions workflow can also build the debug APK after this folder is placed in the repository at `SatyamAI/` and the workflow is added under `.github/workflows/`.

## Next engineering phases

1. Choose and configure a compliant inbound call-routing provider (or supported carrier call-forwarding path).
2. Implement a backend session endpoint and provider webhook for inbound calls.
3. Add Hindi/Hinglish speech recognition, LLM turn handling, and natural Hindi TTS.
4. Add caller-facing AI disclosure and explicit recording-consent flow; keep recording off unless consent is received.
5. Add call summaries and a call-history screen.
6. Test with explicit consent and verify behavior on the target Android device/carrier.

No API keys, provider credentials, or private tokens should be committed to this project.
