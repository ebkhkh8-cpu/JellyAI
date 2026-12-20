# JellyAI Ocean 2.1 — central model target

Ocean 2.1 is the intended central local language model for JellyAI: dialogue, general questions and code tasks share one core. Search, image understanding, planning and review are separate tools/capabilities connected around that core.

## Training artifact

The 15M Colab checkpoint is an experimental starting point, not a capable assistant by itself. A code-only corpus is not enough for the central role. Ocean 2.1 needs mixed general text + code pretraining, followed by dialogue/instruction fine-tuning. AiTeach examples can become an additional opt-in training dataset after export and validation.

## AiTeach data collected on device

When the user enables AiTeach learning in Settings, the app may collect locally:
- dialogue pairs (user message → assistant reply);
- user-confirmed grammar corrections (original text → corrected text);
- image examples (a private app-storage copy of the selected image → on-device ML Kit labels).

The user can delete AiTeach examples, image copies and the tiny local experimental checkpoint from Settings. Nothing in this collection is uploaded automatically. Do not send private conversations or images to a training service without a separate explicit export/upload action.

Important distinction: the current on-device AiTeach trainer is a tiny CBOW/softmax proof of concept. It updates small word-context weights; it does not fine-tune the 15M Ocean 2.1 Transformer, and image labels are not vision-model training. A future export pipeline must package validated text examples and image files for a separate Colab fine-tuning run.

## Android activation requirements

The raw .pt bundle is not directly executable by Android. Add a verified conversion/export route, tokenizer and matching local inference engine before marking Ocean 2.1 ready in the model picker. Keep the model experimental until tested on-device.