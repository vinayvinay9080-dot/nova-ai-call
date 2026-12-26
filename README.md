# NOVA AI CALL 📞✦

**Multilingual AI phone call assistant — Built by Vinay**

NOVA AI CALL helps when you are busy: it identifies unknown callers,
silences suspected spam, helps when you reject a call with an honest
AI-assistant message, and gives you a natural-voice AI conversation
session in **Kannada, English, Kanglish, Hindi, Telugu, Tamil and
Malayalam**.

> **Honest Android limit:** a normal Android app cannot answer a SIM call
> and talk to the caller — Android does not allow third-party apps to
> inject audio into cellular calls. This free MVP does everything Android
> genuinely allows. Real AI talking calls need a telephony provider
> (Exotel / Plivo / Twilio) + paid minutes; provider-ready backend code is
> in [`backend/`](backend/) — **code only, not deployed**.

## Feature truth table

| Feature | Status |
|---|---|
| Call screening: known vs unknown caller | ✅ Implemented (needs Call Screening role + Contacts) |
| Spam/promotional suspected classification | ✅ Implemented (heuristic, labelled "suspected") |
| Silence suspected spam ring | ✅ Implemented (optional, never auto-reject) |
| Help when you reject / miss a call | ✅ Implemented (notification with actions) |
| AI message SMS (honest AI intro) | ✅ Implemented (manual tap, or auto if you enable + SMS permission; default OFF) |
| AI conversation session (mic + text) | ✅ Implemented in-app, clearly **not** a live cellular call |
| Kannada / English / Kanglish / Hindi / Telugu / Tamil / Malayalam | ✅ Auto-detect + reply in caller language (Gemini) |
| 10 natural voice packs with preview | ✅ Genuine Gemini TTS voices (uses your key/quota) |
| Voice preview without key / offline | ⚠️ Labelled phone-voice fallback |
| Live transcript + structured summary + history search/delete | ✅ Implemented (session transcript only, no secret recording) |
| Outgoing assistant: script + confirmation + dialer | ✅ Implemented (you talk) |
| Callback reminders | ✅ Implemented (local notification) |
| Personality + custom instructions + delivery instructions | ✅ Implemented |
| AI talking inside a real SIM call | ❌ Needs telephony provider (see `backend/`) |
| AI outgoing talking call | ❌ Needs telephony provider (see `backend/`) |
| Unlimited free AI calls | ❌ Not claimed — Gemini uses your own key/quota |

## First-use setup (Vinay)

1. Install `NOVA-AI-CALL-by-Vinay.apk` (allow install if Android asks).
2. Open **NOVA AI CALL → Settings**, paste your free Gemini key
   (Google AI Studio → Get API key), tap **Save key → Test key**.
   Your key stays only on your phone.
3. On **Home**, finish the setup checklist:
   - **Enable call screening** and choose NOVA AI CALL
   - Allow Contacts, Phone, Call log, Notifications
   - SMS + Microphone are optional
4. Pick your voice in **Voice Packs** (tap ▶ Preview).
5. Optional: in Settings, turn ON auto AI message on reject
   (needs SMS permission). Default is OFF — NOVA only notifies you.
6. Test: ask a friend with an unsaved number to call, reject it, and tap
   **Send AI message** on the notification.

## How it works

- **Unknown caller:** screening identifies the number, classifies it
  (unknown / suspected spam / delivery / business / urgent-repeat) and
  notifies you with **Call back / Send AI message / Dismiss**.
- **You reject:** NOVA checks the call log, then offers (or auto-sends, if
  you enabled it) an SMS that honestly says an AI assistant is helping and
  asks name, reason and urgency. It never shares OTP/personal data.
- **AI session (Calls tab):** mic/text conversation with Gemini, honest
  AI intro, delivery/appointment/unknown/service/spam handling, live
  transcript, end → structured summary saved to History.
- **Outgoing:** NOVA writes the script, you confirm, dialer opens.

## Tech stack (honest)

- Native Android (Java) + WebView UI — no Gradle/Kotlin-Compose toolchain
  was available in the build environment, so the verified build is the
  manual script below. Source layout follows a clean Android project
  (`android/app/src/main/...`) and can be imported into Android Studio by
  creating a new empty-views project and copying `android/app/src/main`
  plus `index.html`, `styles.css`, `app.js` into `assets/`.
- Android Telecom `CallScreeningService`, `RoleManager`
  (`ROLE_CALL_SCREENING`), phone-state receiver + call log, notifications,
  `SmsManager`, `SpeechRecognizer`, Gemini chat + Gemini TTS with
  phone-TTS fallback.
- Local storage only (private SharedPreferences). No Firebase, no backend
  needed for the MVP, no API keys in code/APK/repo.
- `backend/` — FastAPI provider-ready skeleton (not deployed).

Package: `com.vinay.novaaicall` • minSdk 26 (Android 8.0+) • targetSdk 35

## Build the APK

Needs JDK 17 + Android SDK (platform android-35, build-tools 35):

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
bash scripts/build-apk.sh
# -> dist/NOVA-AI-CALL-by-Vinay.apk (signed, verified)
```

Logic tests:

```bash
javac -encoding UTF-8 -d /tmp/nova-test \
  android/app/src/main/java/com/vinay/novaaicall/NovaLogic.java \
  tests/NovaLogicTest.java
java -cp /tmp/nova-test NovaLogicTest
```

## Privacy & safety

- AI always introduces itself as an AI assistant — never impersonates you.
- No secret recording; recording is OFF. Transcripts only from in-app
  sessions you start, deletable any time.
- Never shares OTP, passwords, banking or personal details.
- Confirmation required before outgoing calls; no payment/booking
  commitments by the AI.
- Delete all local data (including saved key) in Settings → Privacy.

---

**Built by Vinay** 👑
