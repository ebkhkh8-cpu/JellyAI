"""Generate a 64x64 image from a trained JellySeaImage checkpoint."""
import argparse
from pathlib import Path
import torch
from PIL import Image
from jellysea_vision import JellySeaImage, tokenize_caption

def alpha_bar(t, steps, device):
    return torch.cos(((t.float()/steps)+0.008)/1.008*torch.pi/2).square().clamp(1e-5,0.9999)

def main():
    p=argparse.ArgumentParser();p.add_argument("--model",default="training/output/jellysea-image.pt")
    p.add_argument("--prompt",required=True);p.add_argument("--out",default="jellysea-image.png")
    p.add_argument("--steps",type=int,default=100);p.add_argument("--seed",type=int,default=7)
    a=p.parse_args();torch.manual_seed(a.seed);device="cuda" if torch.cuda.is_available() else "cpu"
    ckpt=torch.load(a.model,map_location=device,weights_only=False);cfg=ckpt["config"]
    model=JellySeaImage(dim=cfg.get("dim",128),channels=cfg["channels"]).to(device)
    model.load_state_dict(ckpt["state_dict"]);model.eval()
    tokens=torch.tensor([tokenize_caption(a.prompt)],dtype=torch.long,device=device)
    x=torch.randn(1,3,64,64,device=device)
    with torch.no_grad():
        for step in reversed(range(a.steps)):
            t=torch.full((1,),step,device=device,dtype=torch.long)
            at=alpha_bar(t,a.steps,device).view(1,1,1,1)
            prev_t=torch.full((1,),max(step-1,0),device=device,dtype=torch.long)
            ap=alpha_bar(prev_t,a.steps,device).view(1,1,1,1) if step>0 else torch.ones_like(at)
            eps=model(x,t,tokens)
            clean=((x-(1-at).sqrt()*eps)/at.sqrt()).clamp(-1,1)
            x=ap.sqrt()*clean+(1-ap).sqrt()*eps if step>0 else clean
    pixels=((x[0].permute(1,2,0).cpu()*0.5+0.5)*255).clamp(0,255).byte().numpy()
    Image.fromarray(pixels).save(a.out);print("Saved",Path(a.out).resolve())
if __name__=="__main__":main()
