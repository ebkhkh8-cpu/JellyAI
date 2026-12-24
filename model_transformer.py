import torch
from torch import nn


class CausalSelfAttention(nn.Module):
    def __init__(self, d_model=448, n_heads=8, context_length=512):
        super().__init__()
        assert d_model % n_heads == 0
        self.n_heads = n_heads
        self.head_dim = d_model // n_heads
        self.qkv = nn.Linear(d_model, 3 * d_model)
        self.proj = nn.Linear(d_model, d_model)
        self.register_buffer(
            "causal_mask",
            torch.triu(torch.ones(context_length, context_length, dtype=torch.bool), diagonal=1),
            persistent=False,
        )

    def forward(self, x):
        batch, seq, channels = x.shape
        qkv = self.qkv(x).view(batch, seq, 3, self.n_heads, self.head_dim).permute(2, 0, 3, 1, 4)
        q, k, v = qkv[0], qkv[1], qkv[2]
        scores = (q @ k.transpose(-2, -1)) * (self.head_dim ** -0.5)
        scores = scores.masked_fill(self.causal_mask[:seq, :seq], torch.finfo(scores.dtype).min)
        attended = torch.softmax(scores, dim=-1) @ v
        return self.proj(attended.transpose(1, 2).contiguous().view(batch, seq, channels))


class Block(nn.Module):
    def __init__(self, d=448, h=8, ff=1696, ctx=512):
        super().__init__()
        self.ln1 = nn.LayerNorm(d)
        self.attn = CausalSelfAttention(d, h, ctx)
        self.ln2 = nn.LayerNorm(d)
        self.mlp = nn.Sequential(nn.Linear(d, ff), nn.GELU(), nn.Linear(ff, d))
        self.residual_dropout = nn.Dropout(0.1)

    def forward(self, x):
        x = x + self.residual_dropout(self.attn(self.ln1(x)))
        return x + self.residual_dropout(self.mlp(self.ln2(x)))


class JellySeaTransformer(nn.Module):
    def __init__(self, vocab_size=4096, d_model=448, n_layers=12, n_heads=8, d_ff=1696, context_length=512):
        super().__init__()
        self.token_embedding = nn.Embedding(vocab_size, d_model)
        self.position_embedding = nn.Embedding(context_length, d_model)
        self.blocks = nn.ModuleList([Block(d_model, n_heads, d_ff, context_length) for _ in range(n_layers)])
        self.final_norm = nn.LayerNorm(d_model)
        self.lm_head = nn.Linear(d_model, vocab_size, bias=False)
        self.lm_head.weight = self.token_embedding.weight
        self.context_length = context_length
        self.vocab_size = vocab_size

    def forward(self, input_ids):
        seq = input_ids.shape[1]
        positions = torch.arange(seq, device=input_ids.device).unsqueeze(0)
        x = self.token_embedding(input_ids) + self.position_embedding(positions)
        for block in self.blocks:
            x = block(x)
        return self.lm_head(self.final_norm(x))


def parameter_count(model):
    return sum(parameter.numel() for parameter in model.parameters())


def build_model():
    model = JellySeaTransformer()
    count = parameter_count(model)
    print(f"Exact parameters: {count:,}", flush=True)
    assert count == 30_003_200, f"Expected 30,003,200, got {count}"
    return model


if __name__ == "__main__":
    build_model()
