"""Download Flickr8k and prepare real image / human-caption pairs for JellySea.

Flickr8k is a small research dataset (8k photos, five captions per photo).
It is suitable for a first experiment, not enough for Sora-level quality.
"""
from pathlib import Path
from urllib.request import urlretrieve
from zipfile import ZipFile
import argparse

IMAGE_URL = "https://github.com/jbrownlee/Datasets/releases/download/Flickr8k/Flickr8k_Dataset.zip"
TEXT_URL = "https://github.com/jbrownlee/Datasets/releases/download/Flickr8k/Flickr8k_text.zip"

def download(url, path):
    if path.exists():
        print("Already downloaded:", path, flush=True)
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    print("Downloading", url, flush=True)
    urlretrieve(url, path)
    print("Downloaded", path, flush=True)

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", default="training/flickr8k")
    ap.add_argument("--output", default="training/image_data")
    args = ap.parse_args()
    root = Path(args.root)
    root.mkdir(parents=True, exist_ok=True)
    images_zip = root / "Flickr8k_Dataset.zip"
    text_zip = root / "Flickr8k_text.zip"
    download(IMAGE_URL, images_zip)
    download(TEXT_URL, text_zip)
    images_dir = root / "Flickr8k_Dataset"
    text_dir = root / "Flickr8k_text"
    if not images_dir.exists():
        with ZipFile(images_zip) as z:
            z.extractall(root)
    if not text_dir.exists():
        with ZipFile(text_zip) as z:
            z.extractall(root)
    caption_file = next(root.rglob("Flickr8k.token.txt"), None)
    if caption_file is None:
        raise SystemExit("Flickr8k.token.txt not found in the extracted text archive.")
    captions = {}
    for line in caption_file.read_text(encoding="utf-8", errors="replace").splitlines():
        if "\t" not in line:
            continue
        name, caption = line.split("\t", 1)
        image_name = name.split("#", 1)[0]
        captions.setdefault(image_name, []).append(caption.strip())
    image_files = {p.name: p for p in root.rglob("*")
                   if p.suffix.lower() in {".jpg", ".jpeg"} and p.name in captions}
    if not image_files:
        raise SystemExit("No Flickr8k photos matched their captions.")
    out = Path(args.output)
    out.mkdir(parents=True, exist_ok=True)
    written = 0
    for name, source in image_files.items():
        target = out / name
        if not target.exists():
            target.write_bytes(source.read_bytes())
        target.with_suffix(".txt").write_text("\n".join(captions[name]), encoding="utf-8")
        written += 1
    print(f"Prepared {written} photos and {sum(map(len, captions.values()))} captions in {out}", flush=True)

if __name__ == "__main__":
    main()
