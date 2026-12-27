"""Check the checked-in FastAPI document. Update only on explicit request."""
import json
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(root / "ai-service"))
from app.main import app

target = root / "contracts/openapi/internal-ai-api/openapi.json"
if sys.argv[1:] == ["--write"]:
    target.write_text(json.dumps(app.openapi(), ensure_ascii=False, indent=2) + "\n",
                      encoding="utf-8", newline="\n")
elif json.loads(target.read_text(encoding="utf-8")) != app.openapi():
    raise SystemExit("FastAPI contract differs. Review the schema and regenerate it.")
else:
    print("FastAPI contract verified.")
