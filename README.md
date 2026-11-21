# Seenu

My personal Android assistant for one phone (CMF Phone 2 Pro, Android 16), sideloaded with adb.
Seenu helps my parents reach me and wakes me up when they call.

## What it does

- **Morning wake-up (5–9 AM):** the 2nd call from Mom or Dad (normal or WhatsApp) turns silent mode off and sets full volume. If I still don't answer, a wake-up screen talks until I say "I'm awake".
- **Replies to Mom & Dad** on WhatsApp and SMS/RCS, in the same language they wrote (Tanglish or English). It only replies when they say "Seenu" or when my status is on (Class, Driving, …). Replies come from Gemini, with templates as a fallback.
- **Honest and private:** it never makes things up and never shares who I'm talking to. If it doesn't know, it asks me in a silent popup with a text box, then tells them my answer.
- **Today's info:** notes with the time added automatically, plus quick-add suggestions that learn my daily habits.
- **Missed call → SMS**, and a loud alert for urgent messages.
- **Main ON/OFF switch**, and an Electric/Matrix colour picker.

## Tech

Kotlin, Jetpack Compose (Material 3), Navigation 3, adaptive navigation (bar/rail), edge-to-edge.
AGP 9 with built-in Kotlin, compileSdk 37, minSdk 33. It uses a `NotificationListenerService` for calls and messages.
The Gemini API key, contacts and notes are stored **only on the phone** (SharedPreferences), never in this repo.

## Build and install

```sh
./gradlew testDebugUnitTest assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell cmd notification allow_listener com.jarvis.assistant/com.jarvis.assistant.JarvisListener
```

The release build is signed with the local debug key (personal sideload only).

## Fonts

Anton and JetBrains Mono are under the SIL Open Font License 1.1. See [licenses/](licenses/).
