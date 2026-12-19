"""Run a trained JellySea byte-Transformer checkpoint."""
import argparse
import torch
from jellysea_model import JellySea

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--model",default="training/output/jellysea.pt")
    p.add_argument("--prompt",default="Привет!")
    p.add_argument("--tokens",type=int,default=200)
    p.add_argument("--temperature",type=float,default=0.85)
    a=p.parse_args()
    ckpt=torch.load(a.model,map_location="cpu",weights_only=False)
    cfg=ckpt["config"]
    model=JellySea(cfg["dim"],cfg["layers"],cfg["heads"],cfg["context"])
    model.load_state_dict(ckpt["model"]);model.eval()
    ids=torch.tensor(list(a.prompt.encode("utf-8")),dtype=torch.long)[None,:]
    with torch.no_grad():
        for _ in range(a.tokens):
            window=ids[:,-cfg["context"]:]
            logits,_=model(window)
            next_logits=logits[0,-1]/max(a.temperature,0.05)
            probs=torch.softmax(next_logits,dim=-1)
            nxt=torch.multinomial(probs,1).view(1,1)
            ids=torch.cat([ids,nxt],dim=1)
    print(bytes(ids[0].tolist()).decode("utf-8",errors="replace"))
if __name__=="__main__":main()
