"""Check canonical synthetic M0 fixtures or restore a local, disposable copy."""
import argparse
import hashlib
import json
from pathlib import Path
from tempfile import NamedTemporaryFile
from zipfile import ZipFile
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "tests/fixtures/m0"
DEST = ROOT / "tests/fixtures/.runtime/m0"


def require(ok, message):
    if not ok:
        raise ValueError(message)


def validate(data):
    require(data["synthetic"] is True and data["use"] == "TEST_ONLY", "Only test data is allowed")
    actors = {a["id"]: a for a in data["actors"]}
    require(len(actors) == len(data["actors"]) == 4, "Four separate identities required")
    require(all(a["email"].endswith(".test") for a in actors.values()), "Unexpected email")
    require(actors["an"]["candidate"] == data["profile"]["id"] == "C01", "Wrong candidate")
    require(actors["minh"]["role"] == "ADMIN", "Missing reviewer")
    require({c["id"]: c["owner"] for c in data["companies"]} == {"A": "lan", "B": "repB"},
            "Company representatives changed")
    for company in data["companies"]:
        require(actors[company["owner"]]["company"] == company["id"], "Company mismatch")
    job = data["job"]
    require((job["id"], job["owner"], job["recruiter"]) == ("JOB-042", "A", "lan"), "Wrong job owner")
    require([v["version"] for v in job["versions"]] == [1, 2, 3] and job["currentVersion"] == 3,
            "Check JD history")
    require([c["version"] for c in data["cvs"]] == [2, 3], "Wrong CV versions")
    for cv in data["cvs"]:
        require(cv["owner"] == "an" and cv["document"] == "CV-017" and cv["state"] == "READY",
                "Wrong CV origin")
        expected = ["cv%d-s%02d" % (cv["version"], i) for i in range(1, 5)]
        require([s["id"] for s in cv["sections"]] == expected, "Missing or cross-version sections")
        filename = {2: "CV-017-v2.pdf", 3: "CV-017-v3.docx"}[cv["version"]]
        require(cv["file"] == filename, "Unexpected CV file")
        path = BASE / filename
        require(hashlib.sha256(path.read_bytes()).hexdigest() == cv["sha256"], f"Changed file: {filename}")
        if filename.endswith(".docx"):
            with ZipFile(path) as doc:
                text = " ".join(ElementTree.fromstring(doc.read("word/document.xml")).itertext())
                require(all(s["text"] in text and s["id"] in text for s in cv["sections"]), "DOCX mismatch")
    sources = {s["id"]: s for s in data["cvs"][0]["sections"]}
    req = job["requirements"]
    require([r["id"] for r in req] == [f"J{i}" for i in range(1, 7)], "Expected J1 to J6")
    require([r["source"] for r in req] == ["profile", "job", "cv2-s02", "cv2-s04", "cv2-s02", None],
            "Incorrect evidence for JD v3")
    j4 = sources["cv2-s04"]
    require(j4["page"] == 2 and j4["title"] == "SLAS" and req[3]["rule"]["op"] == "ALL_OF"
            and all(skill in j4["text"] for skill in ("Spring Boot", "PostgreSQL")), "Invalid J4 source")
    body = " ".join(s["text"] for s in sources.values())
    require("Docker" in body and "Docker Compose" not in body and "Kafka" not in body,
            "J5 and J6 must distinguish related skills and declared data")
    roles = data["consents"]
    require(len(roles) == 6 and {g["purpose"] for g in roles} == {
        "CV_PARSING", "CV_IMPROVEMENT", "JOB_RECOMMENDATION", "CV_JD_MATCHING",
        "RECRUITER_ANALYSIS", "MODEL_EVALUATION"}, "See System Design 01a §09")
    require(all(g["owner"] == "an" and g["granted"] == (g["purpose"] == "CV_PARSING")
                for g in roles), "Only parsing is granted at the start")
    for key, identifier, cv, jd in (("original", "HM-017", 2, 3), ("reapply", "HM-025", 3, 4)):
        snapshot = data["examples"][key]
        require((snapshot["id"], snapshot["cv"], snapshot["jd"]) == (identifier, cv, jd)
                and snapshot["source"].startswith(f"cv{cv}-") and snapshot["applicant"] == "C01"
                and snapshot["submittedJobVersion"] == snapshot["effectiveJobVersion"] == jd
                and snapshot["company"] == "A" and snapshot["job"] == job["id"], "Snapshot mismatch")


def load():
    data = json.loads((BASE / "scenario.json").read_text(encoding="utf-8"))
    validate(data)
    return data


def reset(destination=DEST):
    data = load()
    destination.mkdir(exist_ok=True, parents=True)
    require(destination.resolve() != BASE.resolve(), "Refusing to overwrite the source")
    # Only replace these known fixture names. Leave other developer files untouched.
    for name in [c["file"] for c in data["cvs"]] + ["scenario.json"]:
        with NamedTemporaryFile(dir=destination, delete=False) as tmp:
            tmp.write((BASE / name).read_bytes())
        Path(tmp.name).replace(destination / name)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=["check", "reset"])
    if parser.parse_args().command == "reset":
        reset()
        print("Restored tests/fixtures/.runtime/m0")
    else:
        load()
        print("OK: four identities, two CVs, JD history, J1-J6, six purposes and two snapshots.")
