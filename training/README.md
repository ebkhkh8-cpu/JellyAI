# JellySea training lab

JellySea is an original, randomly initialized byte-level decoder Transformer. It does not download pretrained model weights from Qwen, Llama, Gemma, GPT, or other models.

## Honest limits
- This is a small research baseline, not GPT-3 and not yet a capable assistant.
- Free GitHub-hosted Actions runners can run checks and tiny experiments, not train a huge model or process millions of pages.
- The collector uses Wikimedia's public API with a bounded request count. It does not secretly open browser tabs or bypass service limits.
- A million pages is a data target, not a promise that a model can learn from them in one free run.
- Image and video generation need separate multimodal models, training data, and compute. This text model does not generate images or videos.

## Quick start
Install training/requirements.txt, then run:
- python training/collect_wikipedia.py --limit 100
- python training/train.py --steps 2000

The model uses raw UTF-8 bytes as its 256-token vocabulary. Checkpoints go to training/output and should not be committed to Git.
