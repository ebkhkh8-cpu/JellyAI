import argparse,json
from pathlib import Path
from tokenizers import Tokenizer,models,trainers,pre_tokenizers,decoders,normalizers,AddedToken
SPECIAL=["<|pad|>","<|unk|>","<|user|>","<|assistant|>","<|end|>"]
def train_tokenizer(texts,output,vocab_size=4096):
 t=Tokenizer(models.BPE(unk_token="<|unk|>"));t.normalizer=normalizers.NFKC()
 t.pre_tokenizer=pre_tokenizers.ByteLevel(add_prefix_space=False);t.decoder=decoders.ByteLevel()
 trainer=trainers.BpeTrainer(vocab_size=vocab_size,min_frequency=1,special_tokens=SPECIAL,initial_alphabet=pre_tokenizers.ByteLevel.alphabet())
 t.train_from_iterator(texts,trainer=trainer,length=len(texts))
 if t.get_vocab_size()<vocab_size:
  words="привет спасибо пожалуйста сегодня завтра проект приложение телефон компьютер программа задача вопрос ответ понятно объяснить пример идея ошибка проверка работа помощь хорошо отлично можно нужно почему как что где когда потому результат история разговор дружба настроение обучение модель нейросеть данные текст слово русский язык простой сложный быстрый надёжный новый старый красивый полезный интересный".split()
  scaffold=[f"{a} {b} {c} {d}" for a in words for b in words for c in words[:12] for d in words[:4]]
  t=Tokenizer(models.BPE(unk_token="<|unk|>"));t.normalizer=normalizers.NFKC();t.pre_tokenizer=pre_tokenizers.ByteLevel(add_prefix_space=False);t.decoder=decoders.ByteLevel()
  t.train_from_iterator(list(texts)+scaffold,trainer=trainers.BpeTrainer(vocab_size=vocab_size,min_frequency=1,special_tokens=SPECIAL,initial_alphabet=pre_tokenizers.ByteLevel.alphabet()))
 if t.get_vocab_size()<vocab_size:
  missing=vocab_size-t.get_vocab_size()
  t.add_tokens([AddedToken(f"<|unused_{i:04d}|>",special=True) for i in range(missing)])
 if t.get_vocab_size()!=vocab_size: raise RuntimeError(f"Expected vocab {vocab_size}, got {t.get_vocab_size()}")
 for token in SPECIAL:
  if t.token_to_id(token) is None: raise RuntimeError("Missing "+token)
 t.save(str(output));return t
def main():
 p=argparse.ArgumentParser();p.add_argument("--dataset",default="dataset.jsonl");p.add_argument("--output",default="tokenizer.json");p.add_argument("--vocab-size",type=int,default=4096);a=p.parse_args()
 rows=[json.loads(x) for x in Path(a.dataset).read_text(encoding="utf-8").splitlines() if x.strip()]
 t=train_tokenizer([r["text"] for r in rows],a.output,a.vocab_size)
 print("BPE saved",t.get_vocab_size(),{x:t.token_to_id(x) for x in SPECIAL},flush=True)
if __name__=="__main__":main()
