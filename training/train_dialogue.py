#!/usr/bin/env python3
"""Dialogue fine-tuning for JellyAI Ocean 2.0. Requires a completed Ocean2.pt bundle."""
import argparse, json, os, random, tempfile
from pathlib import Path
import torch
from torch.utils.data import Dataset, DataLoader
from datasets import load_dataset
from transformers import GPT2Config, GPT2LMHeadModel
from tokenizers import Tokenizer

def args():
    p=argparse.ArgumentParser()
    p.add_argument("--base", required=True, help="Path to completed Ocean2.pt")
    p.add_argument("--out", default="/content/drive/MyDrive/JellyAI/DialogAI/DialogAI.pt")
    p.add_argument("--work", default="/content/dialogai-work")
    p.add_argument("--steps", type=int, default=1200)
    p.add_argument("--max-examples", type=int, default=12000)
    p.add_argument("--block", type=int, default=256)
    p.add_argument("--batch", type=int, default=1)
    p.add_argument("--grad-accum", type=int, default=8)
    p.add_argument("--save-every", type=int, default=100)
    p.add_argument("--seed", type=int, default=42)
    return p.parse_args()

def get_dialogues(limit):
    made=0
    # UltraChat supplies multi-turn instruction conversations.
    try:
        ds=load_dataset("HuggingFaceH4/ultrachat_200k", split="train_sft", streaming=True)
        for row in ds:
            msgs=row.get("messages") or []
            turns=[]
            for m in msgs:
                role=m.get("role","")
                content=(m.get("content") or "").strip()
                if role in ("user","assistant") and content:
                    turns.append((role,content))
            if len(turns)>=2 and turns[0][0]=="user" and any(r=="assistant" for r,_ in turns):
                yield turns
                made+=1
                if made>=limit//2: break
    except Exception as e:
        print("UltraChat source warning:",str(e)[:200],flush=True)
    # OpenAssistant contributes English and Russian branching conversations.
    try:
        ds=load_dataset("OpenAssistant/oasst1", split="train")
        rows=list(ds)
        by_id={str(r.get("message_id")):r for r in rows if r.get("message_id")}
        children={}
        for r in rows:
            parent=r.get("parent_id")
            if parent:
                children.setdefault(str(parent),[]).append(r)
        roots=[r for r in rows if not r.get("parent_id") and r.get("role")=="prompter" and r.get("lang") in ("en","ru")]
        for root in roots:
            stack=[(root,[("user",(root.get("text") or "").strip())])]
            while stack and made<limit:
                node,path=stack.pop()
                kids=children.get(str(node.get("message_id")),[])
                for child in kids:
                    role="assistant" if child.get("role")=="assistant" else "user"
                    txt=(child.get("text") or "").strip()
                    newpath=path+([(role,txt)] if txt else [])
                    if role=="assistant" and len(newpath)>=2:
                        yield newpath
                        made+=1
                        if made>=limit: return
                    else:
                        stack.append((child,newpath))
    except Exception as e:
        print("OpenAssistant source warning:",str(e)[:200],flush=True)

class Packed(Dataset):
    def __init__(self, examples, block): self.examples=examples; self.block=block
    def __len__(self): return len(self.examples)
    def __getitem__(self,i):
        x,y=self.examples[i]
        return torch.tensor(x,dtype=torch.long),torch.tensor(y,dtype=torch.long)

def encode_dialogues(tokenizer, limit, block):
    bos=tokenizer.token_to_id("[BOS]") or tokenizer.token_to_id("<|endoftext|>") or 0
    eos=tokenizer.token_to_id("[EOS]") or tokenizer.token_to_id("<|endoftext|>") or bos
    packed=[]; buf=[]; labels=[]; seen=0
    for turns in get_dialogues(limit):
        ids=[]; labs=[]
        for role,text in turns:
            prefix=("User:\n" if role=="user" else "Assistant:\n")
            pre=tokenizer.encode(prefix).ids
            body=tokenizer.encode(text).ids
            ids.extend(pre+body+[eos])
            labs.extend([-100]*len(pre)+(body if role=="assistant" else [-100]*len(body))+[-100 if role=="user" else eos])
        if not ids: continue
        buf.extend(ids); labels.extend(labs); seen+=1
        while len(buf)>=block+1:
            x=buf[:block]; y=labels[1:block+1]
            if any(v!=-100 for v in y): packed.append((x,y))
            buf=buf[block:]; labels=labels[block:]
        if seen%500==0: print(f"Prepared {seen} dialogues; training blocks {len(packed)}",flush=True)
    if len(packed)<20: raise RuntimeError("Not enough dialogue examples were downloaded.")
    print("Dialogue examples:",seen,"| training blocks:",len(packed),flush=True)
    return packed

def atomic_save(obj,path):
    path=Path(path); path.parent.mkdir(parents=True,exist_ok=True)
    tmp=path.with_suffix(path.suffix+".tmp")
    torch.save(obj,tmp); os.replace(tmp,path)

def main():
    a=args(); random.seed(a.seed); torch.manual_seed(a.seed)
    base=Path(a.base)
    if not base.exists():
        raise FileNotFoundError(f"Base Ocean2.pt not found: {base}. Dialogue fine-tuning cannot start without the trained base model.")
    print("Loading Ocean 2.0 base bundle...",flush=True)
    bundle=torch.load(base,map_location="cpu",weights_only=False)
    if bundle.get("format")!="JellyAI-Ocean2" or "state_dict_fp16" not in bundle:
        raise RuntimeError("The selected file is not a completed JellyAI Ocean2 bundle.")
    tokenizer=Tokenizer.from_str(bundle["tokenizer_json"])
    cfg=GPT2Config.from_dict(bundle["config"])
    model=GPT2LMHeadModel(cfg)
    missing,unexpected=model.load_state_dict(bundle["state_dict_fp16"],strict=False)
    if missing: raise RuntimeError("Base weights incomplete: "+str(missing[:5]))
    if unexpected: print("Unused base keys:",unexpected[:5],flush=True)
    del bundle
    device="cuda" if torch.cuda.is_available() else "cpu"
    model.to(device)
    print("Device:",device,"| parameters:",sum(p.numel() for p in model.parameters()),flush=True)
    examples=encode_dialogues(tokenizer,a.max_examples,a.block)
    loader=DataLoader(Packed(examples,a.block),batch_size=a.batch,shuffle=True,drop_last=True)
    opt=torch.optim.AdamW(model.parameters(),lr=1e-5,betas=(0.9,0.95),weight_decay=0.01)
    scaler=torch.amp.GradScaler("cuda",enabled=device=="cuda")
    work=Path(a.work); work.mkdir(parents=True,exist_ok=True)
    model.train(); step=0; opt.zero_grad(set_to_none=True); accum=0; total=0.0
    while step<a.steps:
        for x,y in loader:
            x=x.to(device); y=y.to(device)
            with torch.autocast(device_type="cuda",dtype=torch.float16,enabled=device=="cuda"):
                loss=model(input_ids=x,labels=y).loss/a.grad_accum
            scaler.scale(loss).backward(); accum+=1; total+=loss.item()*a.grad_accum
            if accum>=a.grad_accum:
                scaler.unscale_(opt); torch.nn.utils.clip_grad_norm_(model.parameters(),1.0)
                scaler.step(opt); scaler.update(); opt.zero_grad(set_to_none=True)
                step+=1; accum=0
                if step%10==0:
                    print(f"dialogue step {step}/{a.steps} | loss {total/10:.4f}",flush=True); total=0.0
                if step%a.save_every==0:
                    state={k:v.detach().cpu().half().contiguous() for k,v in model.state_dict().items()}
                    ck={"format":"JellyAI-DialogAI-Checkpoint","base":"Ocean2.0","step":step,"config":cfg.to_dict(),"tokenizer_json":tokenizer.to_str(),"state_dict_fp16":state,"optimizer":opt.state_dict()}
                    atomic_save(ck,work/"DialogAI-checkpoint.pt")
                    print("Checkpoint saved at step",step,flush=True)
                if step>=a.steps: break
    model.eval()
    state={k:v.detach().cpu().half().contiguous() for k,v in model.state_dict().items()}
    result={"format":"JellyAI-DialogAI","version":"1.0","base_model":"JellyAI Ocean 2.0","training_type":"supervised_dialogue_finetune","config":cfg.to_dict(),"tokenizer_json":tokenizer.to_str(),"tokenizer_config":{"bos_token":"[BOS]","eos_token":"[EOS]"},"state_dict_fp16":state,"training":{"steps":step,"max_examples":a.max_examples,"block":a.block,"sources":["HuggingFaceH4/ultrachat_200k","OpenAssistant/oasst1"]}}
    atomic_save(result,a.out)
    print("DONE — single dialogue model file:",a.out,flush=True)
    print("Size MiB:",round(Path(a.out).stat().st_size/1024/1024,2),flush=True)

if __name__=="__main__": main()
