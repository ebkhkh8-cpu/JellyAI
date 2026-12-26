# JellyAI — Jelly Sea 2.0

JellyAI is an Android app plus a research lab for training original AI models from random initialization.

## Android text chat

The Android chat uses a separate offline text model: a 19.51M-parameter decoder-only Transformer with a 4,096-token ByteLevel BPE tokenizer. Its ONNX weights and matching tokenizer are packaged in the APK. The text model is distinct from the image/video research prototypes described below.

To retrain the text model and build an APK with the newly trained weights, run the GitHub Actions workflow **JellyAI Sea retrain and APK (main)** on `main`. That workflow holds out validation dialogues, selects the best validation checkpoint, exports ONNX, and runs prompt-level shape/finite-logit checks before packaging. See [training/SEA-TRAINING.md](training/SEA-TRAINING.md).

The model starts from random weights and remains experimental; successful export or lower loss is not proof of reliable answers. The Android runtime also retrieves relevant excerpts from its cached Russian Wikipedia summaries for factual questions.

## New: paint the canvas progressively

The new primary image path is an autoregressive canvas painter:
- a text prompt conditions the model;
- the model predicts one image patch at a time;
- each new patch is conditioned on all previous patches;
- the canvas is assembled progressively rather than drawn with fixed templates.

The new video path is a causal space-time model inspired by the broad world-model idea behind modern video generation:
- frames are represented as spatial patches;
- patches are generated in temporal order;
- each prediction can attend to the earlier space-time sequence;
- the result is encoded as an animated GIF.

This is an original small research architecture, **not Sora and not comparable to Sora quality**. It starts with random weights and needs a large, clean, licensed image/video dataset and substantial GPU training before it can create coherent scenes. A smoke test only checks code and tensor shapes.

## Train and sample

See [training/README.md](training/README.md). Main entry points:
- `training/train_painter.py` and `training/paint_image.py`
- `training/train_world_video.py` and `training/render_world_video.py`

No external AI APIs or third-party pretrained weights are used. The Android APK does not yet load these Python checkpoints; native on-device inference is a separate integration milestone.

## Compute reality

GitHub Actions is used for tests and APK builds, not GPT-3/Sora-scale training. Large-scale quality requires dedicated GPU compute, large licensed datasets, and extensive evaluation. Model files can live on phone storage, but inference still needs RAM for active layers and intermediate tensors. Quantization and memory mapping can reduce memory use; they cannot eliminate it.

## Android build

GitHub Actions builds the debug APK on push or manual dispatch and uploads it as an artifact.
