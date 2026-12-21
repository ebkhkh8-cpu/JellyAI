import argparse,json,math,random
from pathlib import Path
import torch
from torch.nn.utils import clip_grad_norm_
from tokenizers import Tokenizer
from model_transformer import build_model,parameter_count
def encode_rows(path,tok):
 rows=[]
 for line in Path(path).read_text(encoding="utf-8").splitlines():
  if not line.strip():continue
  obj=json.loads(line);ids=tok.encode(obj["text"]).ids
  if len(ids)<3:continue
  mask=[False]*len(ids);aid=tok.token_to_id("<|assistant|>");eid=tok.token_to_id("<|end|>");inside=False
  for i,t in enumerate(ids):
   if t==aid:inside=True;continue
   if inside:mask[i]=True
   if inside and t==eid:inside=False
  rows.append((ids,mask))
 return rows
def make_batch(rows,batch,ctx,pad,device):
 x=torch.full((batch,ctx),pad,dtype=torch.long);y=torch.full((batch,ctx),-100,dtype=torch.long)
 for b in range(batch):
  ids,mask=random.choice(rows);valid=[i for i in range(max(1,len(ids)-ctx),len(ids)-1) if any(mask[i+1:min(len(ids),i+ctx+1)+1])];start=random.choice(valid) if valid else 0;chunk=ids[start:start+ctx+1];cm=mask[start:start+ctx+1];n=min(ctx,len(chunk)-1)
  if n<1:continue
  x[b,:n]=torch.tensor(chunk[:n])
  for j in range(n):
   if cm[j+1]:y[b,j]=chunk[j+1]
 return x.to(device),y.to(device)
@torch.no_grad()
def generate(model,tok,history,device,max_new=80):
 model.eval();prompt="\n".join(f"<|{m['role']}|> {m['content']} <|end|>" for m in history)+"\n<|assistant|>";ids=tok.encode(prompt).ids[-256:];end=tok.token_to_id("<|end|>")
 for _ in range(max_new):
  logits=model(torch.tensor([ids[-256:]],device=device))[0,-1];nxt=int(torch.argmax(logits).item());ids.append(nxt)
  if nxt==end:break
 return tok.decode(ids).rsplit("<|assistant|>",1)[-1].split("<|end|>",1)[0].strip()
def main():
 p=argparse.ArgumentParser();p.add_argument("--dataset",default="dataset.jsonl");p.add_argument("--tokenizer",default="tokenizer.json");p.add_argument("--epochs",type=int,default=1);p.add_argument("--batch-size",type=int,default=4);p.add_argument("--resume",default="");p.add_argument("--checkpoint",default="checkpoint.pt");a=p.parse_args()
 random.seed(2026);torch.manual_seed(2026);torch.set_num_threads(max(1,min(4,torch.get_num_threads())))
 device=torch.device("cuda" if torch.cuda.is_available() else "cpu");print("Device:",device,flush=True)
 tok=Tokenizer.from_file(a.tokenizer);rows=encode_rows(a.dataset,tok);print("Sequences:",len(rows),flush=True)
 model=build_model().to(device);opt=torch.optim.AdamW(model.parameters(),lr=2e-4,weight_decay=.01)
 total=max(1,a.epochs*math.ceil(len(rows)/a.batch_size));sched=torch.optim.lr_scheduler.CosineAnnealingLR(opt,T_max=total)
 scaler=torch.amp.GradScaler("cuda",enabled=device.type=="cuda");start=0
 if a.resume and Path(a.resume).exists():
  ck=torch.load(a.resume,map_location=device,weights_only=False);model.load_state_dict(ck["model"]);opt.load_state_dict(ck["optimizer"])
  if "scheduler" in ck:sched.load_state_dict(ck["scheduler"])
  start=int(ck.get("epoch",0));sched.T_max=max(sched.T_max,sched.last_epoch+total);print("Resumed epoch",start,flush=True)
 for epoch in range(start,start+a.epochs):
  model.train();steps=max(1,math.ceil(len(rows)/a.batch_size))
  for step in range(steps):
   x,y=make_batch(rows,a.batch_size,256,tok.token_to_id("<|pad|>"),device);opt.zero_grad(set_to_none=True)
   with torch.autocast(device_type=device.type,dtype=torch.float16,enabled=device.type=="cuda"):
    logits=model(x);loss=torch.nn.functional.cross_entropy(logits.reshape(-1,4096),y.reshape(-1),ignore_index=-100)
   scaler.scale(loss).backward();scaler.unscale_(opt);clip_grad_norm_(model.parameters(),1.0);scaler.step(opt);scaler.update();sched.step()
   if (step+1)%10==0 or step+1==steps:print(f"epoch {epoch+1} step {step+1}/{steps} loss={loss.item():.4f}",flush=True)
  torch.save({"model":model.state_dict(),"optimizer":opt.state_dict(),"scheduler":sched.state_dict(),"epoch":epoch+1,"parameters":parameter_count(model)},a.checkpoint)
  print("Checkpoint saved",a.checkpoint,flush=True)
 history=[{"role":"user","content":"Привет"},{"role":"assistant","content":"Привет! Чем могу помочь?"},{"role":"user","content":"Я делаю приложение"},{"role":"assistant","content":"Здорово! Что уже готово?"},{"role":"user","content":"Пока только чат. Что дальше?"}]
 print("DIALOGUE_TEST_OUTPUT:",generate(model,tok,history,device),flush=True)
if __name__=="__main__":main()
