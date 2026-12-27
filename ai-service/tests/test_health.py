from fastapi.testclient import TestClient

from app.main import app


def test_internal_health():
    client = TestClient(app)
    response = client.get("/internal/health")
    assert response.status_code == 200
    assert response.json() == {"status": "UP", "service": "hiremind-ai"}
    assert client.get("/api/v1/health").status_code == 404


def test_no_inference_before_model_configuration():
    assert set(app.openapi()["paths"]) == {"/internal/health"}
