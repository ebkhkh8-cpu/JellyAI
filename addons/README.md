# JellyAI Add-ons

The Add-ons screen will replace the old ONNX-only extension wording.

## Planned package types

- `.onnx` — ONNX model files, accepted only when compatible with a declared runtime and manifest.
- `.txt` — plain-text dictionaries or datasets; never executable code.
- `.json` — metadata, configuration, and dataset manifests.
- `.zip` — packaged add-ons containing a manifest and approved resources.
- `.jmod` — planned JellyAI package format.

## Package safety

- Show package name, publisher, version, permissions, file list, and checksum before installation.
- Reject path traversal, malformed archives, oversized files, and unknown executable payloads.
- Do not execute arbitrary scripts from add-ons.
- ONNX models are data, not trusted code; validate input/output shapes and resource requirements before loading.
- Users can disable or uninstall ordinary add-ons.
- Built-in AiTeach is part of the app/system component set and is not an ordinary removable add-on. Its training can be paused and its data controls remain visible.

## Manifest draft

A package manifest should declare:
- package id and display name
- version and minimum JellyAI version
- package type
- publisher
- file hashes
- required capabilities
- model input/output metadata where applicable

This folder documents the planned format. The installer and UI are not implemented yet.
