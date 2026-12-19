"""Generate a clip as one causal space-time sequence, then encode a GIF."""
import argparse
import torch
from PIL import Image
from jellysea_painter import JellySeaWorldModel,caption_tokens

def main():
 p=argparse.ArgumentParser();p.add_argument("--model",default="training/output/jellysea-world.pt");p.add_argument("--prompt",required=True);p.add_argument("--out",default="jellysea-world.gif");p.add_argument("--temperature",type=float,default=0.1)
 a=p.parse_args();dev="cuda" if torch.cuda.is_available() else "cpu";ck=torch.load(a.model,map_location=dev,weights_only=False);c=ck["config"]
 model=JellySeaWorldModel(**c).to(dev);model.load_state_dict(ck["state_dict"])
 tokens=torch.tensor([caption_tokens(a.prompt)],device=dev);clip=model.generate_clip(tokens,a.temperature)[0]
 frames=[]
 for frame in clip:
  arr=((frame.permute(1,2,0).cpu()*0.5+0.5)*255).clamp(0,255).byte().numpy()
  frames.append(Image.fromarray(arr).resize((256,256),Image.Resampling.BICUBIC))
 frames[0].save(a.out,save_all=True,append_images=frames[1:],duration=125,loop=0);print("Saved",a.out)
if __name__=="__main__":main()
