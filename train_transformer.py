import argparse
import copy
import json
import math
import random
from pathlib import Path

import torch
from tokenizers import Tokenizer
from torch.nn.utils import clip_grad_norm_

from model_transformer import build_model, parameter_count


def encode_rows(path, tokenizer):
    rows = []
    assistant_id = tokenizer.token_to_id("<|assistant|>")
    end_id = tokenizer.token_to_id("<|end|>")
    if assistant_id is None or end_id is None:
        raise RuntimeError("Tokenizer is missing ChatML special tokens")

    for line_no, line in enumerate(Path(path).read_text(encoding="utf-8").splitlines(), 1):
        if not line.strip():
            continue
        obj = json.loads(line)
        ids = tokenizer.encode(obj["text"]).ids
        if len(ids) < 3:
            continue
        mask = [False] * len(ids)
        inside = False
        for i, token_id in enumerate(ids):
            if token_id == assistant_id:
                inside = True
                continue
            if inside:
                mask[i] = True
            if inside and token_id == end_id:
                inside = False
        if any(mask):
            rows.append((ids, mask))

    if not rows:
        raise RuntimeError("Dataset contains no assistant targets; check ChatML formatting")
    print(f"Usable dialogue sequences: {len(rows)}", flush=True)
    return rows


def make_batch(rows, batch_size, context, pad_id, device):
    x = torch.full((batch_size, context), pad_id, dtype=torch.long)
    y = torch.full((batch_size, context), -100, dtype=torch.long)
    for b in range(batch_size):
        chosen = None
        for _ in range(32):
            ids, mask = random.choice(rows)
            max_start = max(0, len(ids) - context - 1)
            candidates = [
                start for start in range(max_start + 1)
                if any(mask[start + 1:min(len(ids), start + context + 1)])
            ]
            if candidates:
                start = random.choice(candidates)
                chosen = (ids, mask, start)
                break
        if chosen is None:
            raise RuntimeError("Could not sample a training window containing assistant tokens")
        ids, mask, start = chosen
        chunk = ids[start:start + context + 1]
        chunk_mask = mask[start:start + context + 1]
        count = min(context, len(chunk) - 1)
        x[b, :count] = torch.tensor(chunk[:count], dtype=torch.long)
        for j in range(count):
            if chunk_mask[j + 1]:
                y[b, j] = chunk[j + 1]

    if not torch.any(y != -100):
        raise RuntimeError("Batch has no assistant labels; refusing to train on an empty loss")
    return x.to(device), y.to(device)


@torch.no_grad()
def evaluate(model, rows, batch_size, tokenizer, device, batches):
    if not rows:
        raise RuntimeError("Validation split is empty")
    model.eval()
    state = random.getstate()
    random.seed(20261226)
    losses = []
    try:
        for _ in range(max(1, batches)):
            inputs, labels = make_batch(
                rows, min(batch_size, max(1, len(rows))), model.context_length,
                tokenizer.token_to_id("<|pad|>"), device
            )
            logits = model(inputs)
            loss = torch.nn.functional.cross_entropy(
                logits.reshape(-1, tokenizer.get_vocab_size()),
                labels.reshape(-1),
                ignore_index=-100
            )
            if not torch.isfinite(loss):
                raise RuntimeError("Validation produced a non-finite loss")
            losses.append(float(loss.item()))
    finally:
        random.setstate(state)
        model.train()
    return sum(losses) / len(losses)


@torch.no_grad()
def generate(model, tokenizer, history, device, max_new=80):
    model.eval()
    prompt = "\n".join(
        f"<|{message['role']}|> {message['content']} <|end|>"
        for message in history
    ) + "\n<|assistant|>"
    ids = tokenizer.encode(prompt).ids[-model.context_length:]
    end_id = tokenizer.token_to_id("<|end|>")
    for _ in range(max_new):
        input_ids = torch.tensor([ids[-model.context_length:]], device=device)
        logits = model(input_ids)[0, -1]
        next_id = int(torch.argmax(logits).item())
        ids.append(next_id)
        if next_id == end_id:
            break
    return tokenizer.decode(ids).rsplit("<|assistant|>", 1)[-1].split("<|end|>", 1)[0].strip()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--dataset", default="dataset.jsonl")
    parser.add_argument("--tokenizer", default="tokenizer.json")
    parser.add_argument("--epochs", type=int, default=1)
    parser.add_argument("--batch-size", type=int, default=4)
    parser.add_argument("--resume", default="")
    parser.add_argument("--checkpoint", default="checkpoint.pt")
    parser.add_argument("--best-checkpoint", default="best_model.pt")
    parser.add_argument("--report", default="training_report.json")
    parser.add_argument("--validation-fraction", type=float, default=0.08)
    parser.add_argument("--max-steps", type=int, default=0,
                        help="Optional cap for smoke tests; 0 means no cap")
    args = parser.parse_args()

    if args.epochs < 1 or args.batch_size < 1:
        raise ValueError("epochs and batch-size must be positive")
    if not 0.05 <= args.validation_fraction <= 0.30:
        raise ValueError("validation-fraction must be between 0.05 and 0.30")

    random.seed(2026)
    torch.manual_seed(2026)
    torch.set_num_threads(max(1, min(4, torch.get_num_threads())))
    device = torch.device("cuda" if torch.cuda.is_available() else "cpu")
    print("Device:", device, flush=True)

    tokenizer = Tokenizer.from_file(args.tokenizer)
    rows = encode_rows(args.dataset, tokenizer)
    if len(rows) < 20:
        raise RuntimeError(f"Only {len(rows)} usable dialogues; at least 20 are required for a meaningful validation split")
    random.shuffle(rows)
    validation_count = max(1, min(len(rows) - 1, int(len(rows) * args.validation_fraction)))
    validation_rows = rows[:validation_count]
    train_rows = rows[validation_count:]
    print(f"Train dialogues: {len(train_rows)} | validation dialogues: {len(validation_rows)}", flush=True)
    model = build_model().to(device)
    optimizer = torch.optim.AdamW(model.parameters(), lr=2e-4, weight_decay=0.01)

    steps_per_epoch = max(1, math.ceil(len(train_rows) / args.batch_size))
    planned_steps = steps_per_epoch * args.epochs
    if args.max_steps:
        planned_steps = min(planned_steps, args.max_steps)
    scheduler = torch.optim.lr_scheduler.CosineAnnealingLR(optimizer, T_max=max(1, planned_steps))
    scaler = torch.amp.GradScaler("cuda", enabled=device.type == "cuda")
    start_epoch = 0
    best_val_loss = float("inf")
    best_checkpoint_path = Path(args.best_checkpoint)
    metric_history = []

    if args.resume:
        checkpoint_path = Path(args.resume)
        if not checkpoint_path.is_file():
            raise FileNotFoundError(f"Resume checkpoint not found: {checkpoint_path}")
        checkpoint = torch.load(checkpoint_path, map_location=device, weights_only=False)
        model.load_state_dict(checkpoint["model"])
        if "optimizer" in checkpoint:
            optimizer.load_state_dict(checkpoint["optimizer"])
        if "scheduler" in checkpoint:
            scheduler.load_state_dict(checkpoint["scheduler"])
        start_epoch = int(checkpoint.get("epoch", 0))
        best_val_loss = float(checkpoint.get("best_val_loss", float("inf")))
        if best_checkpoint_path.is_file():
            previous_best = torch.load(best_checkpoint_path, map_location="cpu", weights_only=False)
            best_val_loss = min(best_val_loss, float(previous_best.get("validation_loss", float("inf"))))
        scheduler.T_max = max(scheduler.T_max, scheduler.last_epoch + planned_steps)
        print(f"Resumed from epoch {start_epoch}", flush=True)

    global_step = 0
    stop = False
    for epoch in range(start_epoch, start_epoch + args.epochs):
        model.train()
        epoch_loss_total = 0.0
        epoch_steps = 0
        for step in range(steps_per_epoch):
            if args.max_steps and global_step >= args.max_steps:
                stop = True
                break
            inputs, labels = make_batch(
                train_rows, args.batch_size, model.context_length,
                tokenizer.token_to_id("<|pad|>"), device
            )
            optimizer.zero_grad(set_to_none=True)
            with torch.autocast(
                device_type=device.type,
                dtype=torch.float16,
                enabled=device.type == "cuda"
            ):
                logits = model(inputs)
                loss = torch.nn.functional.cross_entropy(
                    logits.reshape(-1, tokenizer.get_vocab_size()),
                    labels.reshape(-1),
                    ignore_index=-100
                )
            if not torch.isfinite(loss):
                raise RuntimeError(f"Non-finite training loss at step {global_step + 1}")
            scaler.scale(loss).backward()
            scaler.unscale_(optimizer)
            clip_grad_norm_(model.parameters(), 1.0)
            scaler.step(optimizer)
            scaler.update()
            scheduler.step()
            global_step += 1
            epoch_steps += 1
            epoch_loss_total += float(loss.item())
            if global_step % 10 == 0 or step + 1 == steps_per_epoch:
                print(
                    f"epoch {epoch + 1} step {step + 1}/{steps_per_epoch} "
                    f"global_step={global_step} loss={loss.item():.4f}",
                    flush=True
                )

        validation_loss = evaluate(
            model, validation_rows, args.batch_size, tokenizer, device,
            max(2, min(16, math.ceil(len(validation_rows) / args.batch_size)))
        )
        mean_train_loss = epoch_loss_total / max(1, epoch_steps)
        metric_history.append({
            "epoch": epoch + 1,
            "train_loss": mean_train_loss,
            "validation_loss": validation_loss,
            "validation_perplexity": math.exp(min(validation_loss, 20.0))
        })
        print(
            f"epoch {epoch + 1}: train_loss={mean_train_loss:.4f} "
            f"validation_loss={validation_loss:.4f} "
            f"validation_perplexity={math.exp(min(validation_loss, 20.0)):.2f}",
            flush=True
        )
        if validation_loss < best_val_loss:
            best_val_loss = validation_loss
            torch.save({
                "model": copy.deepcopy(model.state_dict()),
                "parameters": parameter_count(model),
                "vocab_size": tokenizer.get_vocab_size(),
                "context_length": model.context_length,
                "epoch": epoch + 1,
                "validation_loss": best_val_loss
            }, best_checkpoint_path)
            print("New best validation checkpoint:", best_checkpoint_path, flush=True)

        torch.save({
            "model": model.state_dict(),
            "optimizer": optimizer.state_dict(),
            "scheduler": scheduler.state_dict(),
            "epoch": epoch + 1,
            "global_step": global_step,
            "parameters": parameter_count(model),
            "vocab_size": tokenizer.get_vocab_size(),
            "context_length": model.context_length,
            "best_val_loss": best_val_loss,
        }, args.checkpoint)
        print("Checkpoint saved:", args.checkpoint, flush=True)
        if stop:
            break

    if best_checkpoint_path.is_file():
        best = torch.load(best_checkpoint_path, map_location=device, weights_only=False)
        model.load_state_dict(best["model"])
        print(f"Loaded best checkpoint from epoch {best.get('epoch')} with validation loss {best.get('validation_loss'):.4f}", flush=True)

    report = {
        "parameters": parameter_count(model),
        "vocab_size": tokenizer.get_vocab_size(),
        "context_length": model.context_length,
        "train_dialogues": len(train_rows),
        "validation_dialogues": len(validation_rows),
        "best_validation_loss": best_val_loss,
        "best_validation_perplexity": math.exp(min(best_val_loss, 20.0)),
        "epochs_requested": args.epochs,
        "metrics": metric_history
    }
    Path(args.report).write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print("Training report saved:", args.report, flush=True)

    history = [
        {"role": "user", "content": "Привет"},
        {"role": "assistant", "content": "Привет! Чем могу помочь?"},
        {"role": "user", "content": "Я делаю приложение"},
        {"role": "assistant", "content": "Здорово! Что уже готово?"},
        {"role": "user", "content": "Пока только чат. Что дальше?"},
    ]
    print("DIALOGUE_TEST_OUTPUT:", generate(model, tokenizer, history, device), flush=True)


if __name__ == "__main__":
    main()
