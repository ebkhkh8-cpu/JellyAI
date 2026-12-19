"""Train the patch-by-patch canvas painter from paired images and captions."""
import argparse
from pathlib import Path
import torch
from torch.utils.data import Dataset,DataLoader
from PIL import Image
from jellysea_painter import JellySeaPainter,caption_tokens,patchify

class Pairs(Dataset):
 def __init__(self,root):
  self.items=[(p,p.with_suffix(".txt")) for p in Path(root).rglob("*") if p.suffix.lower() in {".png",".jpg",".jpeg",".webp"} and p.with_suffix(".txt").exists()]
  if not self.items:raise SystemExit("Add image/caption pairs: image.png and image.txt")
 def __len__(self):return len(self.items)
 def __getitem__(self,i):
  p,t=self.items[i]; im=Image.open(p).convert("RGB").resize((64,64))
  x=torch.frombuffer(bytearray(im.tobytes()),dtype=torch.uint8).float().reshape(64,64,3).permute(2,0,1)/127.5-1
  return x,torch.tensor(caption_tokens(t.read_text(encoding="utf-8")),dtype=torch.long)

def main():
 p=argparse.ArgumentParser();p.add_argument("--data",default="training/image_data");p.add_argument("--out",default="training/output")
 p.add_argument("--steps",type=int,default=2000);p.add_argument("--batch",type=int,default=8);p.add_argument("--lr",type=float,default=2e-4)
 a=p.parse_args();dev="cuda" if torch.cuda.is_available() else "cpu"
 loader=DataLoader(Pairs(a.data),batch_size=a.batch,shuffle=True,drop_last=True)
 model=JellySeaPainter().to(dev);opt=torch.optim.AdamW(model.parameters(),lr=a.lr);step=0
 while step<a.steps:
  for images,tokens in loader:
   target=patchify(images.to(dev),8);tokens=tokens.to(dev)
   pred=model(target,tokens);loss=torch.nn.functional.smooth_l1_loss(pred,target)
   opt.zero_grad(set_to_none=True);loss.backward();torch.nn.utils.clip_grad_norm_(model.parameters(),1.0);opt.step();step+=1
   if step%50==0:print(f"step={step} patch_loss={loss.item():.5f}",flush=True)
   if step>=a.steps:break
 out=Path(a.out);out.mkdir(parents=True,exist_ok=True)
 torch.save({"state_dict":model.cpu().state_dict(),"config":{"image_size":64,"patch_size":8,"dim":192,"layers":6,"heads":6},"trained_from_scratch":True},out/"jellysea-painter.pt")
 print("Saved",out/"jellysea-painter.pt")
if __name__=="__main__":main()
