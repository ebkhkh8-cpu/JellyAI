import unittest
import torch
from jellysea_painter import JellySeaPainter,JellySeaWorldModel,patchify,unpatchify,caption_tokens

class PainterTests(unittest.TestCase):
 def test_patch_roundtrip(self):
  x=torch.randn(2,3,32,32);self.assertTrue(torch.allclose(x,unpatchify(patchify(x,8),8,32,32),atol=1e-6))
 def test_image_autoregressive_shape(self):
  m=JellySeaPainter(image_size=16,patch_size=8,dim=32,layers=1,heads=4)
  tokens=torch.tensor([caption_tokens("red fox")]);patches=torch.randn(1,4,192)
  self.assertEqual(m(patches,tokens).shape,patches.shape)
  self.assertEqual(m.paint(tokens,0).shape,(1,3,16,16))
 def test_video_causal_shape(self):
  m=JellySeaWorldModel(frames=2,image_size=16,patch_size=8,dim=32,layers=1,heads=4)
  tokens=torch.tensor([caption_tokens("car driving")])
  self.assertEqual(m.generate_clip(tokens,0).shape,(1,2,3,16,16))
if __name__=="__main__":unittest.main()
