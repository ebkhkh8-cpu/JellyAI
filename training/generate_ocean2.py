#!/usr/bin/env python3
"""Run the locally trained JellyAI Ocean 2.0 checkpoint; no remote model/API."""
import argparse, torch
from pathlib import Path
from tokenizers import Tokenizer
from transformers import GPT2LMHeadModel, PreTrainedTokenizerFast

p=argparse.ArgumentParser()
p.add_argument("--model",default="/content/drive/MyDrive/JellyAI/Ocean-2.0/final")
p.add_argument("--prompt",default="Привет! Расскажи, что такое нейронная сеть.")
p.add_argument("--max-new-tokens",type=int,default=160)
a=p.parse_args()
root=Path(a.model)
tok=Tokenizer.from_file(str(root/"tokenizer.json"))
tokenizer=PreTrainedTokenizerFast(tokenizer_object=tok,bos_token="[BOS]",eos_token="[EOS]",unk_token="[UNK]",pad_token="[PAD]")
device="cuda" if torch.cuda.is_available() else "cpu"
model=GPT2LMHeadModel.from_pretrained(root).to(device).eval()
inputs=tokenizer(a.prompt,return_tensors="pt").to(device)
with torch.no_grad():
    out=model.generate(**inputs,max_new_tokens=a.max_new_tokens,do_sample=True,
        temperature=0.85,top_p=0.92,repetition_penalty=1.12,
        eos_token_id=tokenizer.eos_token_id,pad_token_id=tokenizer.pad_token_id)
print(tokenizer.decode(out[0],skip_special_tokens=True))
