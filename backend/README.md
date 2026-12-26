# NOVA AI CALL backend (code only, not deployed)

Built by Vinay.

Real AI talking calls (answering a SIM call and speaking to the caller)
are **not** possible from a normal Android app. They need:

1. A telephony provider account — Exotel, Plivo or Twilio
2. A virtual number / call-forwarding setup (KYC may be required in India)
3. Paid per-minute calling + speech/AI usage
4. This backend hosted somewhere public with HTTPS webhooks

## Run locally (for development only)

```bash
cd backend
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env   # fill your own values, never commit .env
uvicorn main:app --reload --port 8000
curl http://127.0.0.1:8000/health
```

Endpoints: `GET /health`, `POST /calls/outgoing` (requires
`user_confirmed: true`), `POST /webhooks/inbound`,
`POST /sessions/summary`.

The Android app in this repo works without this backend (free phone-only
MVP). This backend is only the future provider path.
