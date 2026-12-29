"""Exercise JSON and attribution on three fixed, synthetic M0 decisions."""
import argparse
import json
from pathlib import Path
from time import perf_counter

import torch
from transformers import AutoModelForCausalLM, AutoTokenizer

from models import CACHE, MODELS, folder

ROOT = Path(__file__).resolve().parents[2]


def accepted(result, requirement):
    expected = [requirement["source"]] if requirement["source"] else []
    return (isinstance(result, dict) and set(result) == {"id", "explanation", "sources"}
            and result["id"] == requirement["id"] and result["sources"] == expected
            and isinstance(result["explanation"], str) and 0 < len(result["explanation"].strip()) <= 300)


@torch.inference_mode()
def main(key, prompt_version):
    torch.set_num_threads(4)
    fixture = json.loads((ROOT / "tests/fixtures/m0/scenario.json").read_text(encoding="utf8"))
    if not fixture["synthetic"] or fixture["use"] != "TEST_ONLY":
        raise ValueError("Synthetic fixtures only")
    cv = next(c for c in fixture["cvs"] if c["version"] == 2)
    sections = {s["id"]: s["text"] for s in cv["sections"]}
    path = folder(key)
    tok = AutoTokenizer.from_pretrained(path, local_files_only=True, clean_up_tokenization_spaces=False)
    dtype = torch.bfloat16 if key == "q15" else torch.float32
    model = AutoModelForCausalLM.from_pretrained(path, torch_dtype=dtype, use_safetensors=True,
                                                local_files_only=True).eval()
    report = {"model": MODELS[key][1], "dtype": str(dtype), "prompt": prompt_version, "cases": []}
    for item in fixture["job"]["requirements"]:
        if item["id"] not in {"J4","J5","J6"}:
            continue
        evidence = {item["source"]: sections[item["source"]]} if item["source"] else {}
        context = {"id": item["id"], "requirement": item["title"], "decision": item["result"],
                   "evidence": evidence}
        prompt = [
            {"role": "system", "content": (
                'Diễn giải quyết định có sẵn bằng một câu tiếng Việt. Chỉ dùng evidence. '
                'Không suy đoán năng lực, số năm hoặc công nghệ khác. Docker không chứng minh Docker Compose. '
                'Trả duy nhất JSON {"id":"mã yêu cầu","explanation":"một câu","sources":["mã đoạn"]}. '
                'Nếu evidence rỗng, sources là [] và nói chưa có bằng chứng trong CV.')},
            {"role":"user","content":json.dumps(context, ensure_ascii=False)}
        ]
        if prompt_version in (2, 3):
            prompt = [
                {"role": "system", "content": (
                    "Chỉ trả một đối tượng JSON có đúng ba trường id, explanation và sources. "
                    "Viết một câu tiếng Việt giải thích kết luận đã cho. Không phán xét ứng viên. "
                    "Chép đúng mã nguồn vào mảng sources. Nếu không có nguồn, dùng mảng rỗng.")},
                {"role": "user", "content": "K0 | React | Có đề cập | s1: React, CSS."},
                {"role": "assistant", "content":
                    '{"id":"K0","explanation":"CV liệt kê React trong mục kỹ năng.","sources":["s1"]}'},
                {"role": "user", "content": "K1 | AWS | Chưa có bằng chứng | Không có nguồn"},
                {"role": "assistant", "content":
                    '{"id":"K1","explanation":"Chưa có bằng chứng về AWS trong CV.","sources":[]}'},
                {"role": "user", "content": " | ".join([item["id"], item["title"], item["result"],
                    next((f"{source}: {body}" for source, body in evidence.items()), "Không có nguồn")])}
            ]
        if prompt_version == 3:
            prompt[0]["content"] += (
                " Không giải nghĩa chữ viết tắt, không thêm tên công nghệ, mức độ, thời gian hay chi tiết ngoài nguồn."
                " Chỉ nhắc đến công nghệ trong yêu cầu. Nếu cần làm rõ, hãy nêu giới hạn của chứng cứ.")
            prompt[1:1] = [
                {"role": "user", "content": "K2 | SQL Server | Cần làm rõ | s2: Python, SQL."},
                {"role": "assistant", "content":
                    '{"id":"K2","explanation":"CV nêu SQL, chưa xác nhận SQL Server.","sources":["s2"]}'},
                {"role": "user", "content": "K3 | Go và Redis | Có mô tả sử dụng | s3: Viết API bằng Go và Redis."},
                {"role": "assistant", "content":
                    '{"id":"K3","explanation":"CV mô tả viết API bằng Go và Redis.","sources":["s3"]}'}
            ]
        start = perf_counter()
        msg = tok.apply_chat_template(prompt, tokenize=False, add_generation_prompt=True)
        inputs = tok(msg, return_tensors="pt")
        output = model.generate(**inputs, do_sample=False, max_new_tokens=96, pad_token_id=tok.eos_token_id)
        text = tok.decode(output[0, inputs.input_ids.size(1):], skip_special_tokens=True)
        try:
            result = json.loads(text)
        except json.JSONDecodeError:
            result = None
        case = {"id": item["id"], "schema_and_sources": accepted(result, item), "raw": text,
                "seconds": round(perf_counter()-start, 3)}
        print(case, flush=True)
        report["cases"].append(case)
    (CACHE / f"{key}-v{prompt_version}.json").write_text(
        json.dumps(report, indent=2, ensure_ascii=False)+"\n", encoding="utf8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("key", choices=("q05", "q15"))
    parser.add_argument("--prompt", type=int, choices=(1, 2, 3), default=3)
    args = parser.parse_args()
    main(args.key, args.prompt)
