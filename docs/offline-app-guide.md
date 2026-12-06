# Offline app guide

Open **AI → App Guide**, and select **Offline app guide** in the provider selector.
Ask in Persian or English, for example:

- تایم‌فریم FVG را چطور تنظیم کنم؟
- How do I enable candle confirmations?
- How do I cancel an alert line?

The bundled guide matches app-help topics and returns local instructions. It is
not an on-device general language model and does not execute tools, inspect
images, fetch markets or change settings. Unknown questions get a topic menu,
not a fabricated answer. Short follow-ups can reuse the previous user's topic.
It requires no API key, network request or model download. Remote web clients
still need their usual connection to the phone.

Online providers remain available through the existing key settings. The same
English product reference is added to their system context so they can explain
the app too. If a selected provider has no saved key, text chat falls back to the
clearly labelled local guide. Provider authentication/network failures with a
saved key remain visible; they are not disguised as online answers.

The legacy provider ID `demo` and model ID `dossier-demo` remain unchanged for
saved-settings compatibility; their display names now identify the real guide.

Tests:
- `bash tools/tests/run-app-guide.sh` (Kotlin compiler and Java required)
- `python3 tools/tests/check-app-guide-wiring.py` (source-level integration guards)

Android rendering and touch behavior still require a device/emulator smoke test.
