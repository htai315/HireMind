"""Offline MiniLM. No raw request data or vectors are retained between calls."""
import hashlib
import os
from functools import lru_cache
from pathlib import Path
from threading import BoundedSemaphore
from typing import Annotated

from fastapi import APIRouter, HTTPException
from pydantic import BaseModel, ConfigDict, Field, StringConstraints

from .resumes import clean

router = APIRouter(tags=["embeddings"])
MODEL_KEY = "minilm-e8f8c211226b894fcb81acc59f3b34ba3efd5f42-onnx17-mean-l2-384-nfc96-v1"
DIMENSION = 384
_gate = BoundedSemaphore(1)
Text = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=512)]


class Batch(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True)
    model_key: str
    texts: Annotated[list[Text], Field(min_length=1, max_length=32)]


class Embeddings(BaseModel):
    model_key: str
    vectors: list[list[float]]


@lru_cache(maxsize=1)
def load(directory: str):
    import onnxruntime as ort
    from tokenizers import Tokenizer

    base = Path(directory)
    for name, sha in {
        "encoder.onnx": "675d5ea88678abc2424272b6002a12e92586a2e09bb2a17bc6111d9bfdcced43",
        "tokenizer.json": "2c3387be76557bd40970cec13153b3bbf80407865484b209e655e5e4729076b8",
    }.items():
        with (base / name).open("rb") as stream:
            if hashlib.file_digest(stream, "sha256").hexdigest() != sha:
                raise ValueError("Model artifact mismatch")
    tokenizer = Tokenizer.from_file(str(base / "tokenizer.json"))
    tokenizer.no_truncation()
    tokenizer.enable_padding(pad_id=tokenizer.token_to_id("<pad>"), pad_token="<pad>")
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 2
    opts.inter_op_num_threads = 1
    return tokenizer, ort.InferenceSession(str(base / "encoder.onnx"), opts, providers=["CPUExecutionProvider"])


def encode(directory: str, texts: list[str]):
    import numpy as np

    tokenizer, session = load(directory)
    rows = tokenizer.encode_batch(texts)
    if any(len(row.ids) > 128 for row in rows):
        raise HTTPException(422, "TOKEN_LIMIT")
    inputs = {"ids": np.asarray([row.ids for row in rows], dtype=np.int64),
              "mask": np.asarray([row.attention_mask for row in rows], dtype=np.int64)}
    vectors = session.run(["vectors"], inputs)[0]
    if (vectors.shape != (len(texts), DIMENSION) or not np.isfinite(vectors).all()
            or not np.allclose(np.linalg.norm(vectors, axis=1), 1, atol=1e-5)):
        raise ValueError("Invalid encoder output")
    return vectors.tolist()


@router.post("/embeddings", operation_id="embedBatch", max_body_size=131072)
def embed(batch: Batch) -> Embeddings:
    if batch.model_key != MODEL_KEY:
        raise HTTPException(409, "MODEL_MISMATCH")
    directory = os.getenv("HM_ENCODER_DIR")
    if not directory or not (Path(directory) / "encoder.onnx").is_file():
        raise HTTPException(503, "ENCODER_UNAVAILABLE")
    texts = [clean(text) for text in batch.texts]
    if not all(texts):
        raise HTTPException(422, "EMPTY_TEXT")
    if not _gate.acquire(blocking=False):
        raise HTTPException(503, "ENCODER_BUSY")
    try:
        return Embeddings(model_key=MODEL_KEY, vectors=encode(directory, texts))
    except HTTPException:
        raise
    except Exception:
        raise HTTPException(503, "ENCODER_UNAVAILABLE") from None
    finally:
        _gate.release()
