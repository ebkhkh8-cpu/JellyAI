"""Train JellySea's from-scratch autoregressive patch painter.

Each sample is a real image paired with one randomly selected human caption.
The model predicts image patches in raster order; no procedural shapes are used.
"""
import argparse
import random
from pathlib import Path
import torch
from torch.utils.data import Dataset, DataLoader
from PIL import Image
from jellysea_painter import JellySeaPainter, caption_tokens, patchify

class Pairs(Dataset):
    def __init__(self, root):
        self.items = [(p, p.with_suffix(".txt")) for p in Path(root).rglob("*")
                      if p.suffix.lower() in {".png", ".jpg", ".jpeg", ".webp"}
                      and p.with_suffix(".txt").exists()]
        if not self.items:
            raise SystemExit("No image/caption pairs. Run prepare_flickr8k.py first.")
    def __len__(self):
        return len(self.items)
    def __getitem__(self, i):
        image_path, caption_path = self.items[i]
        captions = [x.strip() for x in caption_path.read_text(encoding="utf-8").splitlines() if x.strip()]
        caption = random.choice(captions) if captions else image_path.stem.replace("_", " ")
        im = Image.open(image_path).convert("RGB").resize((64, 64), Image.Resampling.LANCZOS)
        x = torch.frombuffer(bytearray(im.tobytes()), dtype=torch.uint8).float().reshape(64, 64, 3).permute(2, 0, 1) / 127.5 - 1
        return x, torch.tensor(caption_tokens(caption), dtype=torch.long)

def main():
    p = argparse.ArgumentParser()
    p.add_argument("--data", default="training/image_data")
    p.add_argument("--out", default="training/output")
    p.add_argument("--steps", type=int, default=50000)
    p.add_argument("--batch", type=int, default=16)
    p.add_argument("--lr", type=float, default=1e-4)
    p.add_argument("--save-every", type=int, default=1000)
    p.add_argument("--resume", default="")
    a = p.parse_args()
    dev = "cuda" if torch.cuda.is_available() else "cpu"
    loader = DataLoader(Pairs(a.data), batch_size=a.batch, shuffle=True, drop_last=True,
                        num_workers=2, pin_memory=(dev == "cuda"))
    model = JellySeaPainter().to(dev)
    opt = torch.optim.AdamW(model.parameters(), lr=a.lr, betas=(0.9, 0.95), weight_decay=0.01)
    step = 0
    if a.resume:
        ck = torch.load(a.resume, map_location=dev, weights_only=False)
        model.load_state_dict(ck["state_dict"])
        if "optimizer" in ck:
            opt.load_state_dict(ck["optimizer"])
        step = int(ck.get("step", 0))
        print(f"Resumed at step {step}", flush=True)
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    model.train()
    while step < a.steps:
        for images, tokens in loader:
            images, tokens = images.to(dev, non_blocking=True), tokens.to(dev, non_blocking=True)
            target = patchify(images, 8)
            pred = model(target, tokens)
            loss = torch.nn.functional.smooth_l1_loss(pred, target)
            opt.zero_grad(set_to_none=True)
            loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), 1.0)
            opt.step()
            step += 1
            if step % 50 == 0:
                print(f"step={step}/{a.steps} patch_loss={loss.item():.5f}", flush=True)
            if step % a.save_every == 0 or step >= a.steps:
                path = out / "jellysea-painter-latest.pt"
                torch.save({"state_dict": model.state_dict(), "optimizer": opt.state_dict(),
                            "step": step, "config": {"image_size":64,"patch_size":8,
                            "dim":192,"layers":6,"heads":6}, "trained_from_scratch": True,
                            "dataset": "Flickr8k"}, path)
                print("Checkpoint:", path, flush=True)
            if step >= a.steps:
                break
    final = out / "jellysea-painter.pt"
    torch.save({"state_dict": model.cpu().state_dict(),
                "config": {"image_size":64,"patch_size":8,"dim":192,"layers":6,"heads":6},
                "trained_from_scratch": True, "dataset": "Flickr8k", "steps": step}, final)
    print("Saved", final, flush=True)

if __name__ == "__main__":
    main()
