# JellySea Sea 2.0 — own-model research lab

All networks in this folder are initialized randomly. No Qwen, Llama, Gemma, GPT, Stable Diffusion, or other pretrained model weights are downloaded.

## Model families

- `jellysea_model.py`: byte-level decoder Transformer for text.
- `jellysea_vision.py`: original caption-conditioned diffusion noise predictors for images and short video clips.
- `train.py`: text training from UTF-8 documents.
- `train_images.py`: image training from paired image/caption files.
- `train_video.py`: temporal video training from ordered frame folders.

These are small research architectures, not trained consumer-grade generators. Random weights produce noise until trained on a large, clean, licensed dataset. A tiny GitHub Actions smoke test only verifies that the networks run; it does not create realistic images or videos.

## Training the text model

```bash
python -m pip install -r training/requirements.txt
python training/collect_wikipedia.py --limit 100
python training/train.py --steps 2000
```

The current collector deliberately uses a bounded number of requests. It does not secretly browse, evade limits, or claim to ingest a million pages in one run.

## Image training data

Put licensed images and matching UTF-8 caption files in `training/image_data`:

```
training/image_data/dog.png
training/image_data/dog.txt
```

The caption file contains a plain description of the image. Then run:

```bash
python training/train_images.py --steps 1000 --batch 4
```

The initial model trains at 64x64 resolution. It is an architecture test, not a photorealistic generator.

## Video training data

Create one directory per clip. Each directory needs a caption and eight ordered frames:

```
training/video_data/dog_running/caption.txt
training/video_data/dog_running/frame_000.png
...
training/video_data/dog_running/frame_007.png
```

Then run:

```bash
python training/train_video.py --steps 500 --frames 8
```

This learns a tiny temporal denoising task. It is not yet a full text-to-video product.

## Compute and Android

Free GitHub-hosted runners are suitable for tests and tiny experiments, not GPT-3-scale language training or realistic image/video model training. Serious quality needs much larger licensed datasets, GPU compute, evaluation, and iterative training. Android inference/export is a separate integration milestone; these Python checkpoints are not yet loaded by the APK.

Weights should be stored as model files on device storage, but inference still needs working memory for layers and activations. Quantization and memory mapping can reduce RAM use; they cannot eliminate it. The app should never heat the phone deliberately to train or run a model.
