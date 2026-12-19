# JellyAI — Jelly Sea 2.0

Android app prototype plus an experimental, original language-model training lab.

## JellySea model
The new training folder contains a small decoder-only Transformer initialized from random weights. It uses UTF-8 bytes and does not download pretrained model weights from Qwen, Llama, Gemma, GPT, or other models.

This is an early research baseline, **not GPT-3** and not yet a strong assistant. A free GitHub Actions runner can execute a tiny smoke-training run, but cannot train a GPT-3-scale model or ingest millions of pages in one run.

## Try the training prototype
Install dependencies from `training/requirements.txt`, then run:
- `python training/collect_wikipedia.py --limit 100`
- `python training/train.py --steps 2000`

A manual GitHub Actions workflow named **JellySea training smoke test** collects a small public Wikipedia sample and trains a tiny experimental checkpoint. Run it from Actions → JellySea training smoke test → Run workflow. It is a test, not large-scale training.

## Data and responsible limits
The Wikimedia collector is bounded and uses the public API; it does not secretly open browser tabs or bypass limits. Scale requires suitable compute, storage, data cleaning, deduplication, and evaluation. Use only datasets whose licenses permit training.

Google AI is not silently called: using Gemini would require an explicit API integration and an authorized key/quota. The current model runs without an external AI service.

## Image and video generation
The existing Android image/video features are procedural prototypes, not trained generative models. Real image and video generation need separate multimodal architectures, suitable licensed datasets, and substantial training compute. This text model does not claim to generate them.

## Android build
Open with Android Studio or run `gradle assembleDebug`. GitHub Actions builds the debug APK on push or manual dispatch and uploads it as an artifact.
