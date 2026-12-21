import json
import random
import tempfile
import unittest
from pathlib import Path

import torch
from tokenizers import Tokenizer

from model_transformer import build_model, parameter_count
from train_transformer import encode_rows, make_batch


class TransformerPipelineTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        torch.set_num_threads(2)
        cls.tokenizer = Tokenizer.from_file("tokenizer.json")
        cls.rows = encode_rows("dataset.jsonl", cls.tokenizer)

    def test_exact_parameter_budget(self):
        model = build_model()
        self.assertEqual(parameter_count(model), 10_502_496)

    def test_batch_contains_assistant_targets(self):
        random.seed(7)
        x, y = make_batch(
            self.rows, 3, 256,
            self.tokenizer.token_to_id("<|pad|>"),
            torch.device("cpu"),
        )
        self.assertEqual(tuple(x.shape), (3, 256))
        self.assertEqual(tuple(y.shape), (3, 256))
        self.assertTrue(torch.any(y != -100).item())

    def test_attention_is_causal(self):
        torch.manual_seed(4)
        model = build_model().eval()
        first = torch.tensor([[1, 2, 3, 4, 5, 6, 7, 8]], dtype=torch.long)
        changed_future = first.clone()
        changed_future[0, -1] = 9
        with torch.no_grad():
            a = model(first)
            b = model(changed_future)
        self.assertTrue(torch.allclose(a[:, :7], b[:, :7], atol=1e-5, rtol=1e-5))


if __name__ == "__main__":
    unittest.main()
