# SATYAM AI — Private voice assistant

SATYAM AI supports direct, in-app voice conversations with Gemini, with a Chats/You layout, saved conversation transcripts, session summaries, optional incoming-call summaries from a configured backend, language and voice-style settings, and setup instructions. The Android app does not answer, intercept, or record SIM/cellular calls.

## What this Android app does

In-app conversations work without a deployed backend or Railway service. Configure an HTTPS backend URL under **You** only if you want to view summaries from calls handled by that already-deployed backend.

Add your own Gemini API key under **You**. It is encrypted using AES-GCM with a key held by Android Keystore; it is not embedded in the APK or logged. The app sends conversation text directly to Google's Gemini API over HTTPS; Google API usage and billing terms apply to your key. Questions about who made the assistant always receive the exact answer: `Mujhe Satyam Nishad ne banaya hai.`

Conversation transcripts and session-summary metadata are cached privately on-device. Optional Supabase sync uses anonymous per-install authentication and owner-scoped row-level security; project URL, anon/publishable key, and session tokens are encrypted with Android Keystore. Enable anonymous sign-ins in Supabase Auth, create the `assistant_chats` and `assistant_sessions` tables and policies by running [`supabase/schema.sql`](supabase/schema.sql) in the Supabase SQL editor, then enter the project URL and anon/publishable key under **You → Supabase sync**. Anonymous sync is tied to this app installation; it does not provide account-based transfer between devices. The Supabase anon key is a client key, not a service-role key. Audio files and filenames are never synced.

Voice input uses Android's speech-recognition service and voice output uses Android Text-to-Speech. Voice-conversation sessions retain the transcript in the private chat cache, plus a timestamp, duration, and completed exchange count; they do not retain microphone audio. Language and voice-style settings control the recognition locale, speech locale, speech rate, and pitch. Because Android speech recognition and a recorder cannot reliably share the microphone, audio recording is a separate audio-only session mode and does not run Gemini conversation recognition at the same time. The first session requests microphone permission.

Audio-only session recordings are saved under the app's private `filesDir/recordings` directory, with generated filenames referenced from the private session history. They can be listed and played only inside the app; they are not written to MediaStore, external/public storage, or the Files app. The app does not offer sharing or export, and does not request public-storage permissions. Recordings never sync to Supabase. Recording errors are shown in the app; if audio cannot be finalized, the session metadata is still saved without a play option.

## Build the Android starter APK

This project uses Gradle 8.9, Android Gradle Plugin 8.7.3, Kotlin 2.0.21, and Android SDK Platform 35. **Use JDK 17** for Gradle; JDK 27 is not supported by this Android Gradle Plugin. In Android Studio, set **Settings → Build Tools → Gradle → Gradle JDK** to JDK 17.

From this directory, build with:

```sh
./gradlew --no-daemon clean assembleDebug
```

GitHub Actions runs this build with JDK 17 on pull requests and pushes to `main`. Download `satyam-ai-debug-apk` from the workflow run's **Artifacts** to get the APK.

1. Open this `SatyamAI` folder in Android Studio.
2. Install Android SDK Platform 35 and the Android 35 build tools if prompted.
3. Sync Gradle.
4. Select **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
5. Debug APK output: `app/build/outputs/apk/debug/app-debug.apk`.

No Railway deployment, backend URL, or server is required for these in-app conversations.
