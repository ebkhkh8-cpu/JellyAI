"""Generate a tiny GIF from a trained JellySeaVideo checkpoint."""
import argparse
from pathlib import Path
import torch
from PIL import Image
from jellysea_vision import JellySeaVideo, tokenize_caption

def alpha_bar(t,steps):
    return torch.cos(((t.float()/steps)+0.008)/1.008*torch.pi/2).square().clamp(1e-5,0.9999)

def main():
    p=argparse.ArgumentParser();p.add_argument("--model",default="training/output/jellysea-video.pt")
    p.add_argument("--prompt",required=True);p.add_argument("--out",default="jellysea-video.gif")
    p.add_argument("--steps",type=int,default=100);p.add_argument("--frames",type=int,default=8)
    p.add_argument("--seed",type=int,default=7);a=p.parse_args()
    torch.manual_seed(a.seed);device="cuda" if torch.cuda.is_available() else "cpu"
    ckpt=torch.load(a.model,map_location=device,weights_only=False);cfg=ckpt["config"]
    model=JellySeaVideo(dim=cfg.get("dim",128)).to(device);model.load_state_dict(ckpt["state_dict"]);model.eval()
    tokens=torch.tensor([tokenize_caption(a.prompt)],dtype=torch.long,device=device)
    x=torch.randn(1,a.frames,3,32,32,device=device)
    with torch.no_grad():
        for step in reversed(range(a.steps)):
            t=torch.full((1,),step,device=device,dtype=torch.long)
            at=alpha_bar(t,a.steps).view(1,1,1,1,1)
            ap=alpha_bar(torch.full((1,),max(step-1,0),device=device,dtype=torch.long),a.steps).view(1,1,1,1,1) if step>0 else torch.ones_like(at)
            eps=model(x,t,tokens);clean=((x-(1-at).sqrt()*eps)/at.sqrt()).clamp(-1,1)
            x=ap.sqrt()*clean+(1-ap).sqrt()*eps if step>0 else clean
    frames=[]
    for frame in x[0]:
        arr=((frame.permute(1,2,0).cpu()*0.5+0.5)*255).clamp(0,255).byte().numpy()
        frames.append(Image.fromarray(arr).resize((256,256),Image.Resampling.NEAREST))
    frames[0].save(a.out,save_all=True,append_images=frames[1:],duration=150,loop=0)
    print("Saved",Path(a.out).resolve())
if __name__=="__main__":main()
