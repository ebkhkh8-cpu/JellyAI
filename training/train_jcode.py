#!/usr/bin/env python3
"""Train JellyCode from scratch. No pretrained weights are downloaded."""
import os, sys, time, json, argparse, random
from pathlib import Path

def log(msg):
    print(msg, flush=True)

def prepare_corpus(out_dir: Path, max_mb: int):
    corpus = out_dir / "jcode-corpus.txt"
    if corpus.exists() and corpus.stat().st_size > 1_000_000:
        log(f"Использую готовый корпус: {corpus.stat().st_size/1024/1024:.1f} MB")
        return corpus
    from datasets import load_dataset
    # Both original sources were unsuitable here: The Stack Smol is gated,
    # and codeparrot/github-code relies on a removed dataset loading script.
    # This mirror is published as Parquet and works with current datasets.
    candidates = ["macrocosm-os/code-parrot-github-code", "sci-datasets/sci-code"]
    ds = None
    last = None
    for name in candidates:
        try:
            log(f"Подключаю открытый датасет: {name}")
            ds = load_dataset(name, split="train", streaming=True)
            log(f"Датасет подключён: {name}")
            break
        except Exception as e:
            last = e
            log(f"Не удалось подключить {name}: {type(e).__name__}: {e}")
    if ds is None:
        raise RuntimeError(f"Не удалось открыть ни один датасет. Последняя ошибка: {last}")
    allowed = ("python", "java", "javascript", "typescript", "c++", "cpp", "c")
    written = 0
    count = 0
    with corpus.open("w", encoding="utf-8") as f:
        for row in ds:
            lang = str(row.get("lang", row.get("language", ""))).lower()
            if lang and not any(x in lang for x in allowed):
                continue
            code = row.get("content", row.get("code", row.get("text", "")))
            if not isinstance(code, str) or len(code.strip()) < 80:
                continue
            # Keep the requested languages when the dataset provides a path
            # instead of a language column.
            if not lang:
                path = str(row.get("path", "")).lower()
                ext = Path(path).suffix
                ext_to_lang = {
                    ".py": "python", ".java": "java", ".js": "javascript",
                    ".jsx": "javascript", ".ts": "typescript", ".tsx": "typescript",
                    ".cpp": "c++", ".cc": "c++", ".cxx": "c++",
                    ".hpp": "c++", ".h": "c", ".c": "c",
                }
                inferred = ext_to_lang.get(ext, "")
                if inferred and not any(x in inferred for x in allowed):
                    continue
                if path and not inferred:
                    continue
            # Avoid training on rows explicitly marked with restrictive or
            # unknown licenses; retain common permissive licenses only.
            license_name = str(row.get("license", "")).lower()
            if license_name and license_name not in {
                "mit", "isc", "apache-2.0", "bsd-2-clause", "bsd-3-clause",
                "cc0-1.0", "unlicense"
            }:
                continue
            if not license_name and "macrocosm-os" in name:
                continue
            if "-----begin " in code.lower() and "private key-----" in code.lower():
                continue
            code = code.replace("\x00", "")[:12000]
            f.write(code.replace("\r", "") + "\n\n")
            written += len(code.encode("utf-8"))
            count += 1
            if count % 500 == 0:
                log(f"Корпус: {count} примеров, {written/1024/1024:.1f}/{max_mb} MB")
            if written >= max_mb * 1024 * 1024:
                break
    if written < 1_000_000:
        raise RuntimeError(f"Слишком мало кода в датасете: {written} bytes")
    log(f"Корпус готов: {count} примеров, {written/1024/1024:.1f} MB")
    return corpus

def main():
    p = argparse.ArgumentParser()
    p.add_argument("--out", default="jcode-output")
    p.add_argument("--steps", type=int, default=5000)
    p.add_argument("--max-mb", type=int, default=120)
    p.add_argument("--save-every", type=int, default=100)
    p.add_argument("--seq-len", type=int, default=512,
                   help="Размер позиционных embeddings; не менять при продолжении checkpoint.")
    p.add_argument("--train-seq-len", type=int, default=256,
                   help="Длина обучающего фрагмента. Можно уменьшить без изменения checkpoint.")
    p.add_argument("--batch", type=int, default=1)
    p.add_argument("--grad-accum", type=int, default=16)
    args = p.parse_args()
    out = Path(args.out); out.mkdir(parents=True, exist_ok=True)
    import numpy as np
    import torch
    from tokenizers import ByteLevelBPETokenizer
    from transformers import GPT2Config, GPT2LMHeadModel, GPT2TokenizerFast
    if not torch.cuda.is_available():
        raise RuntimeError("GPU не обнаружен. В Colab выбери Среда выполнения → Сменить среду выполнения → T4 GPU.")
    log(f"GPU: {torch.cuda.get_device_name(0)}")
    corpus = prepare_corpus(out, args.max_mb)

    tok_dir = out / "tokenizer"; tok_dir.mkdir(exist_ok=True)
    if not (tok_dir / "tokenizer.json").exists():
        log("Обучаю собственный токенизатор с нуля…")
        bpe = ByteLevelBPETokenizer()
        bpe.train(files=[str(corpus)], vocab_size=50257, min_frequency=2,
                  special_tokens=["<|endoftext|>"])
        bpe.save_model(str(tok_dir))
        tokenizer = GPT2TokenizerFast(
            vocab_file=str(tok_dir/"vocab.json"), merges_file=str(tok_dir/"merges.txt"),
            bos_token="<|endoftext|>", eos_token="<|endoftext|>", unk_token="<|endoftext|>")
        tokenizer.save_pretrained(tok_dir)
    tokenizer = GPT2TokenizerFast.from_pretrained(tok_dir)
    tokenizer.model_max_length = args.seq_len
    ids_file = out / "tokens.bin"
    if not ids_file.exists() or ids_file.stat().st_size < 1_000_000:
        log("Токенизирую код…")
        # Use the raw Rust tokenizer backend directly. Stream batches to disk
        # so the full token corpus is never kept in Python RAM.
        # Re-open the exact BPE files produced by ByteLevelBPETokenizer.
        # This avoids a broken/incomplete fast-tokenizer wrapper returning no IDs.
        from tokenizers import ByteLevelBPETokenizer
        # tokenizers releases expose these as positional parameters
        # (vocab, merges), not vocab_file=/merges_file= keyword arguments.
        raw_tokenizer = ByteLevelBPETokenizer(
            str(tok_dir / "vocab.json"),
            str(tok_dir / "merges.txt")
        )
        total_tokens = 0
        buffer = []
        with ids_file.open("wb") as out_f, corpus.open(encoding="utf-8") as f:
            for i, line in enumerate(f, 1):
                if line.strip():
                    encoded = raw_tokenizer.encode(line)
                    if encoded.ids:
                        buffer.extend(encoded.ids)
                if len(buffer) >= 250_000:
                    arr = np.asarray(buffer, dtype=np.uint16)
                    arr.tofile(out_f)
                    total_tokens += len(arr)
                    buffer.clear()
                if i % 10000 == 0:
                    log(f"Строк обработано: {i:,} | токенов записано: {total_tokens:,}")
            if buffer:
                arr = np.asarray(buffer, dtype=np.uint16)
                arr.tofile(out_f)
                total_tokens += len(arr)
        if total_tokens == 0 or ids_file.stat().st_size == 0:
            raise RuntimeError(
                "Токенизатор BPE вернул 0 токенов. Проверь vocab.json, merges.txt и корпус."
            )
        log(f"Токены готовы: {total_tokens:,}")
    if not ids_file.exists() or ids_file.stat().st_size == 0:
        raise RuntimeError("Файл tokens.bin пустой — обучение остановлено до создания модели.")
    tokens = np.memmap(ids_file, dtype=np.uint16, mode="r")
    if args.train_seq_len < 32 or args.train_seq_len > args.seq_len:
        raise RuntimeError("--train-seq-len должен быть от 32 до --seq-len.")
    if len(tokens) < args.train_seq_len + 2:
        raise RuntimeError("В корпусе недостаточно токенов.")

    # Validate IDs before CUDA and make the embedding table large enough.
    token_min = int(tokens.min())
    token_max = int(tokens.max())
    tokenizer_vocab = int(len(tokenizer))
    log(f"Проверка словаря: tokenizer={tokenizer_vocab}, token IDs={token_min}..{token_max}")
    if token_min < 0:
        raise RuntimeError("В tokens.bin обнаружены отрицательные ID токенов.")
    model_vocab = max(tokenizer_vocab, token_max + 1)
    if model_vocab > 65536:
        raise RuntimeError(f"Словарь {model_vocab} превышает диапазон uint16.")
    if model_vocab != tokenizer_vocab:
        log(f"Размер словаря модели увеличен до {model_vocab}.")

    config = GPT2Config(vocab_size=model_vocab, n_positions=args.seq_len,
        n_ctx=args.seq_len, n_embd=768, n_layer=12, n_head=12,
        bos_token_id=tokenizer.bos_token_id, eos_token_id=tokenizer.eos_token_id,
        use_cache=False)
    model = GPT2LMHeadModel(config)
    model.gradient_checkpointing_enable()
    model.config.use_cache = False
    params = sum(x.numel() for x in model.parameters())
    log(f"JellyCode GPT-2 style создана с нуля: {params/1e6:.1f}M параметров")
    opt = torch.optim.AdamW(model.parameters(), lr=3e-4, betas=(0.9,0.95), weight_decay=0.1)
    scaler = torch.cuda.amp.GradScaler()
    start = 0
    ckpt = out / "checkpoint.pt"
    if ckpt.exists():
        log("Найден checkpoint — продолжаю обучение…")
        state = torch.load(ckpt, map_location="cpu")
        model.load_state_dict(state["model"])
        if "optimizer" in state: opt.load_state_dict(state["optimizer"])
        start = int(state.get("step", 0))
        del state
    model.cuda().train()
    opt.zero_grad(set_to_none=True)
    last = time.time()
    for step in range(start, args.steps):
        batch_x=[]; batch_y=[]
        for _ in range(args.batch):
            ix = random.randrange(0, len(tokens)-args.train_seq_len-1)
            sample = np.array(tokens[ix:ix+args.train_seq_len+1], dtype=np.int64)
            if sample.min() < 0 or sample.max() >= model_vocab:
                raise RuntimeError(
                    f"ID токена вне словаря: {sample.min()}..{sample.max()}, "
                    f"размер словаря {model_vocab}."
                )
            batch_x.append(sample[:-1]); batch_y.append(sample[1:])
        x=torch.tensor(np.stack(batch_x),device="cuda",dtype=torch.long)
        y=torch.tensor(np.stack(batch_y),device="cuda",dtype=torch.long)
        with torch.cuda.amp.autocast(dtype=torch.float16):
            loss=model(input_ids=x,labels=y).loss / args.grad_accum
        scaler.scale(loss).backward()
        if (step+1) % args.grad_accum == 0:
            scaler.unscale_(opt)
            torch.nn.utils.clip_grad_norm_(model.parameters(),1.0)
            scaler.step(opt); scaler.update(); opt.zero_grad(set_to_none=True)
        if (step+1) % 10 == 0:
            log(f"step {step+1}/{args.steps} | loss {loss.item()*args.grad_accum:.4f} | {time.time()-last:.1f}s/10")
            last=time.time()
        if (step+1) % args.save_every == 0:
            torch.save({"step":step+1,"model":model.state_dict(),"optimizer":opt.state_dict()},ckpt)
            model.save_pretrained(out/"JellyCode-117M", safe_serialization=True)
            tokenizer.save_pretrained(out/"JellyCode-117M")
            log(f"Checkpoint сохранён: шаг {step+1}")
    torch.save({"step":args.steps,"model":model.state_dict(),"optimizer":opt.state_dict()},ckpt)
    model.config.use_cache=True
    model.save_pretrained(out/"JellyCode-117M", safe_serialization=True)
    tokenizer.save_pretrained(out/"JellyCode-117M")
    with (out/"TRAINING_INFO.txt").open("w") as f:
        f.write(f"JellyCode GPT-2 style\\nParameters: {params}\\nSteps: {args.steps}\\nDataset: open source code\\nTrained from random initialization; not GPT-2 weights.\\n")
    log("JELLYCODE TRAINING FINISHED")
    log(f"Модель: {out/'JellyCode-117M'}")

if __name__ == "__main__":
    main()
