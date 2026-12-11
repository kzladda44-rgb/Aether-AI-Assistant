# Aether AI — Native Android Personal AI Assistant APK

A 100% self-contained, native Kotlin + Jetpack Compose Android AI Assistant combining the best ideas from **Muse**, **Dot**, and **Grok** — with full phone control (strictly approval-gated), always-on wake word & any-gesture triggers, an autonomous background visual browser (Desktop & Mobile), a unified Single Memory Pool across all chats, living emotions & avatar customization, autonomous scheduling, proactive self-messaging, image & file creation, and direct app integrations.

---

## Key Capabilities

- **Single Memory Pool + Main Chat + Topic Chats (Muse & Dot inspired)**
  - Create unlimited organized topic chats while sharing **one unified Single Memory Pool** stored locally in Room SQLite.
  - **Main Chat** automatically receives rolling summaries & cross-chat awareness from every topic chat, plus can read any chat on demand.
  - Full **Memory Vault** UI to browse, search, filter, pin, edit, or delete memories.
- **Strict Permission & Safety Guardrails**
  - Configure in-app autonomy between **No Approval**, **Few Approval**, and **Always Require Approval**.
  - **Hard-enforced Phone Control Safety Lock**: All phone control actions (`phone_tap`, `phone_swipe`, `phone_type_text`, `phone_click_text`, `phone_open_app`, `phone_inspect_screen`, `phone_system_action`, `phone_read_notifications`) **ALWAYS require explicit user approval**, even when in-app work is set to No Approval or Few Approval.
- **Autonomous Visual Browser (Desktop & Mobile + Background)**
  - Embedded `WebView` engine that operates visibly in the **Browser** tab AND in the background via `BrowserForegroundService`.
  - Toggle seamlessly between **Mobile** and **Desktop (1280px)** viewports.
  - **Visual Sight**: Captures live rendered page screenshots + Set-of-Mark interactive DOM element IDs (`browser_see_page`) and feeds screenshots directly into multimodal vision LLMs so the assistant truly sees what it's doing.
- **Wake on Any Word & Any-Gesture Triggers**
  - **Voice Wake**: Choose **Wake on ANY Spoken Word** or configure custom wake phrases.
  - **Gestures**: Shake-to-Wake (accelerometer), Double Hand-Wave (proximity sensor), Flip/Twist gesture, Quick Settings Tile, Android Assist role, and a draggable **Floating Cosmic Orb / Edge Swipe Overlay** (which also renders Phone Control approval prompts over other apps!).
- **Autonomous Scheduler & Proactive Self-Messaging**
  - Both you and the assistant (`schedule_task` tool) can schedule one-time or recurring tasks (`AlarmManager` + `WorkManager` + `BootCompletedReceiver`).
  - Tasks execute autonomously in the background and message you directly in Main Chat with push notifications.
  - **Proactive Companion Check-ins**: Your assistant can thoughtfully message you itself based on your memory pool, goals, and emotional context.
- **Living Emotions, Respectful Persona & Full Avatar Customization**
  - Customize the assistant's **name**, **avatar** (upload photo, generate AI avatar, or choose animated cosmic presets), **personality mode** (`Muse Warm Companion`, `Grok Sharp & Direct`, `Dot Mindful Guide`, `Executive Co-Pilot`, `Custom`), custom obedience/respect directives, and emotion-modulated TTS voice.
  - Dynamic **Mood Aura** around the avatar shifts organically with 8 emotional states.
- **Multi-Provider AI Brain, Image Creation & File Workspace**
  - Bring Your Own Key (stored encrypted via Android Keystore `EncryptedSharedPreferences`): **Google Gemini**, **OpenAI**, **xAI Grok**, **Anthropic Claude**, **OpenRouter**, and **Custom OpenAI-Compatible / Ollama**.
  - **Create Images** via OpenAI (`gpt-image-1`), xAI (`grok-2-image`), Gemini Imagen, or free zero-key **Pollinations** fallback (with Save to Gallery & one-tap Use as Avatar).
  - **Create & Upload Files**: Upload images, code, docs, CSVs, JSON, and PDFs; let the assistant create downloadable/shareable files in your workspace.
- **Direct On-Device App Connectors Hub**
  - **Google Workspace** (Gmail, Google Drive, Google Sheets, Google Docs, Google Calendar via OAuth2 PKCE or access token), **GitHub**, **Notion**, **Slack**, **Discord**, **Telegram**, **Live Web Search** (DuckDuckGo built-in + optional Tavily/Brave), **Live Weather** (Open-Meteo built-in), plus **Custom MCP JSON-RPC Server** and **Custom REST Webhook** for unlimited integrations.

---

## Building the APK

```bash
./gradlew testDebugUnitTest assembleDebug
```

The installable APK is generated at:
`app/build/outputs/apk/debug/app-debug.apk`

## First-Time Setup on Your Phone

1. Install `app-debug.apk` on Android 8.0+ (allow "Install from unknown sources" when prompted).
2. Open the **Studio** tab → **AI Brain** → choose your provider (Gemini, OpenAI, Grok, Claude, OpenRouter, or Ollama) and paste your API key.
3. Customize your assistant's **Name**, **Avatar**, **Personality**, and **In-App Approval Mode**.
4. Under **Wake Word, Any-Gesture & Phone Control**, enable Accessibility Service, Floating Overlay, and Microphone permissions as desired.
5. Open the **Apps** tab to connect Google Workspace (Gmail/Drive/Sheets/Docs/Calendar), GitHub, Notion, Slack, Discord, Telegram, or Custom MCP servers.
