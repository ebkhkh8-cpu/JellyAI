"""Generate an image by autoregressively painting canvas patches."""
import argparse
import torch
from PIL import Image
from jellysea_painter import JellySeaPainter,caption_tokens

def main():
 p=argparse.ArgumentParser();p.add_argument("--model",default="training/output/jellysea-painter.pt");p.add_argument("--prompt",required=True);p.add_argument("--out",default="jellysea-paint.png");p.add_argument("--temperature",type=float,default=0.12)
 a=p.parse_args();dev="cuda" if torch.cuda.is_available() else "cpu"
 ck=torch.load(a.model,map_location=dev,weights_only=False);c=ck["config"]
 model=JellySeaPainter(**c).to(dev);model.load_state_dict(ck["state_dict"])
 tokens=torch.tensor([caption_tokens(a.prompt)],device=dev)
 img=model.paint(tokens,a.temperature)[0].permute(1,2,0).cpu()
 arr=((img*0.5+0.5)*255).clamp(0,255).byte().numpy();Image.fromarray(arr).save(a.out)
 print("Saved",a.out)
if __name__=="__main__":main()
