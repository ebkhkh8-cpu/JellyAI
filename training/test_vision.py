import unittest
import torch
from jellysea_vision import JellySeaImage, JellySeaVideo, diffusion_loss, tokenize_caption

class VisionSmokeTest(unittest.TestCase):
    def test_caption_tokens(self):
        self.assertEqual(len(tokenize_caption("a dog on the beach")),32)
    def test_image_forward_and_loss(self):
        model=JellySeaImage(dim=32,channels=32)
        x=torch.randn(2,3,64,64);t=torch.randint(0,100,(2,));tokens=torch.zeros(2,32,dtype=torch.long)
        y=model(x,t,tokens)
        self.assertEqual(y.shape,x.shape)
        self.assertTrue(torch.isfinite(diffusion_loss(model,x,tokens)).item())
    def test_video_forward_and_loss(self):
        model=JellySeaVideo(dim=32,channels=16)
        x=torch.randn(1,4,3,16,16);t=torch.randint(0,100,(1,));tokens=torch.zeros(1,32,dtype=torch.long)
        y=model(x,t,tokens)
        self.assertEqual(y.shape,x.shape)
        self.assertTrue(torch.isfinite(diffusion_loss(model,x,tokens)).item())

if __name__=="__main__":unittest.main()
