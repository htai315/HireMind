"""Regression tests use an isolated copy. No project status is edited in place."""
import csv
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


class ProgressTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        for rel in ["scripts/progress.py", "scripts/progress.html", "PROGRESS.md",
                    "docs/progress/tasks.csv", "graphify-out/graph.json"]:
            (self.root / rel).parent.mkdir(exist_ok=True, parents=True)
            shutil.copyfile(ROOT / rel, self.root / rel)
        # Future sessions can mark real tasks done without changing these fixtures.
        path = self.root / "docs/progress/tasks.csv"
        with path.open(encoding="utf-8-sig", newline="") as stream:
            rows = list(csv.reader(stream))
        for row in rows[1:]:
            if row[1] == "Thao tác":
                row[5:] = ["Chưa làm", "", ""]
        with path.open("w", encoding="utf-8-sig", newline="") as stream:
            csv.writer(stream).writerows(rows)
        self.call("build")

    def call(self, *args, valid=True):
        result = subprocess.run(
            [sys.executable, "-X", "utf8", "scripts/progress.py", *args],
            cwd=self.root, capture_output=True, encoding="utf8",
        )
        self.assertEqual(result.returncode == 0, valid, result.stdout + result.stderr)

    def test_changes_survive_build_and_keep_handoff(self):
        overview = self.root / "PROGRESS.md"
        overview.write_text("Ghi chú của người dùng\n" + overview.read_text(encoding="utf8"), encoding="utf8")
        self.call("set", "CAN-071", "Đang làm", "Thử nộp hồ sơ")
        self.call("set", "CAN-071", "Đã xong", "test_application.py · 3/3")
        self.call("build")
        self.call("check")
        text = overview.read_text(encoding="utf8")
        self.assertIn("Ghi chú của người dùng", text)
        self.assertIn("1/312", text)
        self.assertIn("test_application.py", (self.root / "docs/progress/index.html").read_text(encoding="utf8"))

    def test_rejects_invalid_updates(self):
        csv_path = self.root / "docs/progress/tasks.csv"
        initial = csv_path.read_bytes()
        for key, state, note in [("UNKNOWN", "Đang làm", "Thử"), ("CAN-071", "Đã xong", " "),
                                 ("M0-01", "Bị chặn", ""), ("T01", "Đã xong", "Sai trạng thái")]:
            self.call("set", key, state, note, valid=False)
        self.assertEqual(initial, csv_path.read_bytes())

    def test_detects_stale_summary_and_missing_rows(self):
        overview = self.root / "PROGRESS.md"
        overview.write_text(overview.read_text(encoding="utf8").replace("<!-- progress:start -->",
                            "<!-- progress:start -->\nStale"), encoding="utf8")
        self.call("check", valid=False)
        self.call("build")
        path = self.root / "docs/progress/tasks.csv"
        with path.open(encoding="utf-8-sig", newline="") as stream:
            rows = list(csv.reader(stream))
        with path.open("w", encoding="utf-8-sig", newline="") as stream:
            csv.writer(stream).writerows([row for row in rows if row[0] != "CAN-071"])
        self.call("check", valid=False)
