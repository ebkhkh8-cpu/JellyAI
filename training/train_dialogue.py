#!/usr/bin/env python3
"""Train JellyAI DialogAI from scratch on dialogue data; exports one portable bundle."""
import argparse, os, random
from pathlib import Path
import numpy as np
import torch
from torch.utils.data import Dataset, DataLoader
from datasets import load_dataset
from tokenizers import Tokenizer, models, trainers, pre_tokenizers, decoders
from transformers import GPT2Config, GPT2LMHeadModel

def parse():
    p=argparse.ArgumentParser()
    p.add_argument("--out",default="/content/drive/MyDrive/JellyAI/DialogAI/DialogAI.pt")
    p.add_argument("--max-dialogues",type=int,default=12000)
    p.add_argument("--vocab",type=int,default=12000)
    p.add_argument("--steps",type=int,default=1200)
    p.add_argument("--block",type=int,default=256)
    p.add_argument("--batch",type=int,default=2)
    p.add_argument("--seed",type=int,default=42)
    return p.parse_args()

def stream_dialogues(limit):
    count=0
    # Multi-turn assistant conversations.
    try:
        ds=load_dataset("HuggingFaceH4/ultrachat_200k",split="train_sft",streaming=True)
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
                count+=1
                if count>=limit:return
    except Exception as e:
        print("UltraChat unavailable:",str(e)[:160],flush=True)
    # OASST1 fallback/additional source.
    try:
        ds=load_dataset("OpenAssistant/oasst1",split="train",streaming=True)
        roots=[]; children={}
        for row in ds:
            parent=row.get("parent_id")
            if not parent and row.get("role")=="prompter":
                roots.append(row)
            elif parent:
                children.setdefault(str(parent),[]).append(row)
            if len(roots)>=limit*2: break
        for root in roots:
            rid=str(root.get("message_id"))
            stack=[(rid,[("user",(root.get("text") or "").strip())])]
            while stack:
                node,path=stack.pop()
                for child in children.get(node,[]):
                    role="assistant" if child.get("role")=="assistant" else "user"
                    txt=(child.get("text") or "").strip()
                    new=path+([(role,txt)] if txt else [])
                    if role=="assistant" and len(new)>=2:
                        yield new
                        count+=1
                        if count>=limit:return
                    else:
                        cid=child.get("message_id")
                        if cid: stack.append((str(cid),new))
    except Exception as e:
        print("OASST fallback unavailable:",str(e)[:160],flush=True)

def render(turns):
    return "\n".join(("User: " if r=="user" else "Assistant: ")+t for r,t in turns)+"\n"

class Blocks(Dataset):
    def __init__(self,blocks): self.blocks=blocks
    def __len__(self): return len(self.blocks)
    def __getitem__(self,i):
        x,y=self.blocks[i]
        return torch.tensor(x,dtype=torch.long),torch.tensor(y,dtype=torch.long)

def main():
    a=parse(); random.seed(a.seed); np.random.seed(a.seed); torch.manual_seed(a.seed)
    out=Path(a.out); out.parent.mkdir(parents=True,exist_ok=True)
    device="cuda" if torch.cuda.is_available() else "cpu"
    print("DialogAI FROM SCRATCH | device:",device,flush=True)
    work=Path("/content/dialogai-work"); work.mkdir(exist_ok=True)
    texts=[]
    for i,turns in enumerate(stream_dialogues(a.max_dialogues),1):
        txt=render(turns)
        if len(txt)>30: texts.append(txt)
        if i%500==0: print("Loaded dialogues:",i,flush=True)
    if len(texts)<100: raise RuntimeError("Too few dialogues downloaded. Check Colab internet/runtime and retry.")
    print("Dialogue corpus:",len(texts),"conversations",flush=True)
    tok=Tokenizer(models.BPE(unk_token="[UNK]"))
    tok.pre_tokenizer=pre_tokenizers.ByteLevel(add_prefix_space=False)
    tok.decoder=decoders.ByteLevel()
    trainer=trainers.BpeTrainer(vocab_size=a.vocab,min_frequency=2,
        special_tokens=["[UNK]","[BOS]","[EOS]","[PAD]"])
    tok.train_from_iterator(texts,trainer=trainer,length=len(texts))
    bos=tok.token_to_id("[BOS]"); eos=tok.token_to_id("[EOS]")
    print("Tokenizer vocab:",tok.get_vocab_size(),flush=True)
    ids=[]
    for i,txt in enumerate(texts,1):
        enc=tok.encode("[BOS]\n"+txt+"[EOS]")
        ids.extend(enc.ids)
        if i%1000==0: print("Tokenized",i,"dialogues; tokens",len(ids),flush=True)
    arr=np.asarray(ids,dtype=np.int32)
    blocks=[]
    for start in range(0,len(arr)-a.block-1,a.block):
        x=arr[start:start+a.block].astype(np.int64)
        y=arr[start+1:start+a.block+1].astype(np.int64)
        blocks.append((x,y))
    if len(blocks)<20: raise RuntimeError("Not enough token blocks for training.")
    cfg=GPT2Config(vocab_size=tok.get_vocab_size(),n_positions=a.block,n_ctx=a.block,
        n_embd=384,n_layer=6,n_head=6,bos_token_id=bos,eos_token_id=eos,
        pad_token_id=tok.token_to_id("[PAD]"),use_cache=True)
    model=GPT2LMHeadModel(cfg).to(device)
    print("Parameters:",sum(p.numel() for p in model.parameters()),"| blocks:",len(blocks),flush=True)
    loader=DataLoader(Blocks(blocks),batch_size=a.batch,shuffle=True,drop_last=True)
    opt=torch.optim.AdamW(model.parameters(),lr=2e-4,betas=(0.9,0.95),weight_decay=0.1)
    scaler=torch.amp.GradScaler("cuda",enabled=device=="cuda")
    model.train(); step=0; total=0.0
    while step<a.steps:
        for x,y in loader:
            x=x.to(device); y=y.to(device); opt.zero_grad(set_to_none=True)
            with torch.autocast(device_type="cuda",dtype=torch.float16,enabled=device=="cuda"):
                loss=model(input_ids=x,labels=y).loss
            scaler.scale(loss).backward(); scaler.unscale_(opt)
            torch.nn.utils.clip_grad_norm_(model.parameters(),1.0)
            scaler.step(opt); scaler.update()
            step+=1; total+=loss.item()
            if step%20==0:
                print(f"dialogue step {step}/{a.steps} | loss {total/20:.4f}",flush=True); total=0.0
            if step%100==0:
                ck={"format":"JellyAI-DialogAI-Checkpoint","step":step,"config":cfg.to_dict(),
                    "tokenizer_json":tok.to_str(),"state_dict_fp16":{k:v.detach().cpu().half() for k,v in model.state_dict().items()}}
                tmp=work/"DialogAI-checkpoint.pt.tmp"; torch.save(ck,tmp); os.replace(tmp,work/"DialogAI-checkpoint.pt")
                print("Checkpoint saved:",step,flush=True)
            if step>=a.steps: break
    bundle={"format":"JellyAI-DialogAI","version":"1.0","from_scratch":True,
        "config":cfg.to_dict(),"tokenizer_json":tok.to_str(),
        "tokenizer_config":{"bos_token":"[BOS]","eos_token":"[EOS]","unk_token":"[UNK]","pad_token":"[PAD]"},
        "state_dict_fp16":{k:v.detach().cpu().half().contiguous() for k,v in model.state_dict().items()},
        "training":{"steps":step,"dialogues":len(texts),"tokens":len(arr),"vocab_size":tok.get_vocab_size(),
        "sources":["HuggingFaceH4/ultrachat_200k","OpenAssistant/oasst1"],"seed":a.seed}}
    tmp=out.with_suffix(out.suffix+".tmp"); torch.save(bundle,tmp); os.replace(tmp,out)
    print("DONE — single file:",out,"| MiB:",round(out.stat().st_size/1024/1024,2),flush=True)

if __name__=="__main__": main()
