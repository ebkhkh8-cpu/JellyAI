import argparse
from pathlib import Path

import torch

from model_transformer import JellySeaTransformer, build_model, parameter_count


OLD_CONFIG = dict(vocab_size=4096, d_model=384, n_layers=10, n_heads=8, d_ff=1536, context_length=512)


def copy_overlap(destination, source):
    """Copy the common leading region; keep newly added dimensions initialized."""
    if destination.ndim != source.ndim:
        raise ValueError(f"Rank mismatch: {destination.shape} vs {source.shape}")
    slices = tuple(slice(0, min(a, b)) for a, b in zip(destination.shape, source.shape))
    destination[slices].copy_(source[slices])


def transfer_qkv(destination, source, width_old=384, width_new=448):
    # Q, K and V are separate contiguous sections. Copy each section independently.
    for part in range(3):
        dst = destination[part * width_new:(part + 1) * width_new]
        src = source[part * width_old:(part + 1) * width_old]
        if destination.ndim == 2:
            dst[:width_old, :width_old].copy_(src)
        else:
            dst[:width_old].copy_(src)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--source", required=True)
    parser.add_argument("--output", default="checkpoint.pt")
    args = parser.parse_args()

    source_path = Path(args.source)
    if not source_path.is_file():
        raise FileNotFoundError(source_path)

    checkpoint = torch.load(source_path, map_location="cpu", weights_only=False)
    old_state = checkpoint["model"]
    old_model = JellySeaTransformer(**OLD_CONFIG)
    old_model.load_state_dict(old_state, strict=True)
    old_count = parameter_count(old_model)
    if old_count != 19_514_880:
        raise RuntimeError(f"Unexpected source checkpoint size: {old_count:,}")

    new_model = build_model()
    new_state = new_model.state_dict()

    with torch.no_grad():
        for key, destination in new_state.items():
            source_key = key
            is_new_layer = False
            if key.startswith("blocks.10.") or key.startswith("blocks.11."):
                source_key = key.replace(key.split(".")[1], "9", 1)
                is_new_layer = True
            if source_key not in old_state:
                continue
            source = old_state[source_key]

            if ".attn.qkv.weight" in key or ".attn.qkv.bias" in key:
                transfer_qkv(destination, source)
            else:
                copy_overlap(destination, source)

            # The two added transformer blocks start from the final learned block.
            # A tiny perturbation prevents them from being exact duplicates.
            if is_new_layer and destination.is_floating_point() and destination.ndim >= 1:
                if "weight" in key and "ln" not in key:
                    destination.add_(torch.randn_like(destination) * 0.0005)

        new_model.load_state_dict(new_state, strict=True)
        new_model.eval()
        with torch.no_grad():
            test_logits = new_model(torch.tensor([[1, 2, 3, 4]], dtype=torch.long))
        if not torch.isfinite(test_logits).all():
            raise RuntimeError("Expanded checkpoint produced non-finite logits")

    migrated = {
        "model": new_model.state_dict(),
        "epoch": 0,
        "global_step": 0,
        "parameters": parameter_count(new_model),
        "vocab_size": new_model.vocab_size,
        "context_length": new_model.context_length,
        "migration": {
            "method": "overlap_transfer_widen_and_extend",
            "source_parameters": old_count,
            "source_epoch": int(checkpoint.get("epoch", 0)),
            "source_global_step": int(checkpoint.get("global_step", 0)),
            "source_checkpoint": str(source_path.name),
            "new_architecture": {"d_model": 448, "n_layers": 12, "n_heads": 8, "d_ff": 1696, "context_length": 512},
        },
    }
    torch.save(migrated, args.output)
    print(f"MIGRATION_OK source={old_count:,} target={parameter_count(new_model):,}", flush=True)
    print("Optimizer state reset intentionally because parameter shapes changed.", flush=True)


if __name__ == "__main__":
    main()
