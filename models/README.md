# JellyAI model folders

- `dialogAI/DialogAI.pt`: dialogue-first language model trained from scratch. Bundle format: `JellyAI-DialogAI`.
- `ocean2/Ocean2.pt`: reserved for the later Wikipedia language-model phase.
- `visionAI/`: reserved for a future image encoder and vision-language adapter.

The binary model files are uploaded separately after Colab training. Folder names describe roles; the Android app must still implement and verify the corresponding model loader before claiming inference works.
