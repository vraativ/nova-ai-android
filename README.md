# Nova AI — Original Android Voice & Screen Companion

A clean-room, original Kotlin + Jetpack Compose Android AI companion built with:

- **3 Futuristic 3D Orb Companions** (`Nova`, `Helios`, `Vega`) in a swipeable carousel with calm posture & live RMS equalizer bars.
- **Real-Time Gemini Live Audio (`v1beta` `BidiGenerateContent`)** using `gemini-live-1` (default voice `Fola`), 16 kHz PCM16 uplink with hardware AEC/NS/AGC, 24 kHz PCM16 streaming downlink, native barge-in flush, tool calling, live Hindi/Hinglish/English captions, and 16s stall watchdog.
- **Floating Orb Overlay Service** (`SYSTEM_ALERT_WINDOW`) with draggable bubble, live status ring, single-tap Live Voice toggle, double-tap open app, and numbered screen badges.
- **Universal Voice Screen Control (`sideload` flavor)** via `NovaAccessibilityService` with `CrossScriptMatcher` (exact, role-stripped, Devanagari Hindi ↔ English transliteration, consonant-skeleton fuzzy, strict tie rejection) and `SafetyGate` single-use confirmation before Send/Pay/Delete/Transfer.
- **SQLite WAL Memory Vault** with `PRAGMA busy_timeout = 3000`, `SecretGuard` blocking OTP/PIN/passwords/API keys/cards, and live context seeding.
- **Offline On-Device OCR** using ML Kit (Latin + Devanagari Hindi).
- **Local Loopback MCP Bridge** (`127.0.0.1:8789..8799/mcp`) with rotatable Bearer token and JSON-RPC 2.0 tools (`nova.status`, `nova.memory.list`, `nova.memory.save`, `nova.screen.read`, `nova.screen.tap`, `nova.say`).

## Product Flavors

| Flavor | App Name | Screen Control / Accessibility | Best For |
| --- | --- | --- | --- |
| `sideload` | **Nova AI** | Yes | Full voice screen control & numbered tap |
| `voiceLite` | **Nova AI Lite** | No (0 EFP permissions) | Clean sharing via WhatsApp/Telegram without Play Protect blocks |

## Build Commands

```bash
gradle testSideloadDebugUnitTest testVoiceLiteDebugUnitTest
gradle assembleSideloadDebug assembleVoiceLiteDebug
```
