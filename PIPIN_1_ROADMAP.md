# Pipin 1 and JellyAI cross-platform roadmap

This document is the implementation contract for the Pipin 1 / JellyAI split.

## Product split

- **JellyAI Sea 1.0** remains the local assistant and code helper (JellyCode).
- **Pipin 1** is a separate application with its own package/application ID, launcher icon, settings, onboarding, chat and **Pipin Code** screen.
- Pipin onboarding: welcome screen, phone connection, desktop connection, model setup, plugins, customization, permissions, completion screen.
- Pipin Code uses the supplied black-background pixel penguin artwork in the top-left corner. Do not reuse JellyCode branding.
- Android and Windows builds are separate deliverables: APK for Android; signed or unsigned x64 installer/portable EXE for Windows.

## Pipin 1 model target

- Model family/name: **Pipione 1.0**.
- Target size: approximately **20.5 million trainable parameters**.
- Initialize from the existing Sea Transformer checkpoint, preserving compatible weights; add and train a real 500k-parameter adapter/extension. Do not append unused parameters just to inflate the count.
- Keep the tokenizer and model configuration versioned with the checkpoint. If architecture changes make the old checkpoint incompatible, implement an explicit, tested weight-migration step.
- A 20.5M parameter count does not establish that Pipione is smarter. Measure it against Sea on a held-out Russian conversation/code benchmark before making that claim.

## Multi-agent mode

- User command: “Брадков, позови” (and equivalent explicit UI action).
- Configurable maximum: 1–15 worker agents.
- Each worker gets a bounded subtask and the relevant conversation context; workers must not receive unrelated private data.
- The UI displays **queued / running / completed / failed** counts based on actual worker state, plus a cancel-all action.
- A coordinator merges worker results and reports disagreements. Never display a worker as running unless a task is actually executing.
- On phones, cap concurrency according to memory/thermal limits; queue excess workers instead of starting ten heavy model sessions at once.
- No unrestricted device-control, stealth, or background-surveillance behavior. Sensitive actions require a visible confirmation and OS permission.

## JellyAI Sea 20M

- Reuse the saved Sea checkpoint from GitHub Actions run `51448520395` (artifact `sea-trained-model`) as the initialization point.
- The current Transformer definition is 19,514,880 parameters (approximately 19.5M, commonly rounded to 20M). Preserve its learned weights and tokenizer.
- Remove canned placeholder/fallback *content* from normal generation. Keep honest diagnostic errors when inference fails; never replace a failed generation with fabricated assistant text.
- Test tokenizer compatibility, ONNX output shape and numerical parity, prompt handling, repetition, empty output, and Android inference before release.

## Build and release matrix

| Product | Android | Windows |
|---|---|---|
| JellyAI Sea 1.0 | APK | EXE |
| Pipin 1 | APK | EXE |

- Each artifact must be built from the same tagged source version and include its own model/config manifest.
- Release links must point to real, completed GitHub Actions artifacts or GitHub Releases. Do not show a download button as available before the artifact exists.
- Windows packages must not bundle model weights until the model asset is present and validated.
- Offline inference must work after the model bundle is installed; online features must be optional and clearly identified.

## Delivery order

1. Preserve and validate the existing Sea checkpoint; remove the normal-chat canned placeholder path without masking genuine errors.
2. Extract Pipin into an independent Android app module with its own package, onboarding, Pipin Code screen and pixel-penguin asset.
3. Add Pipione checkpoint migration/training and a benchmark comparing Pipione with Sea.
4. Implement the real 1–15 worker queue and truthful live status display.
5. Add Windows clients and CI builds for both products.
6. Run Android/Windows smoke tests and publish APK/EXE artifacts; only then enable in-app download suggestions.

## Current repository state (baseline)

- The repository now has the original `:app` JellyAI module and a new standalone `:pipin` Android module with package `com.pipin.app`.
- Pipin now has a standalone Android application shell and a separate launcher. The setup wizard in JellyAI remains the integration/onboarding entry point.
- JellyCode is an existing JellyAI activity and must remain separate from Pipin Code.
- The Sea Transformer source defines 19,514,880 parameters. The saved checkpoint and tokenizer must be treated as a matched pair.


## Implementation update (2026-12-24)

- Added `:pipin` Android application module, independent package `com.pipin.app`, launcher icon, chat screen, and a local ONNX generator port.
- Added a real bounded agent task queue supporting up to 15 submitted agent jobs. Two ONNX inference jobs run concurrently to avoid loading 15 model sessions into phone RAM; remaining jobs are queued. The displayed counts are based on task state.
- The current Pipin generator reuses Sea ONNX weights. Pipione 20.5M is not trained yet; do not label this build as a completed Pipione model or claim it is smarter than Sea.
- Android build workflow must copy the matched Sea ONNX/tokenizer assets into both apps before assembling both APKs.
- Windows desktop clients and their EXE packaging remain outstanding.
