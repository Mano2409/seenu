<div align="center">

<img src="docs/screenshots/icon.png" width="96" alt="Seenu app icon" />

# Seenu

**A personal Android assistant that wakes me up when my parents call, and answers them honestly when I can't.**

Kotlin · Jetpack Compose · Navigation 3 · Gemini · single-device, sideloaded

</div>

<p align="center">
  <img src="docs/screenshots/home.png" width="23%" alt="Home: main switch, status, today's info" />
  <img src="docs/screenshots/replies.png" width="23%" alt="Replies settings" />
  <img src="docs/screenshots/popup-ask.png" width="23%" alt="Ask popup with a text box" />
  <img src="docs/screenshots/look.png" width="23%" alt="Setup: colour picker and checklist" />
</p>

---

## The problem

Two things kept happening every week:

1. **Missed wake-up calls.** My parents call between 5 and 9 AM to wake me up. My phone is on silent, so I sleep through all of it.
2. **Unanswered messages.** When I'm in class or driving, Amma's *"Mano enga?"* sits unread for hours and she worries.

Off-the-shelf auto-responders didn't fit. They reply to everyone, can't speak Tanglish (Tamil written in English letters), and will happily make things up. I wanted something narrow, honest, and under my control.

## What it does

| | Feature | Behaviour |
|---|---|---|
| ☀️ | **Wake-up escalation** | From 5–9 AM, the **2nd call** from Mom *or* Dad within 30 min (normal or WhatsApp) turns off silent mode and sets full volume. If that call is also missed, a full-screen wake screen speaks *"Good morning, Mano… Amma is calling you"* in a loop until I say **"I'm awake"** (on-device speech recognition). |
| 💬 | **Replies, only when asked** | Replies on WhatsApp and SMS/RCS **only when they address Seenu by name** (*"Seenu, Mano enga?"*) or when I've set a status (Class, Driving…). All other messages are left for me. |
| 🗣️ | **Same language back** | Tanglish in → Tanglish out, English in → English out. |
| 🤝 | **Honest by design** | It never invents facts. If it doesn't know, it says *"I'll ask Mano"*, shows me a silent popup with a text box, then relays my answer. It never shares private things (who I'm talking to, etc.). |
| 📝 | **Today's info** | Timestamped notes (*"1:15 PM — ate lunch"*) that replies can draw on. Quick-add chips **learn my routine**: things I log around a given hour are suggested again at that hour. |
| 🚨 | **Urgent → loud alert** | Messages that look urgent are never auto-answered. They raise a loud alert instead. |
| 📵 | **Missed call → SMS** | One polite SMS per person per 30 min (not during wake-up hours). |
| 🔘 | **Kill switch** | One main switch turns everything off and undoes in-progress actions (restores volume, closes the wake screen, cancels pending SMS). |

<p align="center">
  <img src="docs/screenshots/wakeup.png" width="23%" alt="Wake-up settings" />
  <img src="docs/screenshots/popup-tell.png" width="23%" alt="Tell popup: Amma wants you to call" />
  <img src="docs/screenshots/matrix.png" width="23%" alt="Matrix theme" />
</p>

## Architecture

There is no server. Everything runs on the phone. The only network call is to the Gemini API, and only for the text of a reply.

```mermaid
flowchart LR
    subgraph Phone
        NL["JarvisListener<br/>(NotificationListenerService)"]
        PS["Phone-state receiver<br/>(registered by the listener)"]
        WU["WakeUp<br/>call counting · volume · wake screen"]
        RP["Replies<br/>decide · rate-limit · send"]
        RR["ReplyRules / WakeRules<br/>pure, unit-tested logic"]
        ST[("Store<br/>SharedPreferences<br/>key · contacts · notes")]
        UI["Compose UI<br/>Home · Replies · Wake-up · Setup"]
        POP["PopupActivity<br/>silent ask/tell window"]
    end
    WA["WhatsApp / Google Messages<br/>notifications"] --> NL
    CALL["Incoming calls"] --> PS
    NL --> WU
    PS --> WU
    NL --> RP
    RP --> RR
    WU --> RR
    RP -->|"reply text only"| GEM["Gemini API"]
    RP -->|"RemoteInput direct reply / SMS"| OUT["Amma & Appa"]
    RP --> POP
    UI <--> ST
    RP <--> ST
```

### Why a `NotificationListenerService`

It's the one supported way for a sideloaded app to **see** WhatsApp and RCS messages **and** reply through the notification's own `RemoteInput` action. That means no accessibility-service scraping and no unofficial WhatsApp APIs. The same service also hosts the phone-state receiver, so a single long-lived component (battery-exempt) covers calls and messages.

### Reply decision path

```mermaid
flowchart TD
    M["Message from Amma/Appa"] --> U{"Looks urgent?"}
    U -- yes --> A["🚨 Loud alert to me<br/>no auto-reply"]
    U -- no --> C{"Said 'Seenu'<br/>or my status is on?"}
    C -- no --> Q["Stay quiet:<br/>it's for me"]
    C -- yes --> K{"Just 'ok' / 👍?"}
    K -- yes --> Q
    K -- no --> R{"Rate limits OK?<br/>≥30 s gap · ≤15/hour"}
    R -- no --> W["Wait, then answer<br/>the newest message"]
    R -- yes --> G["Gemini reply<br/>(same language, facts only<br/>from status + today's info)"]
    G --> S{"Safety check<br/>no links / money / bad JSON"}
    S -- fail --> T["Template reply"]
    S -- pass --> SEND["Send via RemoteInput<br/>or SMS"]
    T --> SEND
    G -. "doesn't know" .-> P["Silent popup to me<br/>with a text box"]
    P --> F["My answer → today's info<br/>→ follow-up to Amma"]
```

## Design decisions

| Decision | Why |
|---|---|
| **Opt-in by name ("Seenu")** instead of "reply to everything" | My parents stay in control and always know when they're talking to the assistant. Normal family chats are never hijacked. |
| **Facts come only from my status and today's notes** | The model is told to answer *only* from these. Anything else becomes *"I'll ask Mano"*. With no status set, it says *"away from the phone"* rather than an invented *"busy"*. |
| **Output validation after the LLM** | Replies containing links or money amounts, or unparseable JSON, are dropped for a deterministic template. The model is never the last line of defence. |
| **Hard rate limits** (30 s gap, 15 replies/hour/person, SMS 1 per 30 min) | Guards against reply loops between two automated systems and against surprise bills. |
| **No call answering** | Answering calls programmatically on Android is fragile, and a robot voice answering my mother is the wrong experience. Escalating *my* attention is enough. |
| **Wake screen has a 15-minute safety limit** | A bug must never leave an alarm screaming. Back is disabled, but a hard timeout ends it. |
| **Secrets stay on the device** | The Gemini key, contacts and notes live only in app-private SharedPreferences (`allowBackup=false`). Nothing personal is in this repo. |
| **Gemini 3.5 Flash-Lite, `thinkingLevel: minimal`** | ~1–2 s replies instead of 12–25 s, with one retry on 503/429. Templates cover outages. |
| **Pure rule objects** (`ReplyRules`, `WakeRules`) | Language detection, topic detection, call counting and suggestions are plain Kotlin with no Android types, so they're fast to unit-test. |

## UI

Built with **Jetpack Compose + Material 3**:

- **Navigation 3** with a separate back stack per tab, saved across process death.
- **Adaptive navigation** (`NavigationSuiteScaffold`): a bottom bar on phones, a rail on tablets and unfolded foldables.
- **Edge-to-edge** with `WindowInsetsRulers` (`fitInside(SafeDrawing)`), so there's no double padding and the IME is handled.
- **Custom design system**: near-black grid backdrop (drawn once in `drawWithCache`), Anton + JetBrains Mono, terminal-window cards, and **Electric / Matrix** accents switchable at runtime through snapshot state.
- **Adaptive launcher icon** with a monochrome layer for themed icons.

## Performance

Measured on the device (CMF Phone 2 Pro, 120 Hz) with `dumpsys gfxinfo` across 10 Home ↔ Wake-up tab switches:

| Metric | Before | After |
|---|---|---|
| Janky frames | visible stutter (not measured) | **0 (0.00%)** |
| Frame time p50 / p90 | n/a | **11 ms / 14 ms** |
| Slow UI-thread frames | n/a | **0** |
| APK size | 31 MB (debug) | **2.9 MB** (release, R8) |

What fixed it:
1. The voice picker created a `TextToSpeech` engine and ran a **blocking binder call** (`tts.voices`) on the main thread on every recomposition. It now loads off the main thread with `produceState` + `Dispatchers.IO`, and recomposition uses the cached list.
2. Moved from a debuggable build to an **R8-minified release** build, plus AOT compilation (`speed-profile`) with the bundled baseline profiles.

## Testing

- **31 JVM unit tests** (`./gradlew testDebugUnitTest`) cover language and topic detection, urgency, the "Seenu" name matcher (including Tamil script and look-alike names), reply templates, call counting and time windows, note handling, and habit-based suggestions.
- **On-device test hooks**: `TestReceiver` is protected by the `DUMP` permission, so only `adb` can trigger it. It runs scenarios on the real phone without touching real chats:

```sh
adb shell am broadcast -n com.jarvis.assistant/.TestReceiver --es msg "Seenu, Mano enga?"   # Gemini reply (log only)
adb shell am broadcast -n com.jarvis.assistant/.TestReceiver --es demopopup ask             # show the popup UI
adb shell am broadcast -n com.jarvis.assistant/.TestReceiver --ez showstatus true           # dump settings
adb shell am broadcast -n com.jarvis.assistant/.TestReceiver --ez testmode false            # wake-up only 5–9 AM
```

## Build & install

Requirements: JDK 21, Android SDK platform 37, a phone with USB debugging.

```sh
./gradlew testDebugUnitTest assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell cmd notification allow_listener com.jarvis.assistant/com.jarvis.assistant.JarvisListener
```

Then open **Setup** and fix every `[✗]` in the checklist, add Mom & Dad from contacts, and paste a Gemini API key in **Replies**.

> The release build is signed with the local debug key. This is a personal sideloaded app, not a Play Store build.

<details>
<summary><b>Permissions and why each one is needed</b></summary>

| Permission | Used for |
|---|---|
| Notification listener | Read Mom/Dad's WhatsApp & RCS messages; reply through their notification actions |
| `READ_PHONE_STATE`, `READ_CALL_LOG` | Know who is calling, to count wake-up calls and detect missed calls |
| `ACCESS_NOTIFICATION_POLICY` (DND access) | Turn silent / Do Not Disturb off for the wake-up call |
| `USE_FULL_SCREEN_INTENT`, `SYSTEM_ALERT_WINDOW` | Show the wake screen and silent popups over other apps |
| `RECORD_AUDIO` | Hear "I'm awake" (on-device speech recognition first) |
| `SEND_SMS` | Missed-call SMS, and replies when WhatsApp isn't available |
| `POST_NOTIFICATIONS` | Silent popups and urgent alerts |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Keep the listener alive overnight |
| `INTERNET`, `ACCESS_NETWORK_STATE` | Gemini API; choose an offline voice when there's no network |

</details>

## Project layout

```
app/src/main/java/com/jarvis/assistant/
├── JarvisListener.kt      Notification listener + phone-state receiver (entry point)
├── WakeUp.kt              Call counting, volume, wake-screen lifecycle
├── WakeScreenActivity.kt  Talking wake screen (TTS + speech recognition loop)
├── Replies.kt             Reply decision, rate limits, sending, popups, follow-ups
├── Gemini.kt              Prompt, REST call with retries, JSON parsing, output checks
├── ReplyRules.kt          Pure logic: language, topics, templates, notes, suggestions
├── WakeRules.kt           Pure logic: time windows, numbers, "I'm awake" phrases
├── Store.kt               SharedPreferences (settings + on-device secrets)
├── PopupActivity.kt       Silent ask/tell window with a text box
└── ui/                    Compose screens, theme, components, Navigation 3 setup
```

## Roadmap

- [ ] Run a small on-device model (Gemma via LiteRT-LM) as an offline fallback to Gemini
- [ ] Long-press a suggestion chip to forget it
- [ ] Screenshot tests for phone / foldable / tablet layouts

## License

Personal project. All rights reserved.
Fonts: Anton and JetBrains Mono are under the [SIL Open Font License 1.1](licenses/).
