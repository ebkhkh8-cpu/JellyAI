"""Train JellySea from random initialization on UTF-8 text files."""
import argparse, json
from pathlib import Path
import torch
from jellysea_model import JellySea

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--data",default="training/data"); p.add_argument("--out",default="training/output")
    p.add_argument("--steps",type=int,default=2000); p.add_argument("--batch",type=int,default=16)
    p.add_argument("--context",type=int,default=256); p.add_argument("--dim",type=int,default=128)
    p.add_argument("--layers",type=int,default=4); p.add_argument("--heads",type=int,default=4)
    p.add_argument("--lr",type=float,default=3e-4); a=p.parse_args()
    paths=list(Path(a.data).rglob("*.txt"))
    if not paths: raise SystemExit("No text files. Run collect_wikipedia.py first.")
    raw=b"\n\n".join(f.read_bytes() for f in paths)
    if len(raw)<a.context+2: raise SystemExit("Not enough training text.")
    data=torch.tensor(list(raw),dtype=torch.long)
    device="cuda" if torch.cuda.is_available() else "cpu"
    model=JellySea(a.dim,a.layers,a.heads,a.context).to(device)
    opt=torch.optim.AdamW(model.parameters(),lr=a.lr); model.train()
    for step in range(1,a.steps+1):
        starts=torch.randint(0,len(data)-a.context-1,(a.batch,))
        x=torch.stack([data[i:i+a.context] for i in starts]).to(device)
        y=torch.stack([data[i+1:i+a.context+1] for i in starts]).to(device)
        _,loss=model(x,y); opt.zero_grad(set_to_none=True); loss.backward()
        torch.nn.utils.clip_grad_norm_(model.parameters(),1.0); opt.step()
        if step%100==0: print(f"step={step} loss={loss.item():.4f}",flush=True)
    out=Path(a.out); out.mkdir(parents=True,exist_ok=True)
    torch.save({"model":model.state_dict(),"config":vars(a),"vocab":"raw_utf8_bytes"},out/"jellysea.pt")
    (out/"model-info.json").write_text(json.dumps({"architecture":"JellySea byte Transformer","trained_from_scratch":True,"steps":a.steps,"device":device},indent=2))
    print("Saved",out/"jellysea.pt")
if __name__=="__main__": main()
