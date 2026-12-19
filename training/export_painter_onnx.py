"""Export a trained JellySea Painter checkpoint to ONNX."""
import argparse
from pathlib import Path
import torch
from jellysea_painter import JellySeaPainter

def main():
    p=argparse.ArgumentParser()
    p.add_argument("--checkpoint",default="training/output/jellysea-painter.pt")
    p.add_argument("--out",default="training/output/jellysea-painter.onnx")
    a=p.parse_args()
    ck=torch.load(a.checkpoint,map_location="cpu",weights_only=False)
    model=JellySeaPainter(**ck["config"])
    model.load_state_dict(ck["state_dict"])
    model.eval()
    dummy_patches=torch.zeros(1,4,model.patch_dim,dtype=torch.float32)
    dummy_tokens=torch.zeros(1,32,dtype=torch.long)
    out=Path(a.out);out.parent.mkdir(parents=True,exist_ok=True)
    torch.onnx.export(model,(dummy_patches,dummy_tokens),str(out),
        input_names=["target_patches","tokens"],output_names=["predicted_patches"],
        dynamic_axes={"target_patches":{1:"sequence_length"},"predicted_patches":{1:"sequence_length"}},
        opset_version=17,do_constant_folding=True,dynamo=False)
    import onnx
    onnx.checker.check_model(onnx.load(str(out)))
    print(f"Exported {out} ({out.stat().st_size/1024/1024:.1f} MiB)")
if __name__=="__main__":main()
