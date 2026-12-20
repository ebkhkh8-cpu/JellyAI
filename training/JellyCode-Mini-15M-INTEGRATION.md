# Ocean 2.1 15M integration notes

Ocean 2.1 is the central JellyAI language-model target for dialogue, general text and code. Do not describe the 15M checkpoint as code-only. Its training mix must include general text and code; instruction/dialogue fine-tuning is a separate required stage.

## AiTeach relationship

AiTeach is the opt-in data collector and tiny on-device training experiment:
- dialogue: user message → assistant response;
- grammar: user-confirmed original → corrected text;
- image: privately copied selected image → labels from on-device ML Kit recognition.

The app stores these examples locally. AiTeach current CBOW trainer does not update Ocean 2.1 Transformer weights and does not train a vision model. To use the data for Ocean 2.1, build an explicit user-controlled export and a Colab fine-tuning pipeline. Never auto-upload private chat or images.

## Android runtime

The raw .pt checkpoint is not directly loadable by the current Android app. Convert it with its tokenizer/config into a supported inference format, implement bounded local inference, then verify on-device before exposing Ocean 2.1 as ready. Ultra and INF remain tool/orchestration layers, not extra model weights.