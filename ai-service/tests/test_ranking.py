import os
import pytest
from fastapi.testclient import TestClient
from app.main import app
from app.api.routes.ranking import MODEL_KEY

client = TestClient(app)


def rank(passages, key=MODEL_KEY):
    return client.post("/internal/rerank", json={
        "model_key": key, "query": "Java Spring Boot", "passages": passages,
    })


def test_shortlist_limits_and_unavailable_model(monkeypatch):
    monkeypatch.delenv("HM_RANKER_DIR", raising=False)
    for invalid in ([], [" "], ["job"] * 16, ["x" * 1201]):
        assert rank(invalid).status_code == 422
    assert rank(["job"], "other").status_code == 409
    assert rank(["job"]).status_code == 503


@pytest.mark.skipif(not os.getenv("HM_RANKER_DIR"), reason="local mMARCO export not configured")
def test_real_ranking_preserves_input_order_and_prefers_relevant_job():
    good = "Java Backend Developer, xây dựng API bằng Spring Boot"
    bad = "Nhân viên bán hàng mỹ phẩm"
    result = rank([bad, good])
    assert result.status_code == 200, result.text
    assert result.json()["model_key"] == MODEL_KEY
    low, high = result.json()["scores"]
    assert high > low
    assert rank([good]).json()["scores"][0] == pytest.approx(high, abs=1e-4)
