# JellyAI — Jelly Sea 2.0

JellyAI is an Android app plus a research lab for training original AI models from random initialization.

## Original model work

The `training/` folder contains:
- a byte-level decoder Transformer for text, with a sampler;
- an original caption-conditioned diffusion prototype for images, with a sampler;
- an original temporal denoising prototype for short video clips, with a GIF sampler;
- bounded data preparation, training scripts, and shape/loss smoke tests.

No third-party pretrained AI weights or external AI APIs are used. The models start with random weights and must be trained on suitable licensed datasets. **These are research prototypes, not GPT-3, photorealistic image generation, or production text-to-video yet.**

## Run a small test

Open GitHub → Actions → **JellySea training smoke test** → Run workflow. It checks the original image/video networks and runs a tiny text-training experiment. It does not train a capable model.

For local experiments, see [training/README.md](training/README.md).

## Compute reality

GitHub Actions is used for code checks and APK builds. Free runners cannot train a GPT-3-scale model or realistic image/video generators. Larger training requires separate GPU compute and substantial licensed datasets. The Android app does not yet load the Python checkpoints; native on-device inference/export is a later integration milestone.

## Android build

GitHub Actions builds the debug APK on push or manual dispatch and uploads it as an artifact.
