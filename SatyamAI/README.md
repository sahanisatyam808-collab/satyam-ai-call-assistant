# SATYAM AI — Incoming-call assistant starter

**Goal:** When another person calls the owner's phone, SATYAM AI should be able to handle that incoming call with a disclosed, soft and caring Hindi/Hinglish AI voice. When the owner places an outgoing call, the owner speaks personally; SATYAM AI does not place or speak on outgoing calls.

## What this Android app does

This project is the Android client starter for the agreed **incoming-calls-only** product. Its status card checks whether the configured backend health endpoint is reachable; this alone does not prove that Twilio routing is configured or that calls are being answered.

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

## Connect to the backend

The Node.js/Twilio/Gemini backend and complete setup guide are in [`../backend/README.md`](../backend/README.md). Build with the backend's public HTTPS origin as a Gradle property:

```sh
./gradlew assembleDebug -PbackendBaseUrl=https://YOUR_BACKEND_HOST
```

The app checks the public health endpoint and has a **Call summaries** screen. The owner enters the backend's `OWNER_ACCESS_CODE`; the app exchanges it over HTTPS for a short-lived token held only in memory. No API key, admin token, or owner code is embedded in the APK. Incoming telephony routing/carrier forwarding must still be configured separately. Android cannot freely capture ordinary cellular-call audio, and outgoing owner calls are not handled by SATYAM AI.
