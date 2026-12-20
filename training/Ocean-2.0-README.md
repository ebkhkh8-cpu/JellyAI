# JellyAI Ocean 2.0 — from-scratch language model

This is a new experimental language model trained from random initialization. It does **not** load GPT-2, Gemini, DeepSeek, Claude, or any pretrained weights.

## Training
Open [Ocean 2.0 Colab](https://colab.research.google.com/github/ebkhkh8-cpu/JellyAI/blob/main/training/Ocean-2.0-From-Scratch.ipynb), choose a GPU runtime, mount Google Drive, and run the notebook cells.

The first version uses a byte-level BPE tokenizer trained on its own corpus and a GPT-2-style causal Transformer initialized from random weights (8 layers, 8 heads, 512 hidden size; roughly 50M parameters, depending on vocabulary). It streams Russian and English Wikipedia text, tokenizes it, and trains next-token prediction.

Output goes to `MyDrive/JellyAI/Ocean-2.0`. Checkpoints are saved periodically so training can resume manually by re-running after the token cache and tokenizer exist (model-state resume is a later improvement).

## Honest limitations
- This is a research prototype, not ChatGPT/Gemini/DeepSeek quality.
- Wikipedia-only pretraining teaches language patterns and facts, but not robust instruction following, reasoning, tool use, or dialogue alignment.
- The notebook trains weights; it does not yet install a working on-device Android inference engine. The APK must not claim Ocean 2.0 is active until tokenizer + weights + generation are integrated and tested.
- Search results must be treated as retrieved context, not silently described as model training. Durable learning requires a separately designed fine-tuning pipeline and quality checks.

Never commit model weights to ordinary Git history. Keep checkpoints in Drive or publish versioned artifacts/releases.
