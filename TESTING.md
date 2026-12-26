# NOVA AI CALL — Testing

Built by Vinay. "Tested here" = verified in the build environment.
"Needs your phone" = must be checked on Vinay's Infinix with real calls.

| # | Area | Tested here | Needs your phone |
|---|---|---|---|
| 1 | Incoming unknown calls | Classification logic tests pass; screening service in manifest | Enable screening role, call from unsaved number, check notification |
| 2 | Incoming saved contacts | Known/delivery/business classification tests pass | Call from saved contact, confirm it rings normally |
| 3 | Kannada conversation | Language detection test (Kannada script) pass | AI session: speak Kannada, check reply + voice |
| 4 | English conversation | Detection test pass | AI session in English |
| 5 | Kanglish conversation | Detection test ("Sir mane alli iddira?") pass | AI session in Kanglish |
| 6 | Female voice packs | 5 distinct Gemini voice profiles in code | Preview each with your key, check natural sound |
| 7 | Male voice packs | 5 distinct Gemini voice profiles in code | Preview each with your key |
| 8 | Voice switching | Selection saved + used without restart (code path) | Switch voice mid-session, confirm next reply uses it |
| 9 | AI interruption | Speak generation invalidation in code | Start preview, tap another preview/mic, confirm old voice stops |
| 10 | Call summaries | Summary builder test pass; local fallback summary in code | End a session, check summary + History search/delete |
| 11 | Spam classification | 140/short-code/withheld/toll-free/repeat tests pass | Suspected spam call: ring silenced only if enabled, never rejected |
| 12 | Notifications | Notification actions wired in code | Unknown/reject alerts with Call back / Send AI message / Dismiss |
| 13 | Internet failure | Offline fallback reply + phone-voice fallback in code | Airplane mode: session reply + preview should fall back, no crash |
| 14 | Permission denial | Graceful denial handling in code (no crash paths) | Deny each permission, confirm app still opens and explains |
| 15 | User takeover | Dialer/callback actions in code | Tap Call back from notification, dialer opens with number |
| 16 | Outgoing confirmation | Confirm checkbox gates dialer button in code | Script → confirm → dialer opens; without confirm it stays disabled |
| 17 | Privacy / recording controls | No recording code; delete-all clears prefs incl. key (code) | Settings → Delete all data, confirm key/calls/history gone |

## Automated checks run in build environment

- `scripts/build-apk.sh` — signed APK builds, `apksigner verify` passes
- `aapt2 dump badging` — package/version/label check
- Manifest check — `CallScreeningService`, phone-state receiver and
  permissions present in the built APK
- `tests/NovaLogicTest.java` — classification, honest template, summary,
  language detection
- `python3 -m py_compile backend/main.py` — backend syntax
- `node --check app.js` — UI script syntax
- Secret grep — no API keys / keystore in published source
