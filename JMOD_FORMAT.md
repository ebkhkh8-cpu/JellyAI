# JMOD v2 — формат расширений JellyAI

JMOD v2 — ZIP-архив с расширением `.jmod`. Пакеты содержат **только данные**: JSON-конфигурацию, ONNX-веса и ресурсы. JellyAI не запускает из модов Java, Kotlin, JavaScript, shell-команды, reflection или нативные библиотеки.

## Возможности

| Тип | Что добавляет |
|---|---|
| `theme` | Цвета интерфейса: фон, поверхность, текст, приглушённый текст, акцент, пузырь сообщения |
| `ui_layout` | Подписи экранов и безопасные параметры размеров/отступов интерфейса |
| `onnx_model` | Локальную ONNX-модель, которую можно выбрать в списке моделей |
| `model_provider` | Совместимый с текущим локальным рантаймом ONNX-провайдер |
| `mode_profile` | Режим ответа с одним из встроенных стилей и лимитом генерации |

Моды включаются и выключаются в разделе «Плагины». Если установлено несколько тем или UI-профилей, активный вариант выбирается в настройках. Отключённые моды не участвуют в поиске моделей, режимов, тем или интерфейсов.

## Структура архива

```text
Example.jmod
├── manifest.json
├── config/
│   ├── model.json
│   ├── mode.json
│   ├── theme.json
│   └── ui.json
└── models/
    └── example.onnx
```

Корневой `manifest.json`:

```json
{
  "format": "jellyai.mod.v2",
  "id": "example.extension",
  "name": "Example Extension",
  "version": "1.0.0",
  "description": "Example data-only extension",
  "minJellyVersion": "1.0.0",
  "contributions": [
    {"type":"onnx_model","id":"example-model","displayName":"Example Model","config":"config/model.json"},
    {"type":"mode_profile","id":"study-mode","displayName":"Study Mode","config":"config/mode.json"},
    {"type":"theme","id":"midnight-theme","displayName":"Midnight","config":"config/theme.json"},
    {"type":"ui_layout","id":"compact-ui","displayName":"Compact UI","config":"config/ui.json"}
  ],
  "files": [
    {"path":"config/model.json","sha256":"<64 lowercase hex characters>"},
    {"path":"config/mode.json","sha256":"<64 lowercase hex characters>"},
    {"path":"config/theme.json","sha256":"<64 lowercase hex characters>"},
    {"path":"config/ui.json","sha256":"<64 lowercase hex characters>"},
    {"path":"models/example.onnx","sha256":"<64 lowercase hex characters>"}
  ],
  "permissions": []
}
```

Every file listed in `files` must exist and have a matching SHA-256 digest. The ONNX weights file must be included in this list. Archive paths must be relative and cannot contain traversal segments.

## Adding a model

`config/model.json`:

```json
{
  "modelFile": "models/example.onnx",
  "maxContext": 512,
  "maxNewTokens": 256,
  "description": "A local model compatible with JellyAI Sea tokenizer"
}
```

Current Android runtime requirements:
- ONNX file between 1 MiB and 128 MiB.
- ONNX input tensor name: `input_ids`, shape `[1, sequence_length]`, integer token IDs.
- First output must contain logits with shape `[1, sequence_length, vocabulary_size]`.
- Must be compatible with JellyAI's bundled byte-level BPE tokenizer and its vocabulary/special token IDs.
- `maxContext`: 16–512; `maxNewTokens`: 16–384.

This is a local ONNX contract, not a general API adapter. Remote API keys and arbitrary network providers are not loaded by this runtime.

## Adding a mode

`config/mode.json`:

```json
{
  "style": "study",
  "maxNewTokens": 256,
  "description": "Explains topics step by step"
}
```

Allowed styles: `neutral`, `concise`, `creative`, `study`, `formal`, `code`, `brainstorm`, `direct`, `security_research`. `direct` uses a plainspoken conversational tone without canned introductions; `security_research` supports defensive analysis, threat concepts, indicators, detection, logs, and safe lab simulations. These map to app-defined style instructions. Arbitrary prompt overrides are intentionally not supported. The app's safety checks remain active in every mode.

## Adding a theme

`config/theme.json`:

```json
{
  "background": "#111318",
  "surface": "#20242D",
  "text": "#F4F6FA",
  "muted": "#A7B0C0",
  "accent": "#8DB7FF",
  "userBubble": "#303B50"
}
```

Colors accept `#RRGGBB` or `#AARRGGBB`.

## Adding a UI profile

`config/ui.json`:

```json
{
  "welcomeTitle": "Hello from JellyAI",
  "welcomeSubtitle": "Choose a task to begin",
  "composerHint": "Write a message…",
  "settingsTitle": "Preferences",
  "modelPickerTitle": "Available models",
  "modePickerTitle": "Response modes",
  "modsTitle": "Extensions",
  "welcomeTitleSizeSp": 27,
  "composerTextSizeSp": 16,
  "composerRadiusDp": 27,
  "pagePaddingDp": 16,
  "messageBubbleRadiusDp": 20,
  "messageTextSizeSp": 16,
  "messageSpacingDp": 5,
  "messagePaddingDp": 14
}
```

Supported text keys: `welcomeTitle`, `welcomeSubtitle`, `composerHint`, `settingsTitle`, `modelPickerTitle`, `modePickerTitle`, `modsTitle`. Supported numeric keys: `welcomeTitleSizeSp` (18–36), `composerTextSizeSp` (13–22), `composerRadiusDp` (12–36), `pagePaddingDp` (8–32), `messageBubbleRadiusDp` (8–32), `messageTextSizeSp` (13–22), `messageSpacingDp` (0–16), `messagePaddingDp` (8–24). Unsupported keys are ignored by the UI.

## Limits and safety

- Maximum archive size: 256 MiB; maximum expanded size: 256 MiB; maximum entries: 256.
- Maximum config file size: 64 KiB.
- Model weights are data, not executable plugins.
- No arbitrary code, scripts, shell commands, accessibility automation, security bypasses, or arbitrary prompt overrides.
- Disabling a mod immediately removes its contributions from the active runtime after the relevant screen is reopened.
