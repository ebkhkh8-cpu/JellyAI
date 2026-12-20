# JellyCode Mini 15M — Android integration target

This folder is the integration contract for the scratch-trained JellyCode Mini 15M model.

## Where the trained file goes

The Colab notebook currently saves one checkpoint to Google Drive:

`MyDrive/JellyAI/JellyCode-Mini-15M.pt`

Do **not** commit that binary to the normal Git repository. It is a model artifact, not source code.

When the Android importer is added, the user will select the checkpoint in JellyAI and the app will copy it into its private app storage:

`<app-private-files>/models/jellycode-mini/JellyCode-Mini-15M.pt`

This is not a public Android filesystem path and must be populated through Android's Storage Access Framework importer.

## Important format limitation

The current checkpoint is a PyTorch `.pt` bundle containing model weights, GPT-2 config, tokenizer JSON, and training metadata. Android does not execute this checkpoint directly. The app currently has no PyTorch runtime or compatible tokenizer/inference implementation.

Before enabling real generation, a conversion/packaging step must produce an Android-compatible inference artifact (preferably ONNX) and preserve the matching tokenizer and config. Do not mark the model as active merely because the `.pt` file was imported.

## Intended routing

- JellyCode code-generation requests: JellyCode Mini 15M, once compatible inference is implemented and the artifact passes validation.
- JellyUltraThing: may use JellyCode Mini for programming subtasks; its planner remains a separate capability and must not be simulated by changing a label.
- InfThinking: may use JellyCode Mini to review or revise generated code; it must not claim iterative reasoning until that workflow is implemented.
- General chat, image recognition, and unrelated plugins: do not route to a code-only model by default.

## Activation requirements

1. Validate checkpoint metadata and expected architecture.
2. Convert/package model and tokenizer for Android.
3. Add a real local inference engine with bounded context and memory use.
4. Verify generation on-device with known prompts.
5. Only then expose the model as selectable/ready in the UI.

Until those steps are complete, the model must be labelled experimental/not connected.
