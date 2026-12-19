"""Curiosity-driven offline training round for JellySea.

Collects public Wikipedia text, creates transparent study-question examples,
and trains the from-scratch byte Transformer locally in the Colab runtime.
No teacher API or pretrained model is used.
"""
import argparse, asyncio, json, random, re
from pathlib import Path
import torch
from collect_wikipedia import main as collect_pages
from jellysea_model import JellySea

def build_corpus(data_dir: Path, out_file: Path):
    pages = sorted(data_dir.glob("*.txt"))
    chunks, qa_count = [], 0
    for path in pages:
        body = re.sub(r"\\s+", " ", path.read_text(encoding="utf-8", errors="ignore")).strip()
        if len(body) < 250:
            continue
        title = path.stem.replace("_", " ")
        chunks.append(f"\\n\\nТЕМА: {title}\\n{body}")
        # Study prompts are grounded in the collected source text. They are
        # not claims that a separate AI teacher answered or verified them.
        sentences = [s.strip() for s in re.split(r"(?<=[.!?])\\s+", body) if len(s.strip()) >= 45]
        for sentence in sentences[:12]:
            chunks.append(f"\\nВопрос для изучения: Что говорится о теме «{title}»?\\nМатериал для ответа: {sentence}")
            qa_count += 1
    if not chunks:
        raise SystemExit("No usable pages. Check the Wikipedia collection step.")
    out_file.parent.mkdir(parents=True, exist_ok=True)
    out_file.write_text("\\n".join(chunks), encoding="utf-8")
    return len(pages), qa_count, out_file.stat().st_size

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--pages",type=int,default=120)
    p.add_argument("--steps",type=int,default=1200)
    p.add_argument("--batch",type=int,default=8)
    p.add_argument("--context",type=int,default=256)
    p.add_argument("--dim",type=int,default=128)
    p.add_argument("--layers",type=int,default=4)
    p.add_argument("--heads",type=int,default=4)
    p.add_argument("--lr",type=float,default=2e-4)
    p.add_argument("--data",default="training/data")
    p.add_argument("--out",default="training/output")
    p.add_argument("--resume",action="store_true")
    p.add_argument("--seed",type=int,default=42)
    a=p.parse_args()
    if a.pages < 1 or a.steps < 1: raise SystemExit("--pages and --steps must be positive")
    random.seed(a.seed); torch.manual_seed(a.seed)
    data_dir=Path(a.data)
    asyncio.run(collect_pages(a.pages, 3, data_dir))
    corpus=Path(a.out)/"curiosity_corpus.txt"
    pages, qa_count, size=build_corpus(data_dir, corpus)
    raw=corpus.read_bytes()
    if len(raw) < a.context + 2: raise SystemExit("Collected corpus is too small for this context length.")
    data=torch.tensor(list(raw),dtype=torch.long)
    device="cuda" if torch.cuda.is_available() else "cpu"
    model=JellySea(a.dim,a.layers,a.heads,a.context).to(device)
    out=Path(a.out); out.mkdir(parents=True,exist_ok=True)
    checkpoint=out/"jellysea.pt"
    if a.resume and checkpoint.exists():
        saved=torch.load(checkpoint,map_location=device,weights_only=False)
        old=saved.get("config",{})
        expected=(a.dim,a.layers,a.heads,a.context)
        actual=(old.get("dim"),old.get("layers"),old.get("heads"),old.get("context"))
        if actual != expected:
            raise SystemExit(f"Checkpoint config {actual} does not match requested {expected}; use same settings or start without --resume.")
        model.load_state_dict(saved["model"])
        print("Resuming existing JellySea weights.",flush=True)
    opt=torch.optim.AdamW(model.parameters(),lr=a.lr)
    model.train()
    for step in range(1,a.steps+1):
        starts=torch.randint(0,len(data)-a.context-1,(a.batch,))
        x=torch.stack([data[i:i+a.context] for i in starts]).to(device)
        y=torch.stack([data[i+1:i+a.context+1] for i in starts]).to(device)
        _,loss=model(x,y)
        opt.zero_grad(set_to_none=True); loss.backward()
        torch.nn.utils.clip_grad_norm_(model.parameters(),1.0); opt.step()
        if step%100==0 or step==1:
            print(f"step={step}/{a.steps} loss={loss.item():.4f}",flush=True)
    cfg={"dim":a.dim,"layers":a.layers,"heads":a.heads,"context":a.context,
         "steps_this_round":a.steps,"vocab":"raw_utf8_bytes","training_mode":"curiosity_round"}
    torch.save({"model":model.state_dict(),"config":cfg},checkpoint)
    info={"architecture":"JellySea byte Transformer","trained_from_scratch":not (a.resume and checkpoint.exists()),
          "pages_collected":pages,"study_prompt_examples":qa_count,"corpus_bytes":size,
          "steps_this_round":a.steps,"device":device,
          "note":"Question prompts are generated from public source text; no external AI teacher is used."}
    (out/"model-info.json").write_text(json.dumps(info,ensure_ascii=False,indent=2),encoding="utf-8")
    print("Saved weights:",checkpoint,flush=True)
    print("Round complete. Copy/download jellysea.pt to the app only after Android inference support is added.",flush=True)

if __name__=="__main__": main()
