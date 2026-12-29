"""Pin the optional CPU lab separately from the FastAPI runtime."""
import argparse
import hashlib
from pathlib import Path
import shutil
from urllib.request import urlopen

CACHE = Path(__file__).resolve().parents[2] / ".ai-cache"
# Repository, immutable revision, SHA-256 of model.safetensors.
MODELS = {
    "e5": ("intfloat/multilingual-e5-small", "614241f622f53c4eeff9890bdc4f31cfecc418b3",
           "1a55775f53449dac10a2bcbc312469fac40b96d53198c407081a831f81c98477"),
    "mini": ("sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2", "e8f8c211226b894fcb81acc59f3b34ba3efd5f42",
             "eaa086f0ffee582aeb45b36e34cdd1fe2d6de2bef61f8a559a1bbc9bd955917b"),
    "rank": ("cross-encoder/mmarco-mMiniLMv2-L12-H384-v1", "1427fd652930e4ba29e8149678df786c240d8825",
             "5daeca2481a76b5976a2bdc32f0a78532b6716da4f8cd3ff59460ef8d2f359b4"),
    "q05": ("Qwen/Qwen2.5-0.5B-Instruct", "7ae557604adf67be50417f59c2c2f167def9a775",
            "fdf756fa7fcbe7404d5c60e26bff1a0c8b8aa1f72ced49e7dd0210fe288fb7fe"),
    "q15": ("Qwen/Qwen2.5-1.5B-Instruct", "989aa7980e4cf806f80c7fef2b1adb7bc71aa306",
            "dd924a11b4c220f385b51ffa522daea7c9f3d850e31b162bb5661df483c6d3ee"),
}


def folder(key):
    return CACHE / MODELS[key][1]


def valid(path, digest):
    with path.open("rb") as f:
        return hashlib.file_digest(f, "sha256").hexdigest() == digest


def fetch(key):
    repo, revision, sha = MODELS[key]
    root = folder(key)
    root.mkdir(parents=True, exist_ok=True)
    for name in ("config.json", "tokenizer.json", "tokenizer_config.json", "model.safetensors"):
        path = root / name
        weight = name == "model.safetensors"
        if path.exists() and (not weight or valid(path, sha)):
            continue
        part = path.with_suffix(path.suffix + ".part")
        with urlopen(f"https://huggingface.co/{repo}/resolve/{revision}/{name}", timeout=90) as response:
            with part.open("wb") as out:
                shutil.copyfileobj(response, out, 1024 * 1024)
        if weight and not valid(part, sha):
            raise ValueError(f"Model checksum mismatch for {key}")
        part.replace(path)
        print(key, name, path.stat().st_size, flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("models", choices=MODELS, nargs="+")
    for key in parser.parse_args().models:
        fetch(key)
