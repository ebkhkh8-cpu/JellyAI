#!/usr/bin/env python3
"""Train JellyAI Ocean 2.0 from random initialization and export one portable file."""
import argparse, json, random
from pathlib import Path
import numpy as np
import torch
from torch.utils.data import Dataset, DataLoader
from datasets import load_dataset
from tokenizers import Tokenizer, models, trainers, pre_tokenizers, decoders
from transformers import GPT2Config, GPT2LMHeadModel

def parse():
    p=argparse.ArgumentParser()
    p.add_argument("--out",default="/content/drive/MyDrive/JellyAI/Ocean2.pt")
    p.add_argument("--max-docs",type=int,default=60000)
    p.add_argument("--vocab",type=int,default=16000)
    p.add_argument("--steps",type=int,default=12000)
    p.add_argument("--batch",type=int,default=8)
    p.add_argument("--block",type=int,default=256)
    p.add_argument("--seed",type=int,default=42)
    return p.parse_args()

def documents(limit):
    count=0
    for cfg in ("20231101.ru","20231101.en"):
        try:
            stream=load_dataset("wikimedia/wikipedia",cfg,split="train",streaming=True)
            for row in stream:
                t=(row.get("text") or "").strip()
                if len(t)<120: continue
                yield t
                count+=1
                if count>=limit: return
        except Exception as e:
            print("Source unavailable",cfg,str(e)[:180],flush=True)

class Blocks(Dataset):
    def __init__(self,ids,block): self.ids=ids; self.block=block
    def __len__(self): return max(0,(len(self.ids)-1)//self.block)
    def __getitem__(self,i):
        j=i*self.block
        return (torch.tensor(self.ids[j:j+self.block].astype(np.int64)),
                torch.tensor(self.ids[j+1:j+self.block+1].astype(np.int64)))

def main():
    a=parse(); random.seed(a.seed); np.random.seed(a.seed); torch.manual_seed(a.seed)
    out=Path(a.out); out.parent.mkdir(parents=True,exist_ok=True)
    work=Path("/content/ocean2-work"); work.mkdir(exist_ok=True)
    device="cuda" if torch.cuda.is_available() else "cpu"
    print("Ocean 2.0 training from RANDOM weights on",device,flush=True)
    tok=Tokenizer(models.BPE(unk_token="[UNK]"))
    tok.pre_tokenizer=pre_tokenizers.ByteLevel(add_prefix_space=False)
    tok.decoder=decoders.ByteLevel()
    tt=trainers.BpeTrainer(vocab_size=a.vocab,min_frequency=2,
        special_tokens=["[UNK]","[BOS]","[EOS]","[PAD]"])
    tok.train_from_iterator(documents(a.max_docs),trainer=tt,length=a.max_docs)
    print("Tokenizer trained:",tok.get_vocab_size(),flush=True)
    bos,eos=tok.token_to_id("[BOS]"),tok.token_to_id("[EOS]")
    token_ids=[]
    for i,doc in enumerate(documents(a.max_docs)):
        ids=tok.encode(doc).ids
        if len(ids)>8: token_ids.extend([bos]+ids+[eos])
        if (i+1)%1000==0: print("Tokenized",i+1,"docs; tokens",len(token_ids),flush=True)
    if len(token_ids)<a.block*20: raise RuntimeError("Too few tokens; dataset download failed.")
    arr=np.asarray(token_ids,dtype=np.int32)
    ds=Blocks(arr,a.block)
    loader=DataLoader(ds,batch_size=a.batch,shuffle=True,drop_last=True,num_workers=0)
    cfg=GPT2Config(vocab_size=tok.get_vocab_size(),n_positions=a.block,n_ctx=a.block,
        n_embd=512,n_layer=8,n_head=8,bos_token_id=bos,eos_token_id=eos,
        pad_token_id=tok.token_to_id("[PAD]"),use_cache=True)
    model=GPT2LMHeadModel(cfg).to(device)
    print("Parameters:",sum(p.numel() for p in model.parameters()),flush=True)
    opt=torch.optim.AdamW(model.parameters(),lr=3e-4,betas=(0.9,0.95),weight_decay=0.1)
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
            if step%25==0:
                print(f"step {step}/{a.steps} loss {total/25:.4f}",flush=True); total=0
            if step>=a.steps: break
    model.eval()
    # One portable artifact: fp16 weights + tokenizer + architecture metadata.
    state={k:v.detach().cpu().half().contiguous() for k,v in model.state_dict().items()}
    bundle={"format":"JellyAI-Ocean2","version":"2.0","from_scratch":True,
        "config":cfg.to_dict(),"tokenizer_json":tok.to_str(),
        "tokenizer_config":{"bos_token":"[BOS]","eos_token":"[EOS]","unk_token":"[UNK]","pad_token":"[PAD]"},
        "state_dict_fp16":state,"training":{"steps":a.steps,"documents":a.max_docs,
        "tokens":len(arr),"vocab_size":tok.get_vocab_size(),"seed":a.seed}}
    torch.save(bundle,out)
    print("DONE — single model file:",out,flush=True)
    print("Size MiB:",round(out.stat().st_size/1024/1024,2),flush=True)

if __name__=="__main__": main()
