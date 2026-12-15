# PROJECT NEO — Android prototype (v0.1)

This is a starter Android Studio project for the HMD Crest / Android 14.

## What this prototype does
- Shows a simple NEO screen with ARM and DISARM buttons.
- Starts a visible microphone foreground service after the user taps ARM.
- Uses a basic audio transient threshold to attempt finger-snap detection.
- After a detected snap, invokes Android speech recognition.
- Handles a few simple commands: open Chrome, open YouTube, open Settings, and search the web.
- Keeps an ongoing notification with a Disarm action while armed.

## Important limitations
- This is an early prototype, not a polished or reliable snap detector. Thresholds may need calibration for the HMD Crest and its microphone.
- Android's system microphone privacy indicator remains in effect.
- Android 14 requires microphone foreground services to be started while the app is visible and with microphone permission granted. Arm NEO from its open screen.
- Some manufacturers may stop background services due to battery management. Exempt NEO from battery optimization only if needed, and understand the battery trade-off.
- Speech recognition availability and offline support depend on installed Android speech services and language packs.
- This version does not include an online AI model, remote microphone streaming, or unrestricted phone control. It uses simple local command matching and Android intents.
- It does not secretly listen: microphone use occurs only while armed and is shown by Android's privacy indicators and the ongoing notification.

## Build
Open this folder in Android Studio, allow Gradle sync, then Build > Build Bundle(s) / APK(s) > Build APK(s).
Use JDK 17 and Android SDK platform 35.

## Install
Transfer the generated APK to the HMD Crest, open it, and allow installation from that source if Android asks. Install only builds you created or trust.

## First test
1. Open NEO.
2. Tap ARM NEO and grant microphone permission (and notification permission).
3. Keep the phone nearby and snap once.
4. Say "search SMT" or "open YouTube".
5. Tap DISARM in the app or the persistent notification to stop.
