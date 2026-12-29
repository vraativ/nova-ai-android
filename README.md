# Nova AI v2.0.0 — Android AI Voice & Screen Companion

A complete, original Kotlin + Jetpack Compose Android AI companion built with:

- **3 Custom 3D Orb Companions** (`Nova`, `Helios`, `Vega`) in a swipeable carousel with grounded posture & live RMS equalizer bars.
- **Real-Time Gemini Live Audio (`v1beta` `BidiGenerateContent`)** using `gemini-live-1` (auto-fallback to `gemini-4-live` on HTTP 429), default voice `Fola`, jitter-free queued `24 kHz` PCM16 playback, hardware AEC/NS/AGC `16 kHz` uplink, `AudioFocusRequest`, instant barge-in flush, full tool calling, API key verifier in Settings, and `16s` stall watchdog.
- **Zero-Key Offline Quick Mic & `LocalCommandRouter`** — Instant Hindi/Hinglish/English commands even without an API key or internet: torch ON/OFF, open any installed app dynamically (`CrossScriptMatcher`), volume/media control, alarms/timers, battery/time, screen scroll/swipe/back/home/recents/notifications, numbered tap, live screen OCR, and SQLite memory! Plus strict zero-overlap Android `SpeechRecognizer` + `TextToSpeech` fallback.
- **Floating Orb Quick-Action Dock (`FloatingOrbService`)** — Android 14/15 safe foreground startup (`SPECIAL_USE`), magnetic edge-snapping drag, tap-to-open quick dock (`Talk`, `# Tap`, `Back`, `App`, `Close`), double-tap open app, and numbered screen badges.
- **Universal Voice Screen Control (`sideload` flavor)** — `NovaAccessibilityService` with password/PIN masking, semantic `ACTION_CLICK` + fast `32ms` gesture fallback, `type_text`, horizontal swipe, live Android 11+ `takeScreenshot` OCR, `CrossScriptMatcher`, and `SafetyGate` single-use confirmation before Send/Pay/Delete/Transfer.
- **In-App Restricted Setting Unlock Wizard** — Clear Hindi + English 20-second guide with direct **Open App Info (`⋮` → Allow restricted settings)** & **Accessibility** buttons for Android 13–16 (Infinix/Tecno/OneUI/ColorOS).
- **SQLite WAL Memory Vault + `SecretGuard`** with instant search, plus **Offline ML Kit OCR** (Latin + Devanagari Hindi) for both picked images and live screen capture.
- **Local Loopback MCP Bridge** (`127.0.0.1:8789..8799/mcp`) with rotatable Bearer token.

## Product Flavors

| Flavor | App Name | Screen Control / Accessibility | Best For |
| --- | --- | --- | --- |
| `sideload` | **Nova AI** | Yes | Full autonomous voice screen control, live screen OCR & numbered tap |
| `voiceLite` | **Nova AI Lite** | No (0 EFP permissions) | Clean Play Protect / WhatsApp sharing |

## Build Commands

```bash
gradle testSideloadDebugUnitTest testVoiceLiteDebugUnitTest
gradle assembleSideloadDebug assembleVoiceLiteDebug
```
