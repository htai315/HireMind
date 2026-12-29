import os
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from app.api.routes import embeddings as api
from app.main import app

client = TestClient(app)


def call(texts, key=api.MODEL_KEY):
    return client.post("/internal/embeddings", json={"texts": texts, "model_key": key})


def test_batch_and_model_contract(monkeypatch):
    monkeypatch.delenv("HM_ENCODER_DIR", raising=False)
    for invalid in ([], ["a"] * 33, [" "], ["a" * 513], [123]):
        assert call(invalid).status_code == 422
    assert call(["test"], "other-384").status_code == 409
    assert call(["test"]).status_code == 503
    assert client.get("/internal/health").status_code == 200


def test_untrusted_artifact_and_masking(tmp_path, monkeypatch):
    monkeypatch.setenv("HM_ENCODER_DIR", str(tmp_path))
    (tmp_path / "encoder.onnx").write_bytes(b"bad")
    assert call(["secret"]).status_code == 503

    def stub(directory, texts):
        assert texts == ["Java [liên hệ]", "Docker"]
        return [[1.0] + [0.0] * 383 for _ in texts]

    monkeypatch.setattr(api, "encode", stub)
    assert len(call(["Java user@example.test", "Docker"]).json()["vectors"]) == 2


@pytest.mark.skipif(not os.getenv("HM_ENCODER_DIR"), reason="local MiniLM export not configured")
def test_real_encoder_batch_matches_single_and_recovers_project():
    import numpy as np
    import json

    fixture = Path(__file__).resolve().parents[2] / "tests/fixtures/m0/scenario.json"
    scenario = json.loads(fixture.read_text(encoding="utf-8"))
    cv = next(item for item in scenario["cvs"] if item["version"] == 2)
    chunks = next(v for v in cv.values() if isinstance(v, list) and v and isinstance(v[0], dict) and "text" in v[0])
    query = "Spring Boot và PostgreSQL"
    response = call([query] + [row["text"] for row in chunks])
    assert response.status_code == 200, response.text
    data = response.json()
    assert data["model_key"] == api.MODEL_KEY
    rows = np.array(data["vectors"])
    assert rows.shape == (len(chunks)+1, 384)
    assert np.allclose(np.linalg.norm(rows, axis=1), 1)
    assert np.allclose(rows[0], call([query]).json()["vectors"][0], atol=1e-5)
    assert chunks[np.argmax(rows[1:] @ rows[0])]["id"] == "cv2-s04"
    assert call(["a " * 150]).status_code == 422
