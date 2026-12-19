"""Train JellySeaVideo from scratch on folders of ordered frame images.

Dataset layout: training/video_data/clip_001/caption.txt and frame_000.png ... frame_N.png.
"""
import argparse
from pathlib import Path
import torch
from torch.utils.data import Dataset, DataLoader
from PIL import Image
from jellysea_vision import JellySeaVideo, tokenize_caption, diffusion_loss

class Clips(Dataset):
    def __init__(self, root, frames):
        self.items=[p for p in Path(root).iterdir() if p.is_dir() and (p/"caption.txt").exists()]
        self.frames=frames
        if not self.items: raise SystemExit("No clip folders with caption.txt found.")
    def __len__(self): return len(self.items)
    def __getitem__(self,index):
        folder=self.items[index]
        paths=sorted(folder.glob("frame_*.png"))[:self.frames]
        if len(paths)<self.frames: raise ValueError(f"{folder} needs {self.frames} frame_*.png files")
        data=[]
        for path in paths:
            im=Image.open(path).convert("RGB").resize((32,32))
            data.append(torch.tensor(list(im.tobytes()),dtype=torch.float32).view(32,32,3).permute(2,0,1)/127.5-1)
        caption=tokenize_caption((folder/"caption.txt").read_text(encoding="utf-8"))
        return torch.stack(data),torch.tensor(caption,dtype=torch.long)

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--data",default="training/video_data");p.add_argument("--out",default="training/output")
    p.add_argument("--steps",type=int,default=500);p.add_argument("--batch",type=int,default=2)
    p.add_argument("--frames",type=int,default=8);p.add_argument("--lr",type=float,default=1e-4)
    a=p.parse_args();device="cuda" if torch.cuda.is_available() else "cpu"
    loader=DataLoader(Clips(a.data,a.frames),batch_size=a.batch,shuffle=True)
    model=JellySeaVideo().to(device);opt=torch.optim.AdamW(model.parameters(),lr=a.lr);step=0
    while step<a.steps:
        for clips,tokens in loader:
            clips,tokens=clips.to(device),tokens.to(device)
            loss=diffusion_loss(model,clips,tokens)
            opt.zero_grad(set_to_none=True);loss.backward();torch.nn.utils.clip_grad_norm_(model.parameters(),1.0);opt.step()
            step+=1
            if step%25==0:print(f"step={step} loss={loss.item():.5f}",flush=True)
            if step>=a.steps:break
    out=Path(a.out);out.mkdir(parents=True,exist_ok=True)
    torch.save({"state_dict":model.cpu().state_dict(),"config":{"frames":a.frames,"dim":128},"trained_from_scratch":True},out/"jellysea-video.pt")
    print("Saved",out/"jellysea-video.pt")
if __name__=="__main__":main()
