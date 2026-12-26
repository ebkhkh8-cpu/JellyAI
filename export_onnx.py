import argparse,torch,onnxruntime as ort,numpy as np
from tokenizers import Tokenizer
from model_transformer import build_model
class Wrapper(torch.nn.Module):
 def __init__(self,m):super().__init__();self.model=m
 def forward(self,input_ids):return self.model(input_ids)
def main():
 p=argparse.ArgumentParser();p.add_argument("--checkpoint",default="checkpoint.pt");p.add_argument("--tokenizer",default="tokenizer.json");p.add_argument("--output",default="jelly_sea.onnx");a=p.parse_args()
 tok=Tokenizer.from_file(a.tokenizer);m=build_model();ck=torch.load(a.checkpoint,map_location="cpu",weights_only=False);m.load_state_dict(ck["model"]);m.eval()
 if tok.get_vocab_size()!=m.vocab_size: raise RuntimeError(f"Tokenizer/model vocabulary mismatch: {tok.get_vocab_size()} != {m.vocab_size}")
 expected={"<|pad|>":0,"<|unk|>":1,"<|user|>":2,"<|assistant|>":3,"<|end|>":4}
 for token,expected_id in expected.items():
  actual=tok.token_to_id(token)
  if actual!=expected_id: raise RuntimeError(f"Special token {token} has id {actual}, expected {expected_id}")
 torch.onnx.export(Wrapper(m),torch.ones((1,12),dtype=torch.long),a.output,input_names=["input_ids"],output_names=["logits"],dynamic_axes={"input_ids":{0:"batch",1:"sequence"},"logits":{0:"batch",1:"sequence"}},opset_version=17,dynamo=False)
 sess=ort.InferenceSession(a.output,providers=["CPUExecutionProvider"])
 prompts=["<|user|> Привет! <|end|>\\n<|assistant|>","<|user|> Почему небо голубое? <|end|>\\n<|assistant|>","<|user|> Объясни, что такое нейронная сеть. <|end|>\\n<|assistant|>"]
 for prompt in prompts:
  ids=tok.encode(prompt).ids[-m.context_length:]
  arr=torch.tensor([ids],dtype=torch.long).numpy()
  out=sess.run(["logits"],{"input_ids":arr})[0]
  assert out.shape==(1,len(ids),tok.get_vocab_size()),out.shape
  if not np.isfinite(out).all(): raise RuntimeError("ONNX returned NaN or infinite logits")
  print("ONNX prompt smoke test:",prompt[:72],"->",out.shape,flush=True)
 print("ONNX_VALIDATED",a.output,"vocab",tok.get_vocab_size(),"context",m.context_length,flush=True)
if __name__=="__main__":main()
