import json
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "tests/fixtures/m0"
sys.path.insert(0, str(ROOT / "scripts/seed"))
from m0 import reset, validate


class ScenarioTest(unittest.TestCase):
    def setUp(self):
        self.data = json.loads((SOURCE / "scenario.json").read_text(encoding="utf8"))

    def test_can_restore_identical_snapshot_without_wiping_unrelated_files(self):
        with tempfile.TemporaryDirectory() as folder:
            target = Path(folder)
            reset(target)
            before = {p.name: p.read_bytes() for p in target.iterdir()}
            (target / "scenario.json").write_text("{}")
            (target / "other.txt").touch()
            reset(target)
            self.assertEqual(before, {name: (target / name).read_bytes() for name in before})
            self.assertTrue((target / "other.txt").exists())

    def test_scenario_is_consistent(self):
        validate(self.data)
        self.assertEqual(self.data["job"]["versions"][-1]["version"], 3)
        self.assertEqual([c["version"] for c in self.data["cvs"]], [2, 3])
        self.assertIn("Kafka", self.data["profile"]["declared"])
        self.assertNotIn("Kafka", json.dumps(self.data["cvs"][0], ensure_ascii=False))

    def test_rejects_wrong_owner_or_mixed_versions(self):
        for field, value in (("owner", "lan"), ("version", 3)):
            with self.subTest(field=field), self.assertRaises(ValueError):
                copy = json.loads(json.dumps(self.data))
                copy["cvs"][0][field] = value
                validate(copy)

    def test_rejects_missing_source(self):
        self.data["cvs"][0]["sections"].pop()
        with self.assertRaises(ValueError):
            validate(self.data)

    def test_cli_validates_the_files_in_this_checkout(self):
        subprocess.run([sys.executable, str(ROOT / "scripts/seed/m0.py"), "check"], check=True)
