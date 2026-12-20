# AiTeach training pipeline

This directory is reserved for the on-device training engine and dataset tooling.

## First implementation target

Build a minimal, measurable proof of concept before attempting the full 40M model:

1. Verify that the Android runtime can execute tensor operations on the target device.
2. Implement a tiny decoder-only Transformer and next-token loss.
3. Run forward pass, backward pass, optimizer step, and parameter update.
4. Save and reload a checkpoint.
5. Resume training and verify that the loss can decrease on a tiny synthetic dataset.
6. Benchmark memory, tokens/second, battery use, and device temperature.

Only after this succeeds should model width, layer count, context length, and dataset size be increased.

## Important

- No Termux or Colab requirement is part of the intended user workflow.
- Android background training must be visible and pausable.
- Do not train on private chat history unless the user explicitly opts in.
- A falling training loss alone does not prove useful intelligence; keep a held-out validation set.
- Do not silently substitute pretrained third-party weights. The initial JellyCode base model is intended to start from random initialization.
- Vision Learning is a separate image-text pipeline; text-only training does not teach image understanding.

The actual training engine is not implemented in this directory yet.


## Android bootstrap status

The app now calls `AiTeachManager.initialize(this)` during MainActivity startup.
The manager enqueues a unique WorkManager bootstrap task. The worker creates
private app-storage directories:

- `files/aiteach/datasets`
- `files/aiteach/checkpoints`

It records `training_engine_pending` in the `aiteach_state` preferences.
This is an installation/bootstrap milestone only. **It does not train model
weights yet.** The Transformer forward/backward/optimizer implementation,
dataset readers, resource/thermal gates, and training monitor remain future
work. Do not display an "actively training" status until those components
are implemented and verified.
