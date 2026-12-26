# JellyAI Sea — text model training and Android runtime

## Current Android chat model

The Android chat runtime uses the **19,514,880-parameter decoder-only Transformer** defined in `model_transformer.py`, with a 4,096-token ByteLevel BPE tokenizer. Its ONNX contract is:
- input: `input_ids`, integer tensor `[1, sequence_length]`;
- output: `logits`, float tensor `[1, sequence_length, 4096]`;
- maximum context: 512 tokens;
- special tokens: `<|pad|>`, `<|unk|>`, `<|user|>`, `<|assistant|>`, `<|end|>`.

The Android app loads `app/src/main/assets/models/jelly_sea.onnx` and the matching `tokenizer.json`. A successful APK build proves packaging and runtime compatibility, not conversational quality.

## Re-train from main

Use the GitHub Actions workflow **JellyAI Sea retrain and APK (main)**:
1. Open Actions in the JellyAI repository.
2. Select the workflow and choose **Run workflow** on `main`.
3. Start with the default training settings. Increase epochs only if runtime limits allow.
4. Download the artifact `JellyAI-Sea-Retrained-APK` after the workflow completes.
5. Inspect `training_report.json` in the model artifact. Compare validation loss across runs; do not treat training loss alone as a quality score.

The workflow rebuilds the dialogue dataset, trains the tokenizer, splits held-out validation dialogues, selects the best validation checkpoint, exports ONNX, runs real-prompt smoke tests, and packages that newly trained model into the APK. It does not silently reuse the old ONNX artifact.

## Other experiments

- `sea_train.py` trains a byte-level GRU for research. Its tensor format is not compatible with the Android Transformer runtime.
- `sea_transformer_bpe.py` is a separate small prototype. Its architecture and checkpoint format are not interchangeable with `model_transformer.py`.
- Image/video painter checkpoints are separate models and are not used by the Android text chat.

## Quality limits

Sea is trained from random initialization and is a small experimental model. A lower validation loss indicates better next-token prediction on held-out examples, but it does not guarantee factual accuracy, reasoning ability, or fluent dialogue. Meaningful improvements require more diverse high-quality dialogue data, careful deduplication, sufficient training compute, and evaluation on questions that were not in the training corpus.
