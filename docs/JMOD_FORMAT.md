# JellyAI JMOD package format

JMOD belongs to JellyAI only. Pipin is a separate agent project and is not a JMOD host.

## Goals

A user imports a locally-created `.jmod` file with **Settings → Mods → Add mod**. No central store or publication is required. A package can contribute one or more of:

- a model provider (local ONNX or remote API);
- model weights and tokenizer/configuration files;
- a theme;
- declarative UI screens and components;
- capability metadata for host-supported features.

## Package layout

A `.jmod` is a ZIP archive with the `.jmod` extension:

```text
DeepSeek.jmod
├── manifest.json
├── providers/deepseek.json
├── models/                 # optional local model assets
│   ├── model.onnx
│   ├── tokenizer.json
│   └── model-config.json
├── themes/custom-dark.json # optional
└── ui/                     # optional declarative UI descriptions
    └── panels.json
```

## Manifest v2

```json
{
  "format": "jellyai.mod.v2",
  "id": "community.deepseek",
  "name": "DeepSeek provider",
  "version": "1.0.0",
  "description": "Adds a DeepSeek API provider",
  "minJellyVersion": "4.0.0",
  "contributions": [
    {
      "type": "model_provider",
      "id": "deepseek",
      "displayName": "DeepSeek",
      "config": "providers/deepseek.json"
    }
  ],
  "files": [
    {
      "path": "providers/deepseek.json",
      "sha256": "REPLACE_WITH_SHA256"
    }
  ],
  "permissions": ["network"]
}
```

Contribution types are versioned and explicit: `model_provider`, `onnx_model`, `theme`, and `ui_layout`. Unknown contribution types must be rejected, not silently executed.

### Theme contribution config

A `theme` contribution points to a UTF-8 JSON file. Only these palette tokens are read; invalid values fall back to JellyAI's current palette:

```json
{
  "background": "#171719",
  "surface": "#29292e",
  "text": "#ececf0",
  "muted": "#a7a7b0",
  "accent": "#b69aff",
  "userBubble": "#34343b"
}
```

Colors must be six-digit RGB or eight-digit ARGB hex strings. The first valid enabled theme in alphabetical mod-folder order is currently applied.

### UI layout contribution config

A `ui_layout` contribution points to a UTF-8 JSON file. JellyAI reads only these bounded text labels:

```json
{
  "welcomeTitle": "Привет из моей темы",
  "welcomeSubtitle": "Мой пользовательский интерфейс",
  "composerHint": "Написать JellyAI…"
}
```

This changes existing native UI text only. It cannot inject views, code, scripts, URLs, or arbitrary Android actions. The first valid enabled layout in alphabetical mod-folder order is applied.

## Security and compatibility requirements

- Never execute Java, DEX, native libraries, JavaScript, shell scripts, or reflection from a mod.
- Themes and UI are data-only declarative descriptions rendered by JellyAI's own allow-listed components.
- API providers use host-owned adapters and HTTPS. The mod must never contain a user's API key. Keys are entered by the user and stored in Android Keystore-backed storage.
- Local weights are data, not executable code. Validate archive paths, file count, expanded size, model format, tokenizer/config compatibility, and SHA-256 before activation.
- Reject absolute paths, `..`, duplicate paths, symlinks, ZIP bombs, unknown manifest keys, unsupported permissions, and unsupported schema versions.
- Import must stage files in a temporary directory, validate the entire package, then atomically activate it. Failed imports leave the installed mod set unchanged.
- Users can disable, remove, and inspect every installed mod and its requested permissions.
- A mod can only use capabilities explicitly implemented by the JellyAI host. A manifest cannot grant itself new native privileges.

## Runtime integration plan

1. **Package layer:** ZIP parsing, manifest/schema validation, hashes, safe extraction, installed-mod registry, enable/disable/remove.
2. **Model layer:** provider registry used by the model picker; ONNX model adapter validates model inputs/outputs and tokenizer metadata; API adapters share one host interface.
3. **Theme layer:** allow-listed color/typography/shape tokens applied through the existing theme system.
4. **UI layer:** declarative screen/component schema mapped to a limited set of native JellyAI widgets. No arbitrary code execution.
5. **Compatibility tests:** malformed archives, path traversal, oversized assets, wrong hashes, unsupported ONNX signatures, missing tokenizer files, and invalid theme/UI schemas.

## Important behavior

An API-backed model requires internet and a user-supplied key. A local ONNX model can work offline after import, provided its architecture and tokenizer are supported by an installed JellyAI runtime adapter. An arbitrary ONNX file is not automatically a text-generation model; unsupported architectures must be reported clearly.
