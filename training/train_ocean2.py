#!/usr/bin/env python3
"""Train JellyAI Ocean 2.0 from random initialization. No pretrained weights."""
import os, json, math, random, argparse
from pathlib import Path
import numpy as np
import torch
from torch.utils.data import Dataset, DataLoader
from datasets import load_dataset
from tokenizers import Tokenizer, models, trainers, pre_tokenizers, decoders
from transformers import GPT2Config, GPT2LMHeadModel

def args():
    p=argparse.ArgumentParser()
    p.add_argument("--out",default="/content/drive/MyDrive/JellyAI/Ocean-2.0")
    p.add_argument("--max-docs",type=int,default=60000)
    p.add_argument("--vocab",type=int,default=16000)
    p.add_argument("--steps",type=int,default=12000)
    p.add_argument("--batch",type=int,default=8)
    p.add_argument("--block",type=int,default=256)
    p.add_argument("--save-every",type=int,default=1000)
    p.add_argument("--seed",type=int,default=42)
    return p.parse_args()

def stream_docs(max_docs):
    sources=[("wikimedia/wikipedia","20231101.ru"),("wikimedia/wikipedia","20231101.en")]
    seen=0
    for name,config in sources:
        try:
            ds=load_dataset(name,config,split="train",streaming=True)
            for row in ds:
                text=(row.get("text") or "").strip()
                if len(text)<120: continue
                yield text
                seen+=1
                if seen>=max_docs: return
        except Exception as e:
            print("Dataset source skipped:",config,str(e)[:250],flush=True)

def build_tokenizer(out,vocab,max_docs):
    tok_path=out/"tokenizer.json"
    if tok_path.exists():
        tok=Tokenizer.from_file(str(tok_path))
        print("Using saved Ocean tokenizer",flush=True); return tok
    tok=Tokenizer(models.BPE(unk_token="[UNK]"))
    tok.pre_tokenizer=pre_tokenizers.ByteLevel(add_prefix_space=False)
    tok.decoder=decoders.ByteLevel()
    trainer=trainers.BpeTrainer(vocab_size=vocab,min_frequency=2,
        special_tokens=["[UNK]","[BOS]","[EOS]","[PAD]"],show_progress=True)
    def iterator():
        for i,t in enumerate(stream_docs(max_docs)):
            yield t
            if (i+1)%5000==0: print("Tokenizer documents:",i+1,flush=True)
    tok.train_from_iterator(iterator(),trainer=trainer,length=max_docs)
    tok.save(str(tok_path))
    (out/"tokenizer_config.json").write_text(json.dumps({
        "model":"OceanBPE","vocab_size":tok.get_vocab_size(),
        "bos_token":"[BOS]","eos_token":"[EOS]","pad_token":"[PAD]"
    },ensure_ascii=False,indent=2))
    print("Tokenizer vocabulary:",tok.get_vocab_size(),flush=True)
    return tok

class StreamBlocks(Dataset):
    def __init__(self,ids,block): self.ids=ids; self.block=block
    def __len__(self): return max(0,(len(self.ids)-1)//self.block)
    def __getitem__(self,i):
        x=self.ids[i*self.block:(i+1)*self.block]
        y=self.ids[i*self.block+1:(i+1)*self.block+1]
        return torch.tensor(x,dtype=torch.long),torch.tensor(y,dtype=torch.long)

def collect_tokens(tok,out,max_docs):
    cache=out/"train_tokens.npy"
    if cache.exists():
        arr=np.load(cache,mmap_mode="r"); print("Cached tokens:",len(arr),flush=True); return arr
    bos=tok.token_to_id("[BOS]"); eos=tok.token_to_id("[EOS]")
    all_ids=[]
    for i,doc in enumerate(stream_docs(max_docs)):
        ids=tok.encode(doc).ids
        if len(ids)>8: all_ids.extend([bos]+ids+[eos])
        if (i+1)%1000==0: print("Tokenized docs:",i+1,"tokens:",len(all_ids),flush=True)
    arr=np.asarray(all_ids,dtype=np.uint16 if tok.get_vocab_size()<65536 else np.uint32)
    np.save(cache,arr)
    return np.load(cache,mmap_mode="r")

def main():
    a=args(); random.seed(a.seed); np.random.seed(a.seed); torch.manual_seed(a.seed)
    out=Path(a.out); out.mkdir(parents=True,exist_ok=True)
    device="cuda" if torch.cuda.is_available() else "cpu"
    print("Ocean 2.0 | from-scratch training | device:",device,flush=True)
    tok=build_tokenizer(out,a.vocab,a.max_docs)
    ids=collect_tokens(tok,out,a.max_docs)
    if len(ids)<a.block*20: raise RuntimeError("Not enough training tokens. Check dataset access.")
    ds=StreamBlocks(ids,a.block)
    loader=DataLoader(ds,batch_size=a.batch,shuffle=True,num_workers=0,drop_last=True)
    config=GPT2Config(vocab_size=tok.get_vocab_size(),n_positions=a.block,
        n_ctx=a.block,n_embd=512,n_layer=8,n_head=8,
        bos_token_id=tok.token_to_id("[BOS]"),eos_token_id=tok.token_to_id("[EOS]"),
        pad_token_id=tok.token_to_id("[PAD]"),use_cache=True)
    model=GPT2LMHeadModel(config).to(device)
    print("Randomly initialized parameters:",sum(p.numel() for p in model.parameters()),flush=True)
    opt=torch.optim.AdamW(model.parameters(),lr=3e-4,betas=(0.9,0.95),weight_decay=0.1)
    scaler=torch.amp.GradScaler("cuda",enabled=device=="cuda")
    model.train(); step=0; running=0.0
    while step<a.steps:
        for x,y in loader:
            x=x.to(device); y=y.to(device)
            opt.zero_grad(set_to_none=True)
            with torch.autocast(device_type="cuda",dtype=torch.float16,enabled=device=="cuda"):
                loss=model(input_ids=x,labels=y).loss
            scaler.scale(loss).backward()
            scaler.unscale_(opt); torch.nn.utils.clip_grad_norm_(model.parameters(),1.0)
            scaler.step(opt); scaler.update()
            step+=1; running+=float(loss.detach())
            if step%25==0: print(f"step {step}/{a.steps} loss {running/25:.4f}",flush=True); running=0
            if step%a.save_every==0 or step==a.steps:
                ck=out/f"checkpoint-{step}"; ck.mkdir(exist_ok=True)
                model.save_pretrained(ck,safe_serialization=True)
                tok.save(str(ck/"tokenizer.json"))
                with open(out/"training_state.json","w") as f:
                    json.dump({"step":step,"steps":a.steps,"parameters":sum(p.numel() for p in model.parameters()),
                               "vocab":tok.get_vocab_size(),"block":a.block,"from_scratch":True},f,indent=2)
                print("Saved checkpoint:",ck,flush=True)
            if step>=a.steps: break
    model.save_pretrained(out/"final",safe_serialization=True)
    tok.save(str(out/"final"/"tokenizer.json"))
    print("OCEAN 2.0 TRAINING FINISHED:",out/"final",flush=True)

if __name__=="__main__": main()
