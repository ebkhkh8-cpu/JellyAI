# JellyCode Mini 15M integration notes

The Colab notebook is expected to create one checkpoint at:

`/content/drive/MyDrive/JellyAI/JellyCode-Mini-15M.pt`

The checkpoint should remain in Drive or a GitHub Release/LFS location rather than a normal source commit.

Android import destination (inside app-private storage):

`files/models/jellycode-mini/JellyCode-Mini-15M.pt`

A raw PyTorch checkpoint is not directly executable by the current Android app. It must first be converted to an Android-supported inference format with the matching tokenizer/config. Do not wire the model picker to claim the model is ready until this is implemented and tested.

Routing policy:
- JellyCode and programming subtasks in Ultra/INF can use this code model after inference is implemented.
- Ultra and INF remain orchestration capabilities, not additional trained models.
- General chat and image recognition must use their own appropriate engines, not the code model.

See `models/jellycode-mini/README.md` for the activation checklist.
