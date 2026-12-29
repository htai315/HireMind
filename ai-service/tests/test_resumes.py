from io import BytesIO
from pathlib import Path
from zipfile import ZipFile

from fastapi.testclient import TestClient
from pypdf import PageObject, PdfWriter

from app.main import app
from app.api.routes.resumes import clean, split

client = TestClient(app)
fixtures = Path(__file__).resolve().parents[2] / "tests/fixtures/m0"


def parse(data):
    return client.post("/internal/resumes/parse", files={"file": ("source", data)})


def test_pdf_keeps_page_and_masks_contact():
    response = parse((fixtures / "CV-017-v2.pdf").read_bytes())
    assert response.status_code == 200
    result = response.json()
    assert not result["issues"]
    assert any(c["page"] == 2 and "SLAS" in c["section"] and "Spring Boot" in c["text"]
               for c in result["chunks"])
    assert "example.test" not in response.text
    assert "Docker Compose" not in response.text


def test_unreadable_first_page_does_not_hide_later_sources(monkeypatch):
    original = PageObject.extract_text
    calls = 0

    def extract(page):
        nonlocal calls
        calls += 1
        if calls == 1:
            raise ValueError("damaged content stream")
        return original(page)

    monkeypatch.setattr(PageObject, "extract_text", extract)
    result = parse((fixtures / "CV-017-v2.pdf").read_bytes()).json()
    assert "Trang 1" in result["issues"][0]
    assert any(c["page"] == 2 and "Spring Boot" in c["text"] for c in result["chunks"])


def test_docx_uses_paragraph_and_heading_not_an_invented_page():
    response = parse((fixtures / "CV-017-v3.docx").read_bytes())
    assert response.status_code == 200
    result = response.json()
    assert all(c["page"] is None and c["section"].startswith("docx-p") for c in result["chunks"])
    assert any("Môi trường phát triển" in c["section"] and "Docker Compose" in c["text"]
               for c in result["chunks"])
    assert "example.test" not in response.text
    assert result["issues"]


def test_blank_and_locked_pdf():
    writer = PdfWriter()
    writer.add_blank_page(width=612, height=792)
    buf = BytesIO()
    writer.write(buf)
    empty = parse(buf.getvalue()).json()
    assert not empty["chunks"] and "Trang 1" in empty["issues"][0]
    writer.encrypt("fixture")
    buf = BytesIO()
    writer.write(buf)
    assert parse(buf.getvalue()).status_code == 422


def test_invalid_archive_and_size():
    buf = BytesIO()
    with ZipFile(buf, "w") as archive:
        archive.writestr("word/document.xml", "<invalid/>")
    for data in (buf.getvalue(), b"%PDF-1.4", b"not a document"):
        assert parse(data).status_code == 422
    assert parse(b"x" * (10*1024*1024+1)).status_code == 413


def test_budget_and_contacts():
    text = "đ" * 300
    for size in (64, 96):
        chunks = list(split(text, size))
        assert "".join(chunks) == text
        assert all(len(c.encode()) <= size for c in chunks)
    assert clean("Liên hệ 0900 000 000 hoặc an@example.test") == "Liên hệ [liên hệ] hoặc [liên hệ]"
