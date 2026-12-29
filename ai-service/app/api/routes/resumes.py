"""Internal, stateless extraction. Spring checks the version grant before and after dispatch."""
import re
import unicodedata
from io import BytesIO
from typing import Annotated
from zipfile import ZipFile

from defusedxml.ElementTree import fromstring
from fastapi import APIRouter, File, HTTPException, UploadFile
from pydantic import BaseModel
from pypdf import PdfReader

router = APIRouter(tags=["resumes"])
LIMIT = 10 * 1024 * 1024
WORD = "{http://schemas.openxmlformats.org/wordprocessingml/2006/main}"
CONTACT = re.compile(r"(?i)\S+@\S+|https?://\S+|(?:\+?84|0)(?:[ .()-]*\d){8,10}\b")
HEADING = re.compile(r"(?i)^(?:mục tiêu|kinh nghiệm|kỹ năng|học vấn|chứng chỉ|dự án|ngoại ngữ|"
                     r"skills|education|experience|projects|summary|certifications)\b.{0,24}$")


class Chunk(BaseModel):
    section: str
    page: int | None
    text: str


class Extraction(BaseModel):
    chunks: list[Chunk]
    issues: list[str]


def clean(text: str) -> str:
    text = unicodedata.normalize("NFC", text.replace("\x00", ""))
    return " ".join(CONTACT.sub("[liên hệ]", text).split())


def split(text: str, budget: int = 96):
    # Conservative byte budget before model-specific tokenization in AI-05.
    # Preserve every word, including overlong strings without spaces.
    while len(text.encode()) > budget:
        prefix = text.encode()[:budget].decode("utf8", errors="ignore")
        at = max(prefix.rfind(". "), prefix.rfind("; "))
        if at < len(prefix) // 2:
            at = prefix.rfind(" ")
        size = at + 1 if at > 0 else len(prefix)
        yield text[:size].strip()
        text = text[size:].lstrip()
    if text:
        yield text


def emit(result: Extraction, text: str, anchor: str, title: str, page: int | None):
    for part, body in enumerate(split(clean(text)), 1):
        if len(result.chunks) >= 1500:
            raise HTTPException(422, "TOO_MANY_CHUNKS")
        result.chunks.append(Chunk(section=f"{anchor}.{part} · {clean(title)[:100]}", page=page, text=body))


def pdf(data: bytes, result: Extraction):
    reader = PdfReader(BytesIO(data))
    if reader.is_encrypted or not 0 < len(reader.pages) <= 100:
        raise ValueError("Unsupported PDF")
    for number in range(1, len(reader.pages)+1):
        try:
            text = reader.pages[number-1].extract_text()
        except Exception:
            result.issues.append(f"Trang {number} · lỗi đọc")
            continue
        if not text or not text.strip():
            result.issues.append(f"Trang {number} · không có văn bản đọc được")
            continue
        if len(text) > 100_000:
            result.issues.append(f"Trang {number} · vượt giới hạn đọc")
            continue
        title = "Nội dung"
        for line, raw in enumerate(text.splitlines(), 1):
            value = clean(raw)
            if not value:
                continue
            if HEADING.fullmatch(value) or (value.isupper() and len(value) <= 32):
                title = value
            emit(result, value, f"pdf-{number}-l{line}", title, number)


def docx(data: bytes, result: Extraction):
    with ZipFile(BytesIO(data)) as archive:
        members = archive.infolist()
        if (len(members) > 1000 or sum(f.file_size for f in members) > 40*1024*1024
                or archive.getinfo("word/document.xml").file_size > 5*1024*1024
                or "[Content_Types].xml" not in archive.namelist()):
            raise ValueError("Unsupported DOCX")
        document = fromstring(archive.read("word/document.xml"), forbid_dtd=True)
        if document.tag != WORD+"document":
            raise ValueError("Invalid document")
        if any(re.fullmatch(r"word/(?:header|footer)\d+\.xml", file.filename) for file in members):
            result.issues.append("Chưa đọc đầu trang và chân trang DOCX")
    title = "Nội dung"
    for index, paragraph in enumerate(document.iter(WORD+"p"), 1):
        # Include table cells. Do not follow relationships or read external targets.
        text = clean("".join((t.text or "") if t.tag == WORD+"t" else " "
                             for t in paragraph.iter() if t.tag in (WORD+"t", WORD+"tab", WORD+"br")))
        if paragraph.find(".//"+WORD+"drawing") is not None:
            result.issues.append(f"Đoạn {index} · chưa đọc hình ảnh")
        if not text:
            continue
        style = paragraph.find(f"{WORD}pPr/{WORD}pStyle")
        if (style is not None and style.get(WORD+"val", "").startswith("Heading")) or HEADING.fullmatch(text):
            title = text
        emit(result, text, f"docx-p{index}", title, None)
    if not result.chunks:
        result.issues.append("DOCX không có văn bản đọc được")


@router.post("/resumes/parse", operation_id="parseResume")
def parse_resume(file: Annotated[UploadFile, File()]) -> Extraction:
    data = file.file.read(LIMIT+1)
    if len(data) > LIMIT:
        raise HTTPException(413, "FILE_TOO_LARGE")
    result = Extraction(chunks=[], issues=[])
    try:
        if data.startswith(b"%PDF-"):
            pdf(data, result)
        elif data.startswith(b"PK\x03\x04"):
            docx(data, result)
        else:
            raise ValueError("Unknown type")
    except HTTPException:
        raise
    except Exception:
        raise HTTPException(422, "INVALID_DOCUMENT") from None
    return result
