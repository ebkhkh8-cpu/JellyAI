#!/usr/bin/env python3
"""Train JellyAI Sea byte-GRU on isolated user/assistant examples."""
import argparse, json, math, os, random, re
from pathlib import Path
import torch
from torch import nn

class SeaGRU(nn.Module):
    def __init__(self, hidden):
        super().__init__()
        self.embedding = nn.Embedding(256, 256)
        self.gru = nn.GRU(256, hidden, batch_first=True)
        self.head = nn.Linear(hidden, 256)
    def forward(self, x):
        y, _ = self.gru(self.embedding(x))
        return self.head(y)

def count_params(model):
    return sum(p.numel() for p in model.parameters())

def hidden_for_budget(target):
    h = max(32, int((-1024 + math.sqrt(1024**2 + 12*(target-65792))) / 6))
    candidates = range(max(16,h-3),h+5)
    return min(candidates, key=lambda x: abs((65792+1030*x+3*x*x)-target))

def expand_from_checkpoint(model, old_state):
    new = model.state_dict()
    old_h = old_state["gru.weight_hh_l0"].shape[1] if "gru.weight_hh_l0" in old_state else 0
    new_h = model.gru.hidden_size
    if not old_h:
        return
    copy_h = min(old_h, new_h)
    for key in ("embedding.weight", "head.bias"):
        if key in old_state:
            new[key].copy_(old_state[key])
    if "head.weight" in old_state:
        new["head.weight"][:, :copy_h].copy_(old_state["head.weight"][:, :copy_h])
    for gate in range(3):
        old_rows = slice(gate * old_h, gate * old_h + copy_h)
        new_rows = slice(gate * new_h, gate * new_h + copy_h)
        new["gru.weight_ih_l0"][new_rows, :].copy_(old_state["gru.weight_ih_l0"][old_rows, :])
        new["gru.weight_hh_l0"][new_rows, :copy_h].copy_(old_state["gru.weight_hh_l0"][old_rows, :copy_h])
        new["gru.bias_ih_l0"][new_rows].copy_(old_state["gru.bias_ih_l0"][old_rows])
        new["gru.bias_hh_l0"][new_rows].copy_(old_state["gru.bias_hh_l0"][old_rows])
    model.load_state_dict(new)

def load_dialogues(path, max_prompt=384, max_answer=280):
    raw = Path(path).read_text(encoding="utf-8")
    pairs = re.findall(r"Пользователь:\s*(.*?)\nАссистент:\s*(.*?)(?=\nПользователь:|\Z)", raw, re.S)
    cleaned = [(" ".join(q.split()).strip(), a.strip()) for q, a in pairs]
    cleaned = [(q, a) for q, a in cleaned if q and a]
    examples = []
    for index, (question, answer) in enumerate(cleaned):
        code_mode = bool(re.search(r"(код|программ|скрипт|функци|класс|html|python|java|javascript|kotlin|sql)", question.lower()))
        mode = "Режим: программирование\n" if code_mode else ""
        prefix = (mode + "Пользователь: " + question + "\nАссистент:").encode("utf-8")[-max_prompt:]
        answer_bytes = answer.encode("utf-8")[:max_answer] + b"\n<|end|>"
        examples.append((prefix, answer_bytes))
        if index:
            previous_q, previous_a = cleaned[index - 1]
            history = "Пользователь: " + previous_q + "\nАссистент: " + previous_a + "\n"
            contextual = (history + mode + "Пользователь: " + question + "\nАссистент:").encode("utf-8")[-max_prompt:]
            examples.append((contextual, answer_bytes))
    if not examples:
        raise RuntimeError("No user/assistant dialogue pairs were parsed from corpus")
    return examples

def main():
    ap=argparse.ArgumentParser()
    ap.add_argument("--target-params",type=int,required=True)
    ap.add_argument("--steps",type=int,default=300)
    ap.add_argument("--seed",type=int,default=1337)
    ap.add_argument("--corpus",default="training/sea_corpus.txt")
    ap.add_argument("--output",default="training/output/sea_model_latest.pt")
    ap.add_argument("--resume",default="training/output/sea_model_latest.pt")
    args=ap.parse_args()
    random.seed(args.seed); torch.manual_seed(args.seed)
    torch.set_num_threads(max(1,min(4,os.cpu_count() or 1)))
    examples=load_dialogues(args.corpus)
    hidden=hidden_for_budget(args.target_params)
    model=SeaGRU(hidden)
    actual=count_params(model)
    print(f"Target budget: {args.target_params:,}; actual parameters: {actual:,}; hidden={hidden}",flush=True)
    print(f"Parsed isolated dialogue pairs: {len(examples)}",flush=True)
    if actual>args.target_params*1.01:
        raise RuntimeError("Model exceeds requested parameter budget")
    resume=Path(args.resume)
    if resume.exists():
        previous=torch.load(resume,map_location="cpu",weights_only=False)
        previous_params=int(previous.get("parameters",0)) if isinstance(previous,dict) else 0
        if previous_params and previous_params <= args.target_params:
            old_state=previous.get("model",previous)
            expand_from_checkpoint(model,old_state)
            print("Expanded previous checkpoint:",previous_params,flush=True)
        else:
            print("Ignoring stale checkpoint; initializing Sea from scratch.",flush=True)

    optimizer=torch.optim.AdamW(model.parameters(),lr=0.00035,weight_decay=0.01)
    model.train()
    max_len=512
    batch=8
    for step in range(args.steps):
        chosen=[random.choice(examples) for _ in range(batch)]
        x=torch.zeros((batch,max_len-1),dtype=torch.long)
        y=torch.zeros((batch,max_len-1),dtype=torch.long)
        mask=torch.zeros((batch,max_len-1),dtype=torch.bool)
        for row,(prefix,answer) in enumerate(chosen):
            sequence=prefix+answer
            sequence=sequence[:max_len]
            if len(sequence)<2: continue
            n=len(sequence)-1
            x[row,:n]=torch.tensor(list(sequence[:-1]),dtype=torch.long)
            y[row,:n]=torch.tensor(list(sequence[1:]),dtype=torch.long)
            first=max(0,len(prefix)-1)
            mask[row,first:n]=True
        optimizer.zero_grad(set_to_none=True)
        logits=model(x)
        losses=nn.functional.cross_entropy(logits.reshape(-1,256),y.reshape(-1),reduction="none").view(batch,-1)
        loss=(losses*mask.float()).sum()/mask.sum().clamp_min(1)
        loss.backward()
        torch.nn.utils.clip_grad_norm_(model.parameters(),1.0)
        optimizer.step()
        if (step+1)%25==0 or step==0:
            print(f"step {step+1}/{args.steps} response_loss={loss.item():.4f}",flush=True)

    model.eval()
    out=Path(args.output); out.parent.mkdir(parents=True,exist_ok=True)
    bundle={"format":"jellyai-sea-byte-gru-v2","parameters":actual,"hidden_size":hidden,
            "vocab_size":256,"context_length":384,"model":model.state_dict(),
            "training_steps":args.steps,"dialogue_examples":len(examples),"seed":args.seed,
            "note":"Experimental byte-level GRU trained with loss masked to assistant responses. Not a ChatGPT-scale model."}
    torch.save(bundle,out)
    meta={k:v for k,v in bundle.items() if k!="model"}
    Path(str(out)+".json").write_text(json.dumps(meta,ensure_ascii=False,indent=2),encoding="utf-8")
    print("Saved:",out,"size:",out.stat().st_size,"bytes",flush=True)
    onnx_path=out.with_suffix(".onnx")
    class SeaStep(nn.Module):
        def __init__(self,base):
            super().__init__()
            self.embedding=base.embedding
            self.gru=base.gru
            self.head=base.head
        def forward(self,token,hidden_state):
            embedded=self.embedding(token)
            output,next_hidden=self.gru(embedded,hidden_state)
            return self.head(output[:,-1,:]),next_hidden
    step_model=SeaStep(model).eval()
    example_token=torch.randint(0,256,(1,1),dtype=torch.long)
    example_hidden=torch.zeros(1,1,hidden,dtype=torch.float32)
    torch.onnx.export(step_model,(example_token,example_hidden),str(onnx_path),
        input_names=["token","hidden"],output_names=["logits","hidden_out"],
        opset_version=17,dynamo=False)
    print("Recurrent ONNX exported:",onnx_path,"size:",onnx_path.stat().st_size,"bytes",flush=True)
    print("TRAINING_COMPLETE",flush=True)

if __name__=="__main__":
    main()
