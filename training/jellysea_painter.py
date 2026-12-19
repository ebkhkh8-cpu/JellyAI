"""JellySea autoregressive canvas painter and spatiotemporal world model.

Both models start from random weights. Images are built patch-by-patch in raster
order; clips are generated as one causal space-time sequence.
"""
import torch
from torch import nn

def caption_tokens(text, length=32, vocab=4096):
    words=(text or "").lower().split()[:length]
    ids=[1+(sum((i+1)*ord(ch) for i,ch in enumerate(w))%(vocab-1)) for w in words]
    return ids+[0]*(length-len(ids))

def patchify(images, patch):
    # images: [B,C,H,W] -> [B,N,C*patch*patch]
    b,c,h,w=images.shape
    if h%patch or w%patch: raise ValueError("Image dimensions must be divisible by patch size")
    return images.reshape(b,c,h//patch,patch,w//patch,patch).permute(0,2,4,1,3,5).reshape(b,-1,c*patch*patch)

def unpatchify(patches, patch, height, width, channels=3):
    b,n,_=patches.shape; gh,gw=height//patch,width//patch
    return patches.reshape(b,gh,gw,channels,patch,patch).permute(0,3,1,4,2,5).reshape(b,channels,height,width)

class JellySeaPainter(nn.Module):
    """Text-conditioned causal transformer that paints an image one patch at a time."""
    def __init__(self, image_size=64, patch_size=8, dim=192, layers=6, heads=6, vocab=4096):
        super().__init__()
        self.image_size=image_size; self.patch_size=patch_size
        self.grid=image_size//patch_size; self.seq_len=self.grid*self.grid
        self.patch_dim=3*patch_size*patch_size; self.dim=dim
        self.text=nn.Embedding(vocab,dim,padding_idx=0)
        self.text_proj=nn.Sequential(nn.Linear(dim,dim),nn.Tanh())
        self.patch_in=nn.Linear(self.patch_dim,dim)
        self.bos=nn.Parameter(torch.zeros(1,1,dim))
        self.pos=nn.Parameter(torch.randn(1,self.seq_len,dim)*0.02)
        layer=nn.TransformerEncoderLayer(dim,heads,dim*4,batch_first=True,norm_first=True,activation="gelu")
        self.blocks=nn.TransformerEncoder(layer,layers,enable_nested_tensor=False)
        self.norm=nn.LayerNorm(dim); self.patch_out=nn.Linear(dim,self.patch_dim)
    def condition(self,tokens):
        mask=(tokens!=0).float().unsqueeze(-1)
        pooled=(self.text(tokens)*mask).sum(1)/mask.sum(1).clamp_min(1)
        return self.text_proj(pooled).unsqueeze(1)
    def forward(self, target_patches, tokens):
        b,n,_=target_patches.shape
        prev=self.patch_in(target_patches[:,:-1])
        x=torch.cat([self.bos.expand(b,1,-1),prev],dim=1)
        x=x+self.pos[:,:n]+self.condition(tokens)
        mask=torch.triu(torch.ones(n,n,device=x.device,dtype=torch.bool),diagonal=1)
        return self.patch_out(self.norm(self.blocks(x,mask=mask)))
    @torch.no_grad()
    def paint(self,tokens,temperature=0.15):
        self.eval(); b=tokens.shape[0]; patches=[]
        for i in range(self.seq_len):
            if patches:
                prev=torch.stack(patches,dim=1)
                x=torch.cat([self.bos.expand(b,1,-1),self.patch_in(prev)],dim=1)
            else: x=self.bos.expand(b,1,-1)
            x=x+self.pos[:,:i+1]+self.condition(tokens)
            mask=torch.triu(torch.ones(i+1,i+1,device=x.device,dtype=torch.bool),diagonal=1)
            pred=self.patch_out(self.norm(self.blocks(x,mask=mask)[:,-1]))
            if temperature>0: pred=pred+torch.randn_like(pred)*temperature
            patches.append(pred.clamp(-1,1))
        return unpatchify(torch.stack(patches,dim=1),self.patch_size,self.image_size,self.image_size)

class JellySeaWorldModel(JellySeaPainter):
    """Causal space-time patch transformer: predicts each next video patch from all prior ones."""
    def __init__(self, frames=8, image_size=32, patch_size=8, dim=192, layers=6, heads=6, vocab=4096):
        super().__init__(image_size,patch_size,dim,layers,heads,vocab)
        self.frames=frames; self.spatial_tokens=self.seq_len
        self.seq_len=self.spatial_tokens*frames
        self.pos=nn.Parameter(torch.randn(1,self.seq_len,dim)*0.02)
    def forward(self,target_patches,tokens):
        return super().forward(target_patches,tokens)
    @torch.no_grad()
    def generate_clip(self,tokens,temperature=0.12):
        self.eval();b=tokens.shape[0];patches=[]
        for i in range(self.seq_len):
            if patches:
                prev=torch.stack(patches,dim=1)
                x=torch.cat([self.bos.expand(b,1,-1),self.patch_in(prev)],dim=1)
            else:x=self.bos.expand(b,1,-1)
            x=x+self.pos[:,:i+1]+self.condition(tokens)
            mask=torch.triu(torch.ones(i+1,i+1,device=x.device,dtype=torch.bool),diagonal=1)
            pred=self.patch_out(self.norm(self.blocks(x,mask=mask)[:,-1]))
            if temperature>0:pred=pred+torch.randn_like(pred)*temperature
            patches.append(pred.clamp(-1,1))
        seq=torch.stack(patches,dim=1)
        b=seq.size(0); p=self.patch_size; g=self.grid; c=3
        frames=seq.reshape(b,self.frames,g*g,c*p*p)
        frames=frames.reshape(b*self.frames,g*g,c*p*p)
        imgs=unpatchify(frames,p,self.image_size,self.image_size)
        return imgs.reshape(b,self.frames,c,self.image_size,self.image_size)
