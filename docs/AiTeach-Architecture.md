# AiTeach — architecture plan

AiTeach is a built-in JellyAI component for opt-in, on-device model improvement. It is not a hidden data collector and it does not silently train on private chats.

## Goals

- Train JellyAI models locally on supported Android devices, without Termux, Colab, a PC, or paid AI APIs.
- Keep training resumable through checkpoints.
- Separate text and vision training streams.
- Publish reviewed model releases so every JellyAI installation can download the same model version.
- Keep ordinary user add-ons separate from the built-in AiTeach component.

## Nine learning streams

1. Language: grammar, vocabulary, multilingual text.
2. Dialogue: multi-turn conversations.
3. Requests: interpreting varied user instructions.
4. Code: programming examples and explanations.
5. Error correction: buggy code, diagnosis, corrected code.
6. Logic: reasoning exercises and mathematics.
7. Answer quality: relevant, clear, grounded answers.
8. Context: resolving references across a conversation.
9. Vision: image captions, object descriptions, OCR examples, memes with context, and image-question-answer pairs.

These are dataset pipelines, not nine independent neural networks or literal displays.

## Training pipeline

1. Import a dataset from a supported source.
2. Validate format, provenance, licensing, safety, and quality.
3. Deduplicate and split into train/validation sets.
4. Tokenize text or prepare image-text pairs.
5. Run a small device capability and thermal test.
6. Train in short resumable sessions.
7. Evaluate against a held-out test set and regression suite.
8. Export a versioned checkpoint.
9. Only publish a shared release after review.

## Data and privacy rules

- Training on conversations is OFF by default.
- Never upload private conversations, photos, or personal data automatically.
- Users must explicitly opt in before any contribution leaves their device.
- Provide pause, delete-local-training-data, and reset-to-release controls.
- Filter secrets, personal identifiers, unsafe material, spam, and low-quality examples.
- User feedback is a signal for review, not automatically a correct target answer.

## Android runtime constraints

AiTeach must use a supported Android foreground task with a persistent notification when a training session is active. It must pause or checkpoint when the OS stops the task, battery is low, device temperature is high, or storage is insufficient. Background execution is not guaranteed to run forever.

The first milestone is a small CPU training proof-of-concept and a device benchmark. Do not promise 40M-parameter training speed or quality until it has been measured on the target phone. Avoid claiming GPU acceleration unless the selected Android backend actually supports it.

## Model plan

Initial research target: a decoder-only Transformer around 40M parameters, trained from random initialization. The exact dimensions must be validated by parameter-count tests and memory benchmarks.

Training order:
1. Base language pretraining.
2. Instruction fine-tuning.
3. Dialogue/context fine-tuning.
4. Code fine-tuning.
5. Optional vision encoder and image-text alignment as a separate model component.

A 40M model is an experimental small model, not GPT-1 or GPT-2 quality by parameter count alone.

## Release model

Local training creates a local checkpoint. It does not automatically alter the global JellyAI model. A shared release is created only after evaluation and explicit publication. All JellyAI installations can then download that signed, versioned release.

## Milestones

- M0: architecture and data format specification.
- M1: Android device benchmark and training-engine proof of concept.
- M2: checkpoint/resume and training monitor.
- M3: text dataset pipeline and evaluation.
- M4: instruction/dialogue/code fine-tuning.
- M5: Vision Learning data pipeline.
- M6: add-on manager and signed add-on packages.
- M7: reviewed shared model releases.
