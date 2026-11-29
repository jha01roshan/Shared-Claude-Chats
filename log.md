# Session Log

Format: one entry per session, newest appended at the bottom. Read this before starting new work (other IDEs may have changed the project).

---

## 2026-11-29 | Claude Sonnet 5.5 (claude-sonnet-5-5) | Claude Code cloud session

**Ask:** Very simple Android MVP. Pick a paired Bluetooth device from a list, then whatever is spoken into the phone mic plays through that Bluetooth headphone (for a parent with hearing loss). Build and deploy over Wi-Fi/USB debugging.

**Approach:**
- New folder `bt-mic-app/` in this repo (plain Java, no AndroidX/Kotlin, minSdk 26, targetSdk 34).
- Flow: "Choose headphone" -> ask mic + Bluetooth permissions -> list paired devices -> tap one -> streaming starts immediately.
- Audio: `AudioRecord` (phone mic, 44.1 kHz mono) -> `AudioTrack` (low-latency), routed to the chosen device via `setPreferredDevice` (matched by Bluetooth address).
- Screen is kept on while open (Android silences mic capture for background apps without a foreground service).
- Installed Android SDK (platform 34, build-tools 34.0.0) into `/opt/android-sdk` in the cloud container; built with Gradle wrapper 8.14.3 + AGP 8.5.2.

**Accomplished:**
- `./gradlew assembleDebug` succeeds; debug APK committed at `bt-mic-app/BTMic-debug.apk`.
- NOT tested on a real phone/headphone (cloud container has no device).
- NOT deployed: cloud session cannot reach the phone; user installs with `adb install -r BTMic-debug.apk`.

**Known limits / next ideas (not built, by design):** A2DP adds ~150-300 ms delay; no volume boost; stops if app leaves foreground/screen off; no auto-reconnect.
