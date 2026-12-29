"""Export the lab's pinned CPU encoder for offline inference. No network access."""
from pathlib import Path
import hashlib
import shutil
import torch
from transformers import AutoModel, AutoTokenizer
from models import CACHE, MODELS, folder, valid


class Encoder(torch.nn.Module):
    def __init__(self, path: Path):
        super().__init__()
        self.bert = AutoModel.from_pretrained(path, local_files_only=True, use_safetensors=True,
                                              attn_implementation="eager")

    def forward(self, input_ids, attention_mask):
        hidden = self.bert(input_ids=input_ids, attention_mask=attention_mask).last_hidden_state
        mask = attention_mask.unsqueeze(-1)
        pooled = (hidden * mask).sum(1) / mask.sum(1)
        return torch.nn.functional.normalize(pooled)


if __name__ == "__main__":
    src = folder("mini")
    for name, checksum in {
        "model.safetensors": MODELS["mini"][2],
        "tokenizer.json": "2c3387be76557bd40970cec13153b3bbf80407865484b209e655e5e4729076b8",
        "config.json": "6300193cb75e01cf80c96decef7187dfb33094d97cc1490b7ead6ff134476e4e",
        "tokenizer_config.json": "5036ea374ffedd706e3bef33e2e0d6953cb868ef8a490e76e32ba0faa37a6b9b",
    }.items():
        if not valid(src / name, checksum):
            raise ValueError(f"Unexpected MiniLM artifact: {name}")
    target = CACHE / "minilm-v1"
    target.mkdir(exist_ok=True)
    model = Encoder(src).eval()
    tok = AutoTokenizer.from_pretrained(src, local_files_only=True, clean_up_tokenization_spaces=False)
    sample = tok(["Spring Boot và PostgreSQL", "Java"], padding=True, return_tensors="pt")
    axes = {0: "batch", 1: "tokens"}
    temp = target / "encoder.part"
    torch.set_num_threads(2)
    with torch.inference_mode():
        torch.onnx.export(model, (sample.input_ids, sample.attention_mask), str(temp),
                          input_names=["ids", "mask"], output_names=["vectors"], opset_version=17,
                          dynamic_axes={"ids": axes, "mask": axes, "vectors": {0: "batch"}})
    with temp.open("rb") as stream:
        print("encoder.onnx", hashlib.file_digest(stream, "sha256").hexdigest())
    shutil.copyfile(src / "tokenizer.json", target / "tokenizer.json")
    temp.replace(target / "encoder.onnx")
