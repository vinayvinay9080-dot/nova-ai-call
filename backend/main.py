"""NOVA AI CALL backend skeleton. Built by Vinay.

CODE ONLY - NOT DEPLOYED.

This FastAPI service is the provider-ready path for REAL AI talking calls.
A normal Android app cannot talk inside a SIM/cellular call, so real
incoming/outgoing AI conversation needs a telephony provider
(Exotel / Plivo / Twilio) with a virtual number or call forwarding,
plus paid per-minute usage, KYC where required, and a hosted backend.

Nothing here runs until Vinay creates provider + hosting accounts,
fills .env from .env.example, and deploys it himself.
No secrets are stored in this repository.
"""

from __future__ import annotations

import os
from abc import ABC, abstractmethod
from typing import Any

from fastapi import FastAPI, Header, HTTPException, Request
from pydantic import BaseModel

app = FastAPI(title="NOVA AI CALL backend", version="0.1.0")

API_TOKEN = os.environ.get("NOVA_API_TOKEN", "")
GEMINI_API_KEY = os.environ.get("GEMINI_API_KEY", "")
TELEPHONY_PROVIDER = os.environ.get("TELEPHONY_PROVIDER", "none")


def require_token(authorization: str | None) -> None:
    """Simple bearer-token auth placeholder for the mobile app."""
    if not API_TOKEN:
        raise HTTPException(503, "Backend not configured: set NOVA_API_TOKEN")
    if authorization != f"Bearer {API_TOKEN}":
        raise HTTPException(401, "Unauthorized")


class TelephonyProvider(ABC):
    """Adapter interface. Implement one subclass per provider."""

    @abstractmethod
    async def place_call(self, to_number: str, script: str) -> dict[str, Any]:
        """Place an AI outgoing call. Requires user confirmation upstream."""

    @abstractmethod
    async def handle_inbound(self, payload: dict[str, Any]) -> dict[str, Any]:
        """Handle an inbound call webhook (answer, stream audio, hang up)."""


class NotConfiguredProvider(TelephonyProvider):
    async def place_call(self, to_number: str, script: str) -> dict[str, Any]:
        raise HTTPException(
            501,
            "No telephony provider configured. Real AI talking calls need "
            "Exotel/Plivo/Twilio account, number and paid minutes.",
        )

    async def handle_inbound(self, payload: dict[str, Any]) -> dict[str, Any]:
        raise HTTPException(501, "No telephony provider configured.")


def get_provider() -> TelephonyProvider:
    # TODO(Vinay): add ExotelProvider / PlivoProvider / TwilioProvider here
    # after creating the provider account. Keep keys in .env only.
    return NotConfiguredProvider()


class OutgoingCallRequest(BaseModel):
    to_number: str
    purpose: str
    script: str
    user_confirmed: bool = False


class SummaryRequest(BaseModel):
    caller: str
    call_type: str
    language: str
    transcript: list[dict[str, str]]


@app.get("/health")
async def health() -> dict[str, Any]:
    return {
        "ok": True,
        "service": "nova-ai-call-backend",
        "deployed": False,
        "telephony_provider": TELEPHONY_PROVIDER,
        "gemini_configured": bool(GEMINI_API_KEY),
    }


@app.post("/calls/outgoing")
async def outgoing_call(
    body: OutgoingCallRequest,
    authorization: str | None = Header(default=None),
) -> dict[str, Any]:
    require_token(authorization)
    if not body.user_confirmed:
        raise HTTPException(400, "User confirmation is required before calling")
    provider = get_provider()
    return await provider.place_call(body.to_number, body.script)


@app.post("/webhooks/inbound")
async def inbound_webhook(request: Request) -> dict[str, Any]:
    payload = await request.json()
    provider = get_provider()
    return await provider.handle_inbound(payload)


@app.post("/sessions/summary")
async def make_summary(
    body: SummaryRequest,
    authorization: str | None = Header(default=None),
) -> dict[str, Any]:
    require_token(authorization)
    # TODO: call Gemini here (server-side key) for a structured summary.
    # The Android MVP already does summaries on-device with the user's key.
    caller_lines = [m.get("text", "") for m in body.transcript
                    if m.get("role") == "caller"]
    return {
        "caller": body.caller,
        "type": body.call_type,
        "language": body.language,
        "status": "Completed",
        "summary": " ".join(caller_lines) or "No caller message recorded.",
        "needs_response": True,
    }
