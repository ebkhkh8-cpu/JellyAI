# JellySea Sea 2.0 — original model research

All models are initialized randomly. No Qwen, Llama, Gemma, GPT, Stable Diffusion, Sora, or other pretrained model weights are downloaded.

## Image generation: progressive canvas painter

`jellysea_painter.py` implements a causal Transformer that predicts image patches in raster order. Every patch is conditioned on the prompt and all earlier patches. This is the closest implementation here to a model that progressively paints a canvas.

Prepare paired data:
```
training/image_data/fox.png
training/image_data/fox.txt
```
Caption text describes the image. Then:
```bash
python -m pip install -r training/requirements.txt
python training/train_painter.py --steps 2000
python training/paint_image.py --prompt "a red fox in a snowy forest"
```
The current prototype is 64x64 with 8x8 patches. It needs a substantial, diverse, licensed dataset to learn meaningful images.

## Video generation: causal space-time model

`JellySeaWorldModel` generates a clip as one sequence of space-time patches. Earlier frames and earlier patches are available as context when later patches are predicted. This is inspired by the general world-model/temporal-consistency approach used in modern video research; it is not Sora's architecture or quality.

Prepare each clip as:
```
training/video_data/fox_running/caption.txt
training/video_data/fox_running/frame_000.png
...
training/video_data/fox_running/frame_007.png
```
Use eight ordered frames per clip, then:
```bash
python training/train_world_video.py --steps 2000 --frames 8
python training/render_world_video.py --prompt "a red fox running through snow"
```
The starter model uses 32x32 frames and eight frames per clip. It is an experimental baseline, not a finished text-to-video generator.

## Tests

```bash
cd training
python -m unittest -v test_painter.py
python -m unittest -v test_vision.py
```
GitHub Actions runs these checks when training code changes.

## Other prototypes

- `jellysea_model.py`, `train.py`, `generate_text.py`: byte-level text Transformer.
- `jellysea_vision.py`, `train_images.py`, `train_video.py`: earlier diffusion research prototypes.
- `collect_wikipedia.py`: bounded public text collection for language-model experiments.

## Honest limits

Random weights initially generate meaningless outputs. Training for a few steps only tests the pipeline; it does not produce a useful image/video model. Strong quality needs much more data, compute, architecture iteration, and evaluation than free GitHub Actions provides. Python checkpoints are not yet integrated into the Android APK. Model weights can be stored on internal flash, but active layers and intermediate tensors still require RAM.


## Curiosity training rounds (Google Colab)

Open [JellyAI-Curiosity-Colab.ipynb](JellyAI-Curiosity-Colab.ipynb) in Google Colab. The notebook mounts Google Drive, installs the training dependencies, collects a bounded batch of public Wikipedia pages, creates study prompts grounded in those passages, and trains JellySea locally in the Colab runtime.

For a repeat session, the notebook detects `jellysea.pt` in Drive and resumes from those weights. Colab is used only as a temporary training computer: JellyAI does not call a hosted AI API to generate user replies. The current question prompts are generated from source text; there is no separate AI teacher, and this is not yet a true autonomous reasoning loop.

The current model is a small byte-level Transformer trained by next-byte prediction. It is an experimental language-model baseline, not GPT-3 quality. A trained checkpoint is saved to Google Drive. **The Android app does not yet load this checkpoint**; Android inference/runtime integration remains a separate required step. Free Colab sessions can disconnect and are not a permanent background worker.
