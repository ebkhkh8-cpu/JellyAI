import argparse
import json
from pathlib import Path

from tokenizers import Tokenizer, models, trainers, pre_tokenizers, decoders, normalizers, AddedToken

SPECIAL = ["<|pad|>", "<|unk|>", "<|user|>", "<|assistant|>", "<|end|>"]


def train_tokenizer(texts, output, vocab_size=4096):
    if vocab_size < 300:
        raise ValueError("vocab_size must be at least 300 for the ByteLevel alphabet")

    # Train only on real dialogue text. Synthetic phrase scaffolding made the
    # vocabulary look full while teaching merges that do not occur naturally.
    tokenizer = Tokenizer(models.BPE(unk_token="<|unk|>"))
    tokenizer.normalizer = normalizers.NFKC()
    tokenizer.pre_tokenizer = pre_tokenizers.ByteLevel(add_prefix_space=False)
    tokenizer.decoder = decoders.ByteLevel()

    trainer = trainers.BpeTrainer(
        vocab_size=vocab_size,
        min_frequency=1,
        special_tokens=SPECIAL,
        initial_alphabet=pre_tokenizers.ByteLevel.alphabet(),
        show_progress=True,
    )
    tokenizer.train_from_iterator(texts, trainer=trainer, length=len(texts))

    # Small corpora may not contain enough distinct merges to reach the
    # requested size. Pad unused IDs rather than inventing synthetic training
    # sentences; the model and Android runtime still share an exact vocab size.
    current_size = tokenizer.get_vocab_size()
    if current_size < vocab_size:
        missing = vocab_size - current_size
        tokenizer.add_tokens([
            AddedToken(f"<|unused_{i:04d}|>", special=True)
            for i in range(missing)
        ])

    actual_size = tokenizer.get_vocab_size()
    if actual_size != vocab_size:
        raise RuntimeError(
            f"Expected vocabulary size {vocab_size}, got {actual_size}"
        )

    for token in SPECIAL:
        if tokenizer.token_to_id(token) is None:
            raise RuntimeError(f"Missing required special token: {token}")

    tokenizer.save(str(output))
    return tokenizer


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--dataset", default="dataset.jsonl")
    parser.add_argument("--output", default="tokenizer.json")
    parser.add_argument("--vocab-size", type=int, default=4096)
    args = parser.parse_args()

    dataset_path = Path(args.dataset)
    if not dataset_path.is_file():
        raise FileNotFoundError(f"Dataset not found: {dataset_path}")

    rows = [
        json.loads(line)
        for line in dataset_path.read_text(encoding="utf-8").splitlines()
        if line.strip()
    ]
    texts = [str(row.get("text", "")).strip() for row in rows]
    texts = [value for value in texts if value]
    if not texts:
        raise RuntimeError("Dataset has no non-empty text fields")

    tokenizer = train_tokenizer(texts, args.output, args.vocab_size)
    print(
        "BPE saved",
        tokenizer.get_vocab_size(),
        {token: tokenizer.token_to_id(token) for token in SPECIAL},
        flush=True,
    )


if __name__ == "__main__":
    main()
