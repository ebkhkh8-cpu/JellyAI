"""Train a causal space-time world model on captioned ordered frame folders."""
import argparse
from pathlib import Path
import torch
from torch.utils.data import Dataset,DataLoader
from PIL import Image
from jellysea_painter import JellySeaWorldModel,caption_tokens,patchify

class Clips(Dataset):
 def __init__(self,root,frames):
  self.items=[p for p in Path(root).iterdir() if p.is_dir() and (p/"caption.txt").exists()];self.frames=frames
  if not self.items:raise SystemExit("Add clip folders with caption.txt and frame_000.png ...")
 def __len__(self):return len(self.items)
 def __getitem__(self,i):
  d=self.items[i];paths=sorted(d.glob("frame_*.png"))[:self.frames]
  if len(paths)!=self.frames:raise ValueError(f"{d} needs {self.frames} frames")
  imgs=[]
  for p in paths:
   im=Image.open(p).convert("RGB").resize((32,32))
   imgs.append(torch.frombuffer(bytearray(im.tobytes()),dtype=torch.uint8).float().reshape(32,32,3).permute(2,0,1)/127.5-1)
  return torch.stack(imgs),torch.tensor(caption_tokens((d/"caption.txt").read_text(encoding="utf-8")),dtype=torch.long)

def main():
 p=argparse.ArgumentParser();p.add_argument("--data",default="training/video_data");p.add_argument("--out",default="training/output");p.add_argument("--steps",type=int,default=2000);p.add_argument("--batch",type=int,default=2);p.add_argument("--frames",type=int,default=8);p.add_argument("--lr",type=float,default=2e-4)
 a=p.parse_args();dev="cuda" if torch.cuda.is_available() else "cpu";loader=DataLoader(Clips(a.data,a.frames),batch_size=a.batch,shuffle=True)
 model=JellySeaWorldModel(frames=a.frames).to(dev);opt=torch.optim.AdamW(model.parameters(),lr=a.lr);step=0
 while step<a.steps:
  for clip,tokens in loader:
   b,t,c,h,w=clip.shape;seq=patchify(clip.reshape(b*t,c,h,w).to(dev),8).reshape(b,t*16,-1);tokens=tokens.to(dev)
   pred=model(seq,tokens);loss=torch.nn.functional.smooth_l1_loss(pred,seq)
   opt.zero_grad(set_to_none=True);loss.backward();torch.nn.utils.clip_grad_norm_(model.parameters(),1.0);opt.step();step+=1
   if step%25==0:print(f"step={step} space_time_loss={loss.item():.5f}",flush=True)
   if step>=a.steps:break
 out=Path(a.out);out.mkdir(parents=True,exist_ok=True)
 torch.save({"state_dict":model.cpu().state_dict(),"config":{"frames":a.frames,"image_size":32,"patch_size":8,"dim":192,"layers":6,"heads":6},"trained_from_scratch":True},out/"jellysea-world.pt")
 print("Saved",out/"jellysea-world.pt")
if __name__=="__main__":main()
