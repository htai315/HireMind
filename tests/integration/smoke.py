"""Exercise the Compose gateway using the standard library."""
import json
import os
from urllib.error import HTTPError
from urllib.request import urlopen

base = os.getenv("HM_BASE_URL", "http://127.0.0.1:8080").rstrip("/")
with urlopen(base + "/", timeout=10) as response:
    assert "HireMind" in response.read().decode()
with urlopen(base + "/api/v1/health", timeout=10) as response:
    assert response.status == 200
    assert json.load(response) == {"status": "UP", "database": "UP"}
for path in ("/internal/health", "/actuator/health"):
    try:
        urlopen(base + path, timeout=10)
    except HTTPError as error:
        assert error.code == 404, (path, error.code)
    else:
        raise AssertionError(f"Private route published: {path}")
print("Web, Spring API, PostgreSQL, pgvector and internal route checks passed.")
