#!/usr/bin/env python3
"""Experimental JellyAI Sea Transformer + real BPE tokenizer training."""
import argparse, json, os, random, re
from pathlib import Path
import torch
from torch import nn
from tokenizers import Tokenizer, models, trainers, pre_tokenizers, decoders, normalizers

SPECIAL = ["<|pad|>", "<|unk|>", "<|user|>", "<|assistant|>", "<|end|>"]

def read_dialogues(path):
    raw = Path(path).read_text(encoding="utf-8")
    pairs = re.findall(r"Пользователь:\s*(.*?)\nАссистент:\s*(.*?)(?=\nПользователь:|\Z)", raw, re.S)
    cleaned = []
    for q, a in pairs:
        q, a = " ".join(q.split()).strip(), a.strip()
        if q and a:
            cleaned.append((q, a))
    rows = []
    for i, (q, a) in enumerate(cleaned):
        history = cleaned[max(0, i-3):i]
        turns = []
        for old_q, old_a in history:
            turns.append(f"<|user|> {old_q} <|end|>")
            turns.append(f"<|assistant|> {old_a} <|end|>")
        turns.append(f"<|user|> {q} <|end|>")
        turns.append(f"<|assistant|> {a} <|end|>")
        rows.append("\\n".join(turns))
    if not rows:
        raise RuntimeError("No dialogue pairs found in training corpus")
    return rows

def train_tokenizer(rows, path, vocab_size):
    tok = Tokenizer(models.BPE(unk_token="<|unk|>"))
    tok.normalizer = normalizers.NFKC()
    tok.pre_tokenizer = pre_tokenizers.ByteLevel(add_prefix_space=False)
    tok.decoder = decoders.ByteLevel()
    trainer = trainers.BpeTrainer(vocab_size=vocab_size, min_frequency=2,
                                  special_tokens=SPECIAL, initial_alphabet=pre_tokenizers.ByteLevel.alphabet())
    tok.train_from_iterator(rows, trainer=trainer)
    tok.save(str(path))
    return tok

class CausalBlock(nn.Module):
    def __init__(self, width, heads, ff):
        super().__init__()
        self.n1 = nn.LayerNorm(width)
        self.attn = nn.MultiheadAttention(width, heads, batch_first=True)
        self.n2 = nn.LayerNorm(width)
        self.ff = nn.Sequential(nn.Linear(width, ff), nn.GELU(), nn.Linear(ff, width))
    def forward(self, x):
        n = x.size(1)
        mask = torch.triu(torch.ones(n, n, device=x.device, dtype=torch.bool), diagonal=1)
        h = self.n1(x)
        a, _ = self.attn(h, h, h, attn_mask=mask, need_weights=False)
        x = x + a
        return x + self.ff(self.n2(x))

class SeaTransformer(nn.Module):
    def __init__(self, vocab, width=384, layers=6, heads=6, ff=1024, max_seq=256):
        super().__init__()
        self.token = nn.Embedding(vocab, width)
        self.position = nn.Embedding(max_seq, width)
        self.blocks = nn.ModuleList([CausalBlock(width, heads, ff) for _ in range(layers)])
        self.norm = nn.LayerNorm(width)
        self.lm_head = nn.Linear(width, vocab, bias=False)
        self.lm_head.weight = self.token.weight
        self.max_seq = max_seq
    def forward(self, input_ids):
        n = input_ids.size(1)
        pos = torch.arange(n, device=input_ids.device).unsqueeze(0)
        x = self.token(input_ids) + self.position(pos)
        for block in self.blocks:
            x = block(x)
        return self.lm_head(self.norm(x))

def main():
    p = argparse.ArgumentParser()
    p.add_argument("--corpus", default="training/sea_corpus.txt")
    p.add_argument("--out", default="training/output/sea_transformer")
    p.add_argument("--steps", type=int, default=300)
    p.add_argument("--vocab", type=int, default=4096)
    p.add_argument("--seed", type=int, default=1337)
    args = p.parse_args()
    random.seed(args.seed); torch.manual_seed(args.seed)
    torch.set_num_threads(max(1, min(4, os.cpu_count() or 1)))
    out = Path(args.out); out.mkdir(parents=True, exist_ok=True)
    rows = read_dialogues(args.corpus)
    tokenizer = train_tokenizer(rows, out / "tokenizer.json", args.vocab)
    encoded = []
    for row in rows:
        ids = tokenizer.encode(row).ids
        if len(ids) >= 3: encoded.append(ids)
    if not encoded: raise RuntimeError("Tokenizer produced no training sequences")
    vocab = tokenizer.get_vocab_size()
    model = SeaTransformer(vocab)
    params = sum(x.numel() for x in model.parameters())
    print(f"Architecture=decoder-only Transformer; BPE vocab={vocab}; parameters={params:,}; dialogues={len(rows)}", flush=True)
    opt = torch.optim.AdamW(model.parameters(), lr=2e-4, weight_decay=0.01)
    model.train()
    batch, seq = 4, 256
    for step in range(args.steps):
        samples = [random.choice(encoded) for _ in range(batch)]
        x = torch.full((batch, seq), tokenizer.token_to_id("<|pad|>"), dtype=torch.long)
        y = torch.full((batch, seq), -100, dtype=torch.long)
        for i, ids in enumerate(samples):
            ids = ids[:seq+1]
            if len(ids) < 2: continue
            n = min(seq, len(ids)-1)
            x[i, :n] = torch.tensor(ids[:n])
            y[i, :n] = torch.tensor(ids[1:n+1])
        logits = model(x)
        loss = nn.functional.cross_entropy(logits.reshape(-1, vocab), y.reshape(-1), ignore_index=-100)
        opt.zero_grad(set_to_none=True); loss.backward()
        nn.utils.clip_grad_norm_(model.parameters(), 1.0); opt.step()
        if (step+1) % 25 == 0 or step == 0:
            print(f"step {step+1}/{args.steps} loss={loss.item():.4f}", flush=True)
    model.eval()
    torch.save({"format":"jellyai-sea-transformer-bpe-v1","parameters":params,
                "vocab_size":vocab,"max_seq":256,"state_dict":model.state_dict()}, out/"sea_transformer.pt")
    meta={"format":"jellyai-sea-transformer-bpe-v1","parameters":params,"vocab_size":vocab,
          "max_seq":256,"layers":6,"width":384,"heads":6,"ff":1024,"special_tokens":SPECIAL}
    (out/"config.json").write_text(json.dumps(meta,ensure_ascii=False,indent=2),encoding="utf-8")
    class Export(nn.Module):
        def __init__(self, base): super().__init__(); self.base=base
        def forward(self, input_ids): return self.base(input_ids)
    dummy=torch.ones((1,16),dtype=torch.long)
    torch.onnx.export(Export(model),dummy,str(out/"sea_transformer.onnx"),
        input_names=["input_ids"],output_names=["logits"],dynamic_axes={"input_ids":{1:"sequence"},"logits":{1:"sequence"}},
        opset_version=17,dynamo=False)
    print("TRANSFORMER_TRAINING_COMPLETE", flush=True)

if __name__ == "__main__": main()
