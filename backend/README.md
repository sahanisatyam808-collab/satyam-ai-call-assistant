# SATYAM AI backend

Node.js backend for **incoming calls to a configured Twilio number**. It bridges Twilio bidirectional Media Streams to Gemini Live, asks for recording consent before it starts a Twilio recording, and saves an encrypted call summary and call metadata in PostgreSQL. It does not create, place, or answer outbound calls.

The Android app checks backend reachability and can display saved call summaries after owner sign-in. It does not answer cellular calls itself: route incoming calls through a supported carrier call-forwarding setup or a Twilio number. Outgoing calls remain with the owner.

## Requirements

- Node.js 22+
- PostgreSQL 14+
- A Twilio account and inbound-capable Twilio phone number
- A Google AI Studio API key with access to the Gemini Live model
- A public HTTPS endpoint with WebSocket support (`wss://`)

## Install and configure

```sh
cd backend
npm ci
cp .env.example .env
```

Set every credential in `.env`; do not commit it. Generate four independent secrets, running these commands separately:

```sh
openssl rand -base64 32
openssl rand -hex 32
openssl rand -hex 32
openssl rand -hex 32
```

Use the first value for `DATA_ENCRYPTION_KEY`, and the three hex values for `ADMIN_API_TOKEN`, `OWNER_ACCESS_CODE`, and `SESSION_JWT_SECRET`. Keep these values private and independent. Set `DATABASE_URL`, `DATABASE_SSL`, Twilio credentials/number, Google API key, and `PUBLIC_BASE_URL` (the public HTTPS origin, with no path). In production use a TLS-enabled database and set `DATABASE_SSL=true`. `DATABASE_URL` should use the reachable database host.

Create the schema and start the service:

```sh
psql "$DATABASE_URL" -f db/schema.sql
npm start
```

For local development, expose the service through an HTTPS/WSS tunnel, set that tunnel's origin as `PUBLIC_BASE_URL`, and set the Twilio webhook URLs to the tunnel URLs. `npm run dev` restarts the server when source files change.

## Twilio setup

Configure the Twilio phone number's **incoming voice webhook** as:

- URL: `https://YOUR_HOST/twilio/voice`
- Method: `POST`

Configure the number's **call status callback** as `https://YOUR_HOST/twilio/status` with `POST`, including the `completed` status. Twilio signature checks use the configured public URL; reverse proxies must preserve the externally configured URL. The service rejects requests unless the Twilio signature is valid, `Direction` is exactly `inbound`, and `To` matches `TWILIO_PHONE_NUMBER`.

The voice webhook returns `<Connect><Stream>` TwiML, adding caller metadata as encrypted-at-rest stream parameters. The stream supports only mono 8 kHz μ-law audio. The websocket handshake is also signature-checked. No endpoint in this project initiates calls.

## Consent and data handling

SATYAM AI first discloses that it is an AI and asks in Hindi/Hinglish for clear recording consent. Live speech is sent to Gemini to answer the call and determine whether consent was given; this processing is not saved by this service before consent. Only a clear affirmative response starts Twilio recording. A decline or unclear answer does not start recording or save a transcript or summary. If Twilio cannot start the recording, the assistant tells the caller and does not save a summary.

After consent, live Gemini transcripts are held in memory (capped by `MAX_TRANSCRIPT_CHARS`) for the summary; raw audio is never written to this server's disk. When Twilio reports that its recording is complete, the service deletes it; a periodic cleanup worker retries failed or missed deletion callbacks. The Twilio recording SID is kept privately only to perform that deletion and is not exposed by the API. Caller number, called number, and summary are encrypted with AES-256-GCM before database writes; PostgreSQL should also use encrypted storage and TLS. Call SID, times, duration, consent, and recording status remain queryable metadata. Without consent the service still stores these basic call details, but no transcript or summary.

Recording and transcription laws vary. Configure notices/retention to comply with the applicable law and get legal advice before production use. Verify Twilio and Google processing locations and terms for your deployment.

## HTTP API

- `GET /api/v1/health` — public liveness plus database readiness, used by Android.
- `POST /api/v1/auth/session` — exchange `{"accessCode":"..."}` for a 15-minute owner session. Rate-limited to five attempts per IP per 15 minutes.
- `GET /api/v1/calls?limit=50` — call history, requires a short-lived owner session or `Authorization: Bearer $ADMIN_API_TOKEN`; limit is 1–100.
- `GET /api/v1/calls/:callSid` — one call, same authorization.

Do **not** put either `ADMIN_API_TOKEN` or `OWNER_ACCESS_CODE` in Android source or an APK. The app asks the owner to enter the access code, sends it over HTTPS, and keeps only the returned short-lived session token in memory. The response includes caller/called numbers and summaries and should be handled as private data.

Server-side example:

```sh
curl -H "Authorization: Bearer $ADMIN_API_TOKEN" \
  "https://YOUR_HOST/api/v1/calls?limit=20"
```

## Android app

Build the starter app with the public backend origin:

```sh
cd ../SatyamAI
./gradlew assembleDebug -PbackendBaseUrl=https://YOUR_HOST
```

The app's status card requests `GET /api/v1/health` over HTTPS. Its **Call summaries** screen accepts the owner access code and fetches recent calls using a short-lived session; neither the access code nor session token is built into the APK or persisted. The backend origin is a build-time property and contains no credentials. The app does not access phone-call audio, and Android's INTERNET permission does not grant cellular audio capture.

## Test and deploy

Run focused unit tests:

```sh
cd backend
npm test
```

Create and run a production image from this directory:

```sh
docker build -t satyam-ai-backend .
docker run --env-file .env -p 8080:8080 satyam-ai-backend
```

In production, provide variables through the platform's secret manager rather than a checked-in `.env`; `DATABASE_URL` must resolve from the container. Apply `db/schema.sql` once against the production database. Deploy behind a stable HTTPS endpoint that supports WebSocket upgrades and keep the service available during calls. Set Twilio's incoming Voice webhook and completed-call status callback to the deployed origin, then verify both `/api/v1/health` and an actual consented/declined test call before enabling call forwarding.

The phone-number routing and Android carrier call-forwarding behavior depend on carrier/country support and are not configured by this backend.

## Railway deployment

From the repository root, the `railway.toml` file uses `backend/Dockerfile` and enables the `/api/v1/health` health check. Add a PostgreSQL plugin, copy its `DATABASE_URL`, and add the following variables in the Railway service:

- `NODE_ENV=production`
- `PORT=8080`
- `PUBLIC_BASE_URL=https://YOUR_RAILWAY_SERVICE.up.railway.app`
- `DATABASE_SSL=true` only if the supplied PostgreSQL URL requires TLS
- `TWILIO_ACCOUNT_SID`
- `TWILIO_AUTH_TOKEN`
- `TWILIO_PHONE_NUMBER`
- `GEMINI_API_KEY`
- `GEMINI_LIVE_MODEL=gemini-2.5-flash-native-audio-latest`
- `GEMINI_SUMMARY_MODEL=gemini-2.5-flash`
- `DATA_ENCRYPTION_KEY`
- `ADMIN_API_TOKEN`
- `OWNER_ACCESS_CODE`
- `SESSION_JWT_SECRET`

Do not place credentials in `railway.toml` or the repository. Apply `backend/db/schema.sql` once to the Railway PostgreSQL database. After the first deployment, set Twilio's voice and status callbacks to:

- Voice: `https://YOUR_RAILWAY_SERVICE.up.railway.app/twilio/voice`
- Status: `https://YOUR_RAILWAY_SERVICE.up.railway.app/twilio/status`
- Recording callback: configured automatically at `/twilio/recording-status`

Twilio's signed voice webhook starts the call stream; every stream start carries a ten-minute call-specific HMAC token generated by the backend.
