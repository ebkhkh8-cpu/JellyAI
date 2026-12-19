"""Original decoder-only byte-level Transformer; randomly initialized."""
import torch
from torch import nn

class CausalAttention(nn.Module):
    def __init__(self, dim, heads, dropout):
        super().__init__()
        self.attn = nn.MultiheadAttention(dim, heads, dropout=dropout, batch_first=True)
        self.register_buffer("mask", torch.triu(torch.ones(2048, 2048, dtype=torch.bool), diagonal=1), persistent=False)
    def forward(self, x):
        n = x.size(1)
        return self.attn(x, x, x, attn_mask=self.mask[:n, :n], need_weights=False)[0]

class Block(nn.Module):
    def __init__(self, dim, heads, dropout):
        super().__init__()
        self.n1 = nn.LayerNorm(dim); self.attn = CausalAttention(dim, heads, dropout)
        self.n2 = nn.LayerNorm(dim)
        self.ff = nn.Sequential(nn.Linear(dim, 4*dim), nn.GELU(), nn.Linear(4*dim, dim), nn.Dropout(dropout))
    def forward(self, x):
        x = x + self.attn(self.n1(x))
        return x + self.ff(self.n2(x))

class JellySea(nn.Module):
    def __init__(self, dim=128, layers=4, heads=4, context=256, dropout=0.1):
        super().__init__()
        self.context = context
        self.token = nn.Embedding(256, dim); self.position = nn.Embedding(context, dim)
        self.blocks = nn.Sequential(*[Block(dim, heads, dropout) for _ in range(layers)])
        self.norm = nn.LayerNorm(dim); self.output = nn.Linear(dim, 256, bias=False)
        self.output.weight = self.token.weight
    def forward(self, ids, targets=None):
        n = ids.size(1)
        if n > self.context: raise ValueError("Sequence exceeds configured context")
        pos = torch.arange(n, device=ids.device)
        logits = self.output(self.norm(self.blocks(self.token(ids) + self.position(pos)[None,:,:])))
        loss = nn.functional.cross_entropy(logits.reshape(-1,256), targets.reshape(-1)) if targets is not None else None
        return logits, loss
