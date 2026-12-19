"""Train JellySeaImage from scratch on image/caption pairs.

Dataset layout: training/image_data/example.png + example.txt (caption).
"""
import argparse
from pathlib import Path
import torch
from torch.utils.data import Dataset, DataLoader
from PIL import Image
from jellysea_vision import JellySeaImage, tokenize_caption, diffusion_loss

class ImageCaptions(Dataset):
    def __init__(self, root):
        self.items = [(p, p.with_suffix(".txt")) for p in Path(root).rglob("*") if p.suffix.lower() in {".png", ".jpg", ".jpeg", ".webp"} and p.with_suffix(".txt").exists()]
        if not self.items:
            raise SystemExit("No image/caption pairs. Add image.png and image.txt files.")
    def __len__(self): return len(self.items)
    def __getitem__(self, index):
        image_path, caption_path = self.items[index]
        image = Image.open(image_path).convert("RGB").resize((64, 64))
        pixels = torch.tensor(list(image.tobytes()), dtype=torch.float32).view(64,64,3).permute(2,0,1) / 127.5 - 1
        caption = tokenize_caption(caption_path.read_text(encoding="utf-8"))
        return pixels, torch.tensor(caption, dtype=torch.long)

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--data",default="training/image_data"); p.add_argument("--out",default="training/output")
    p.add_argument("--steps",type=int,default=1000); p.add_argument("--batch",type=int,default=4)
    p.add_argument("--lr",type=float,default=1e-4); p.add_argument("--channels",type=int,default=96)
    a=p.parse_args()
    device="cuda" if torch.cuda.is_available() else "cpu"
    loader=DataLoader(ImageCaptions(a.data),batch_size=a.batch,shuffle=True,drop_last=False)
    model=JellySeaImage(channels=a.channels).to(device); opt=torch.optim.AdamW(model.parameters(),lr=a.lr)
    step=0
    while step<a.steps:
        for images,tokens in loader:
            images,tokens=images.to(device),tokens.to(device)
            loss=diffusion_loss(model,images,tokens)
            opt.zero_grad(set_to_none=True); loss.backward(); torch.nn.utils.clip_grad_norm_(model.parameters(),1.0); opt.step()
            step+=1
            if step%25==0: print(f"step={step} loss={loss.item():.5f}",flush=True)
            if step>=a.steps: break
    out=Path(a.out); out.mkdir(parents=True,exist_ok=True)
    torch.save({"state_dict":model.cpu().state_dict(),"config":{"channels":a.channels,"dim":128},"trained_from_scratch":True},out/"jellysea-image.pt")
    print("Saved",out/"jellysea-image.pt")
if __name__=="__main__": main()
