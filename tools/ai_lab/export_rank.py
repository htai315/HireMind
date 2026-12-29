"""Export the pinned mMARCO cross-encoder for the local CPU service."""
import hashlib
import shutil
import torch
from transformers import AutoModelForSequenceClassification, AutoTokenizer
from models import CACHE, MODELS, folder, valid


class Ranker(torch.nn.Module):
    def __init__(self, path):
        super().__init__()
        self.model = AutoModelForSequenceClassification.from_pretrained(
            path, local_files_only=True, use_safetensors=True, attn_implementation="eager")

    def forward(self, input_ids, attention_mask):
        return self.model(input_ids=input_ids, attention_mask=attention_mask).logits.flatten()


if __name__ == "__main__":
    src = folder("rank")
    for name, checksum in {
        "model.safetensors": MODELS["rank"][2],
        "tokenizer.json": "62c24cdc13d4c9952d63718d6c9fa4c287974249e16b7ade6d5a85e7bbb75626",
        "config.json": "cc2cfe51aa3fd759d21d21acf5dfd6994aa67a3c9210636d22e143699d336c77",
        "tokenizer_config.json": "e7fbfbfa6347b4e414c1cee50d142e2c2f9a895dad68b068ae83a8b564c3837e",
    }.items():
        if not valid(src / name, checksum):
            raise ValueError(f"Unexpected mMARCO artifact: {name}")
    target = CACHE / "mmarco-v1"
    target.mkdir(exist_ok=True)
    tok = AutoTokenizer.from_pretrained(src, local_files_only=True, clean_up_tokenization_spaces=False)
    samples = tok(["Python", "Java"], ["Phát triển API", "Spring Boot"], padding=True, return_tensors="pt")
    axes = {0: "batch", 1: "tokens"}
    temp = target / "ranker.part"
    torch.set_num_threads(2)
    model = Ranker(src).eval()
    with torch.inference_mode():
        torch.onnx.export(model, (samples.input_ids, samples.attention_mask), str(temp),
                          input_names=["ids", "mask"], output_names=["scores"], opset_version=17,
                          dynamic_axes={"ids": axes, "mask": axes, "scores": {0: "batch"}})
    with temp.open("rb") as stream:
        print("ranker.onnx", hashlib.file_digest(stream, "sha256").hexdigest())
    shutil.copyfile(src / "tokenizer.json", target / "tokenizer.json")
    temp.replace(target / "ranker.onnx")
