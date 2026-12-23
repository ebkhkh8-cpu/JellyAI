import torch
from torch import nn
class CausalSelfAttention(nn.Module):
 def __init__(self,d_model=384,n_heads=8,context_length=512):
  super().__init__();assert d_model%n_heads==0
  self.n_heads=n_heads;self.head_dim=d_model//n_heads
  self.qkv=nn.Linear(d_model,3*d_model);self.proj=nn.Linear(d_model,d_model)
  self.register_buffer("causal_mask",torch.triu(torch.ones(context_length,context_length,dtype=torch.bool),diagonal=1),persistent=False)
 def forward(self,x):
  b,n,c=x.shape;qkv=self.qkv(x).view(b,n,3,self.n_heads,self.head_dim).permute(2,0,3,1,4)
  q,k,v=qkv[0],qkv[1],qkv[2];scores=(q@k.transpose(-2,-1))*(self.head_dim**-0.5)
  scores=scores.masked_fill(self.causal_mask[:n,:n],torch.finfo(scores.dtype).min)
  return self.proj((torch.softmax(scores,dim=-1)@v).transpose(1,2).contiguous().view(b,n,c))
class Block(nn.Module):
 def __init__(self,d=384,h=8,ff=1536,ctx=512):
  super().__init__();self.ln1=nn.LayerNorm(d);self.attn=CausalSelfAttention(d,h,ctx);self.ln2=nn.LayerNorm(d)
  self.mlp=nn.Sequential(nn.Linear(d,ff),nn.GELU(),nn.Linear(ff,d))
  self.residual_dropout=nn.Dropout(0.1)
 def forward(self,x):
  x=x+self.residual_dropout(self.attn(self.ln1(x)))
  return x+self.residual_dropout(self.mlp(self.ln2(x)))
class JellySeaTransformer(nn.Module):
 def __init__(self,vocab_size=4096,d_model=384,n_layers=10,n_heads=8,d_ff=1536,context_length=512):
  super().__init__();self.token_embedding=nn.Embedding(vocab_size,d_model);self.position_embedding=nn.Embedding(context_length,d_model)
  self.blocks=nn.ModuleList([Block(d_model,n_heads,d_ff,context_length) for _ in range(n_layers)])
  self.final_norm=nn.LayerNorm(d_model);self.lm_head=nn.Linear(d_model,vocab_size,bias=False);self.lm_head.weight=self.token_embedding.weight
  self.context_length=context_length;self.vocab_size=vocab_size
 def forward(self,input_ids):
  n=input_ids.shape[1];pos=torch.arange(n,device=input_ids.device).unsqueeze(0)
  x=self.token_embedding(input_ids)+self.position_embedding(pos)
  for block in self.blocks:x=block(x)
  return self.lm_head(self.final_norm(x))
def parameter_count(model):return sum(p.numel() for p in model.parameters())
def build_model():
 m=JellySeaTransformer();n=parameter_count(m);print(f"Exact parameters: {n:,}",flush=True)
 assert n==19_514_880,f"Expected 19,514,880, got {n}"
 return m
if __name__=="__main__":build_model()
