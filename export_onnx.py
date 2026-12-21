import argparse,torch,onnxruntime as ort
from tokenizers import Tokenizer
from model_transformer import build_model
class Wrapper(torch.nn.Module):
 def __init__(self,m):super().__init__();self.model=m
 def forward(self,input_ids):return self.model(input_ids)
def main():
 p=argparse.ArgumentParser();p.add_argument("--checkpoint",default="checkpoint.pt");p.add_argument("--tokenizer",default="tokenizer.json");p.add_argument("--output",default="jelly_sea.onnx");a=p.parse_args()
 tok=Tokenizer.from_file(a.tokenizer);m=build_model();ck=torch.load(a.checkpoint,map_location="cpu",weights_only=False);m.load_state_dict(ck["model"]);m.eval()
 torch.onnx.export(Wrapper(m),torch.ones((1,12),dtype=torch.long),a.output,input_names=["input_ids"],output_names=["logits"],dynamic_axes={"input_ids":{0:"batch",1:"sequence"},"logits":{0:"batch",1:"sequence"}},opset_version=17,dynamo=False)
 sess=ort.InferenceSession(a.output,providers=["CPUExecutionProvider"])
 for n in (7,19):
  ids=torch.randint(0,tok.get_vocab_size(),(1,n),dtype=torch.long).numpy();out=sess.run(["logits"],{"input_ids":ids})[0]
  assert out.shape==(1,n,tok.get_vocab_size()),out.shape
 print("ONNX_VALIDATED",a.output,"vocab",tok.get_vocab_size(),flush=True)
if __name__=="__main__":main()
