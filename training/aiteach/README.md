# AiTeach on-device training

AiTeach now has a first real, small neural-training proof of concept in the Android app.

## What runs now

- `AiTeachManager` schedules a first training job and a resumable periodic job.
- WorkManager runs without network access and waits until the battery is not low.
- `AiTeachTinyLanguageModel` starts from random weights (no pretrained model).
- It tokenizes a small bundled Russian/English teaching corpus.
- It trains a CBOW-style neural language model with softmax cross-entropy and SGD.
- It updates embedding and output weights, then saves them to the app-private checkpoint:
  `files/aiteach/checkpoints/tiny-lm-v1.bin`.
- Later sessions load that checkpoint and continue updating the same weights.
- Training uses only the bundled examples; private chat history is never read.

## Important limits

This is a tiny training proof of concept, not a ChatGPT-class Transformer. It does
not yet replace or fine-tune the active JellyAI dialogue model, and its weights
are not yet used to generate chat replies. The small built-in corpus teaches
only basic local word-context patterns. It is not millions of conversations.
The next milestone is to benchmark loss/checkpoint recovery on-device, then
replace this POC with a compact Transformer training runtime and connect its
weights to the actual local inference engine.

Training runs in short WorkManager sessions, not continuously. Android controls
when background jobs execute; the 15-minute periodic interval is a minimum
scheduling interval, not a promise of exact start times. Work waits while the
battery is low. A falling training loss alone does not prove useful intelligence.

## Next implementation milestones

1. Add a visible AiTeach status/progress screen with pause/resume controls.
2. Add thermal and free-storage safeguards and checkpoint validation.
3. Benchmark speed, memory, battery and loss on supported phones.
4. Implement a compact decoder-only Transformer with real backpropagation.
5. Connect trained weights to local inference and evaluate on held-out prompts.
6. Add a separate image-text training pipeline; text training does not teach vision.
