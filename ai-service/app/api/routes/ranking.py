"""Score only a bounded shortlist of public JD excerpts. Stateless and offline."""
import hashlib
import os
from functools import lru_cache
from pathlib import Path
from threading import BoundedSemaphore
from typing import Annotated

from fastapi import APIRouter, HTTPException
from pydantic import BaseModel, ConfigDict, Field, StringConstraints

from .resumes import clean

router = APIRouter(tags=["ranking"])
MODEL_KEY = "mmarco-1427fd652930e4ba29e8149678df786c240d8825-onnx17-256-v1"
_gate = BoundedSemaphore(1)
Text = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=1200)]


class Shortlist(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    model_key: str
    query: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=512)]
    passages: Annotated[list[Text], Field(min_length=1, max_length=15)]


class Ranking(BaseModel):
    model_key: str
    scores: list[float]


@lru_cache(maxsize=1)
def load(directory: str):
    import onnxruntime as ort
    from tokenizers import Tokenizer

    base = Path(directory)
    for name, sha in {
        "ranker.onnx": "ef8c576eb8e2109290b340b176ce624971e0ba4bf9ce8cbf9c5e9cffbc122283",
        "tokenizer.json": "62c24cdc13d4c9952d63718d6c9fa4c287974249e16b7ade6d5a85e7bbb75626",
    }.items():
        with (base / name).open("rb") as stream:
            if hashlib.file_digest(stream, "sha256").hexdigest() != sha:
                raise ValueError("Unexpected model")
    tokenizer = Tokenizer.from_file(str(base / "tokenizer.json"))
    tokenizer.enable_truncation(max_length=256)
    tokenizer.enable_padding(pad_id=tokenizer.token_to_id("<pad>"), pad_token="<pad>")
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 2
    opts.inter_op_num_threads = 1
    return tokenizer, ort.InferenceSession(str(base / "ranker.onnx"), opts, providers=["CPUExecutionProvider"])


@router.post("/rerank", operation_id="rerankJobs", max_body_size=131072)
def rerank(batch: Shortlist) -> Ranking:
    if batch.model_key != MODEL_KEY:
        raise HTTPException(409, "MODEL_MISMATCH")
    directory = os.getenv("HM_RANKER_DIR")
    if not directory or not (Path(directory) / "ranker.onnx").is_file():
        raise HTTPException(503, "RANKER_UNAVAILABLE")
    if not _gate.acquire(blocking=False):
        raise HTTPException(503, "RANKER_BUSY")
    try:
        import numpy as np

        tokenizer, session = load(directory)
        query = clean(batch.query)
        rows = tokenizer.encode_batch([(query, clean(t)) for t in batch.passages])
        inputs = {"ids": np.asarray([r.ids for r in rows], dtype=np.int64),
                  "mask": np.asarray([r.attention_mask for r in rows], dtype=np.int64)}
        scores = session.run(["scores"], inputs)[0]
        if scores.shape != (len(rows),) or not np.isfinite(scores).all():
            raise ValueError("Invalid output")
        return Ranking(model_key=MODEL_KEY, scores=scores.tolist())
    except Exception:
        raise HTTPException(503, "RANKER_UNAVAILABLE") from None
    finally:
        _gate.release()
