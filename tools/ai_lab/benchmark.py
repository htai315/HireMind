"""Run only on bundled synthetic data. No app endpoints or external inference."""
from collections import defaultdict
from hashlib import sha256
import json
from math import ceil, log2
from pathlib import Path
import subprocess
from time import perf_counter
import unicodedata

import torch
import transformers
from transformers import AutoModel, AutoModelForSequenceClassification, AutoTokenizer

from models import CACHE, MODELS, folder

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
LANGUAGES = ("vi", "vi_ascii", "en")
LIMIT = 10


def fold(text):
    return "".join(c for c in unicodedata.normalize("NFD", text.lower().replace("đ", "d"))
                   if not unicodedata.combining(c))


def metrics(ranked, gold):
    if len(set(ranked)) != len(ranked) or not gold:
        raise ValueError("Expected unique job versions and nonempty labels")
    hits = [i for i, doc in enumerate(ranked[:LIMIT], 1) if doc in gold]
    ideal = sum(1 / log2(i+1) for i in range(1, min(len(gold), LIMIT)+1))
    return {"recall": len(hits) / len(gold), "precision": len(hits) / LIMIT,
            "mrr": 1 / hits[0] if hits else 0,
            "ndcg": sum(1 / log2(i+1) for i in hits) / ideal}


def summarize(rows, queries):
    result = {}
    for lang in ("all", *LANGUAGES):
        scores = [metrics(row, gold) for row, (group, _, gold) in zip(rows, queries, strict=True)
                  if lang in ("all", group)]
        result[lang] = {k: round(sum(s[k] for s in scores) / len(scores), 4) for k in scores[0]}
    return result


def rrf(*branches):
    scores = defaultdict(float)
    for branch in branches:
        for rank, doc in enumerate(branch, 1):
            scores[doc] += 1 / (60 + rank)
    return sorted(scores, key=lambda doc: (-scores[doc], doc))


def latency(times):
    values = sorted(times)
    return {f"p{p}_ms": round(values[ceil(len(times)*p/100)-1], 2) for p in (50, 95)}


def load(key, cls):
    tokenizer = AutoTokenizer.from_pretrained(folder(key), local_files_only=True,
                                               clean_up_tokenization_spaces=False)
    model = cls.from_pretrained(folder(key), local_files_only=True, use_safetensors=True).eval()
    return tokenizer, model


def vectors(key, jobs, queries, cv):
    tok, model = load(key, AutoModel)

    def encode(texts, prefix):
        inputs = tok([prefix + t if key == "e5" else t for t in texts], padding=True, return_tensors="pt")
        if inputs.input_ids.size(1) > (512 if key == "e5" else 128):
            raise ValueError("Chunk exceeds token budget")
        hidden = model(**inputs).last_hidden_state
        mask = inputs.attention_mask.unsqueeze(-1)
        pooled = (hidden * mask).sum(1) / mask.sum(1)
        matrix = torch.nn.functional.normalize(pooled)
        if matrix.size(1) != 384 or not torch.allclose(matrix.norm(dim=1), torch.ones(len(texts)), atol=1e-5):
            raise ValueError("Invalid embedding")
        return matrix

    documents = encode(list(jobs.values()), "passage: ")
    times, questions = [], []
    for _, text, _ in queries:
        start = perf_counter()
        questions.append(encode([text], "query: ")[0])
        times.append(1000 * (perf_counter() - start))
    # Matching retrieves from one allowed CV version, independently of public jobs.
    parts = encode([s["text"] for s in cv], "passage: ")
    best = (encode(["Spring Boot và PostgreSQL"], "query: ") @ parts.T).argmax().item()
    return documents, torch.stack(questions), latency(times), cv[best]["id"]


def retrieve(key, jobs, queries, docs, questions):
    payload = {"key": MODELS[key][1],
               "jobs": [{"id": k, "text": fold(t), "vector": v.tolist()}
                        for (k, t), v in zip(jobs.items(), docs, strict=True)],
               "queries": [{"id": i, "text": fold(t), "vector": questions[i].tolist()}
                           for i, (_, t, _) in enumerate(queries)]}
    data = json.dumps(payload, ensure_ascii=False).replace("'", "''")
    sql = (HERE / "retrieve.sql").read_text(encoding="utf8").replace(
        "-- INSERT_FIXTURE", f"INSERT INTO lab_input VALUES ('{data}');")
    proc = subprocess.run(["docker", "compose", "exec", "-T", "postgres", "sh", "-c",
                           'exec psql -X -Atq -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'],
                          cwd=ROOT, input=sql, encoding="utf8", stdout=subprocess.PIPE, check=True)
    rows = [json.loads(line) for line in proc.stdout.splitlines()]
    if [r["id"] for r in rows] != list(range(len(queries))):
        raise ValueError("Missing query")
    for row in rows:
        if set(row["vector"]) != jobs.keys() or len(row["vector"]) != len(jobs):
            raise ValueError("Incorrect version, permissions, model or deduplication")
        if "blocked" in row["keyword"]:
            raise ValueError("Unauthorized keyword hit")
    if not {"old", "wrong-model"}.issubset(rows[0]["keyword"]):
        raise ValueError("Missing keyword fallback for documents without current vectors")
    # These two jobs only test fallback and have no relevance labels.
    return {branch: [[x for x in r[branch] if x in jobs] for r in rows] for branch in ("keyword", "vector")}


def rerank(jobs, queries, rows, *, fold_ascii=False):
    tok, model = load("rank", AutoModelForSequenceClassification)
    times, result = [], []
    for (_, query, _), row in zip(queries, rows, strict=True):
        head = row[:15]
        start = perf_counter()
        passages = [jobs[j] for j in head]
        if fold_ascii and query.isascii():
            passages = [fold(t) for t in passages]
        inputs = tok([query]*len(head), passages, padding=True, return_tensors="pt")
        scores = model(**inputs).logits.flatten().tolist()
        times.append(1000 * (perf_counter()-start))
        ranked = sorted(zip(scores, head, strict=True), key=lambda x: (-x[0], x[1]))
        result.append([doc for _, doc in ranked] + row[len(head):])
    return result, latency(times)


@torch.inference_mode()
def main():
    torch.set_num_threads(4)
    raw = (HERE / "sample.json").read_bytes()
    data = json.loads(raw)
    fixture = json.loads((ROOT / "tests/fixtures/m0/scenario.json").read_text(encoding="utf8"))
    if not (data["synthetic"] and fixture["synthetic"] and fixture["use"] == "TEST_ONLY"):
        raise ValueError("Synthetic fixtures required")
    cv = next(c["sections"] for c in fixture["cvs"] if c["version"] == 2)
    jobs = data["jobs"]
    queries = [(lang, text, set(gold)) for gold, vi, en in data["intents"]
               for lang, text in zip(LANGUAGES, (vi, fold(vi), en))]
    if any(not gold <= jobs.keys() for _, _, gold in queries):
        raise ValueError("Unknown job label")
    report = {"sample_sha256": sha256(raw).hexdigest(), "jobs": len(jobs), "queries": len(queries),
              "torch": torch.__version__, "transformers": transformers.__version__,
              "models": {k: v[1] for k, v in MODELS.items() if k in ("e5","mini","rank")}}
    for key in ("e5", "mini"):
        docs, qs, speed, source = vectors(key, jobs, queries, cv)
        ranks = retrieve(key, jobs, queries, docs, qs)
        ranks["rrf"] = [rrf(a, b) for a, b in zip(ranks["keyword"], ranks["vector"], strict=True)]
        ranks["rerank"], rank_speed = rerank(jobs, queries, ranks["rrf"])
        ranks["fold_ascii"], folded_speed = rerank(jobs, queries, ranks["rrf"], fold_ascii=True)
        report[key] = {"encode": speed, "rerank15": rank_speed, "fold_ascii15": folded_speed, "J4": source,
                       "metrics_at_10": {k: summarize(v, queries) for k, v in ranks.items()}}
        print(key, source, speed, rank_speed, flush=True)
        for branch, metrics_by_language in report[key]["metrics_at_10"].items():
            print(branch, metrics_by_language["all"])
    (CACHE / "retrieval.json").write_text(json.dumps(report, indent=2)+"\n", encoding="utf8")


if __name__ == "__main__":
    main()
