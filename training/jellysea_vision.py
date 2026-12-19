"""Small original text-conditioned diffusion prototypes. Random initialization only.

These models are research baselines, not photorealistic pretrained generators.
"""
import torch
from torch import nn
import torch.nn.functional as F

VOCAB = 4096

def tokenize_caption(text, length=32):
    words = (text or "").lower().split()[:length]
    ids = [1 + (sum((i + 1) * ord(ch) for i, ch in enumerate(w)) % (VOCAB - 1)) for w in words]
    return ids + [0] * (length - len(ids))

class CaptionEncoder(nn.Module):
    def __init__(self, dim=128):
        super().__init__()
        self.embedding = nn.Embedding(VOCAB, dim, padding_idx=0)
        self.proj = nn.Sequential(nn.Linear(dim, dim), nn.SiLU(), nn.Linear(dim, dim))
    def forward(self, tokens):
        mask = (tokens != 0).float().unsqueeze(-1)
        pooled = (self.embedding(tokens) * mask).sum(1) / mask.sum(1).clamp_min(1)
        return self.proj(pooled)

class TimeEmbedding(nn.Module):
    def __init__(self, dim):
        super().__init__()
        self.net = nn.Sequential(nn.Linear(dim, dim * 4), nn.SiLU(), nn.Linear(dim * 4, dim))
        self.dim = dim
    def forward(self, t):
        half = self.dim // 2
        scale = torch.exp(torch.arange(half, device=t.device) * (-9.21 / max(half - 1, 1)))
        phase = t.float().unsqueeze(1) * scale.unsqueeze(0)
        emb = torch.cat([phase.sin(), phase.cos()], dim=1)
        if emb.size(1) < self.dim:
            emb = F.pad(emb, (0, self.dim - emb.size(1)))
        return self.net(emb)

class ResBlock(nn.Module):
    def __init__(self, channels, cond):
        super().__init__()
        self.norm1 = nn.GroupNorm(8, channels)
        self.conv1 = nn.Conv2d(channels, channels, 3, padding=1)
        self.norm2 = nn.GroupNorm(8, channels)
        self.conv2 = nn.Conv2d(channels, channels, 3, padding=1)
        self.condition = nn.Linear(cond, channels * 2)
    def forward(self, x, cond):
        scale, shift = self.condition(cond).chunk(2, dim=1)
        h = self.conv1(F.silu(self.norm1(x)))
        h = self.norm2(h) * (1 + scale[:, :, None, None]) + shift[:, :, None, None]
        return x + self.conv2(F.silu(h)) * 0.2

class JellySeaImage(nn.Module):
    """64px conditional noise predictor trained from random weights."""
    def __init__(self, dim=128, channels=96):
        super().__init__()
        self.caption = CaptionEncoder(dim)
        self.time = TimeEmbedding(dim)
        self.input = nn.Conv2d(3, channels, 3, padding=1)
        self.down = nn.Conv2d(channels, channels * 2, 4, stride=2, padding=1)
        self.mid1 = ResBlock(channels * 2, dim)
        self.mid2 = ResBlock(channels * 2, dim)
        self.up = nn.ConvTranspose2d(channels * 2, channels, 4, stride=2, padding=1)
        self.out = nn.Sequential(nn.GroupNorm(8, channels), nn.SiLU(), nn.Conv2d(channels, 3, 3, padding=1))
    def forward(self, noisy, timesteps, tokens):
        cond = self.caption(tokens) + self.time(timesteps)
        x = self.input(noisy)
        h = self.down(F.silu(x))
        h = self.mid1(h, cond)
        h = self.mid2(h, cond)
        return self.out(self.up(F.silu(h)) + x)

class JellySeaVideo(nn.Module):
    """Tiny temporal denoiser for clips shaped [batch, frames, 3, height, width]."""
    def __init__(self, dim=128, channels=48):
        super().__init__()
        self.caption = CaptionEncoder(dim)
        self.time = TimeEmbedding(dim)
        self.in_conv = nn.Conv3d(3, channels, 3, padding=1)
        self.cond = nn.Linear(dim, channels * 2)
        self.body = nn.Sequential(
            nn.GroupNorm(8, channels), nn.SiLU(),
            nn.Conv3d(channels, channels, 3, padding=1),
            nn.GroupNorm(8, channels), nn.SiLU(),
            nn.Conv3d(channels, channels, 3, padding=1),
        )
        self.out = nn.Conv3d(channels, 3, 3, padding=1)
    def forward(self, noisy, timesteps, tokens):
        # Input is [B,T,C,H,W]; Conv3d expects [B,C,T,H,W].
        x = noisy.permute(0, 2, 1, 3, 4)
        cond = self.caption(tokens) + self.time(timesteps)
        h = self.in_conv(x)
        scale, shift = self.cond(cond).chunk(2, dim=1)
        h = h * (1 + scale[:, :, None, None, None]) + shift[:, :, None, None, None]
        h = h + self.body(h) * 0.2
        return self.out(F.silu(h)).permute(0, 2, 1, 3, 4)

def diffusion_loss(model, clean, tokens, steps=100):
    batch = clean.size(0)
    t = torch.randint(0, steps, (batch,), device=clean.device)
    alpha = torch.cos((t.float() / steps + 0.008) / 1.008 * torch.pi / 2).square()
    shape = (batch,) + (1,) * (clean.ndim - 1)
    noise = torch.randn_like(clean)
    noisy = alpha.sqrt().view(shape) * clean + (1 - alpha).sqrt().view(shape) * noise
    prediction = model(noisy, t, tokens)
    return F.mse_loss(prediction, noise)
