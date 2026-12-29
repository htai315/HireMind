"""Track HireMind work locally with Python 3.11+ and the standard library."""
import argparse
import csv
import io
import json
from collections import Counter
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
CSV = ROOT / "docs/progress/tasks.csv"
PAGE = ROOT / "docs/progress/index.html"
OVERVIEW = ROOT / "PROGRESS.md"
GRAPH = ROOT / "graphify-out/graph.json"
START, END = "<!-- progress:start -->", "<!-- progress:end -->"
HEADER = ["Mã", "Nhóm", "Phạm vi", "Công việc", "Căn cứ và điều kiện", "Trạng thái", "Cập nhật", "Ghi chú và bằng chứng"]
WORK = ["Chưa làm", "Đang làm", "Chờ kiểm tra", "Bị chặn", "Đã xong"]
TEST = ["Chưa chạy", "Đang chạy", "Không đạt", "Bị chặn", "Đạt"]
TYPES = {"action": "Thao tác", "endpoint": "API đề xuất", "test": "Nghiệm thu", "design_test": "Kiểm tra thiết kế"}
TEST_TYPES = {"Nghiệm thu", "Kiểm tra thiết kế"}
MANUAL = {"Nền tảng", "Lộ trình"}


def catalog():
    graph = json.loads(GRAPH.read_text(encoding="utf-8"))
    nodes = {n["id"]: n for n in graph["nodes"]}
    tests = {e["source"]: e["target"] for e in graph["links"] if e["relation"] == "tests"}
    for code, node in nodes.items():
        kind = node["kind"]
        if kind not in TYPES:
            continue
        title = node["label"].removeprefix(code + " · ")
        source = node["source_location"]
        if kind == "action":
            scope = node["stage"]
            notes = f"Final {source.split(' · ')[0]} · {node['screens']}"
        elif kind == "endpoint":
            scope = "API 01"
            notes = " · ".join(node["contract"]["tags"]) + " · " + node["description"]
        elif kind == "test":
            target = tests[code]
            scope = nodes[target]["stage"]
            notes = f"Final {source.split(' · ')[0]} · {target} · {node['expected']}"
        else:
            scope = "System 01a"
            notes = source + " · " + node["description"].removeprefix(title + " · ")
        yield [code, TYPES[kind], scope, title, notes]


def read_rows():
    with CSV.open(encoding="utf-8-sig", newline="") as stream:
        reader = csv.reader(stream)
        if next(reader, []) != HEADER:
            raise ValueError("Sai tiêu đề tasks.csv")
        return [row for row in reader if row]


def validate(rows):
    expected = {row[0]: row for row in catalog()}
    seen = set()
    for row in rows:
        if len(row) != len(HEADER):
            raise ValueError(f"Sai số cột tại {row[0]}")
        code, kind, scope, title, details, state, updated, note = row
        if code in seen or not all(x.strip() for x in row[:5]):
            raise ValueError(f"Mã trùng hoặc thiếu dữ liệu ở {code}")
        seen.add(code)
        if kind not in MANUAL and row[:5] != expected.get(code):
            raise ValueError(f"{code} khác danh mục Graphify. Kiểm tra lại phạm vi và nguồn.")
        if kind in MANUAL and code in expected:
            raise ValueError(f"Mã trùng với danh mục Graphify {code}")
        states = TEST if kind in TEST_TYPES else WORK
        if state not in states:
            raise ValueError(f"{code} cần một trạng thái trong {', '.join(states)}")
        if state != states[0] and (not note.strip() or not updated):
            raise ValueError(f"{code} cần ngày cập nhật và bằng chứng hoặc ghi chú")
        if updated:
            date.fromisoformat(updated)
        if any(s.lstrip().startswith(("=", "+", "-", "@")) for s in row):
            raise ValueError(f"{code} có ô có thể bị đọc như công thức bảng tính")
    missing = sorted(set(expected) - seen)
    if missing:
        raise ValueError("Thiếu mã trong tasks.csv: " + ", ".join(missing))
    if not MANUAL.issubset({r[1] for r in rows}):
        raise ValueError("Thiếu nhóm công việc nền tảng hoặc lộ trình")


def markdown(rows):
    lines = [START, "", "## Tình hình theo phạm vi", "",
             "| Phạm vi | Hoàn tất | Đang làm | Chờ kiểm tra | Bị chặn | Chưa làm |",
             "|---|---:|---:|---:|---:|---:|"]
    for kind, scope in [("Nền tảng", ""), ("Lộ trình", ""), ("Thao tác", "MVP"),
                        ("Thao tác", "GĐ 2"), ("Thao tác", "GĐ 3"), ("API đề xuất", "")]:
        counts = Counter(r[5] for r in rows if r[1] == kind and (not scope or scope == r[2]))
        name = f"{kind} {scope}".strip()
        lines.append(f"| {name} | {counts['Đã xong']}/{counts.total()} | {counts['Đang làm']} | "
                     f"{counts['Chờ kiểm tra']} | {counts['Bị chặn']} | {counts['Chưa làm']} |")
    lines.extend(["", "| Bộ kiểm thử | Đạt | Đang chạy | Không đạt | Bị chặn | Chưa chạy |",
                  "|---|---:|---:|---:|---:|---:|"])
    for name in ["Nghiệm thu", "Kiểm tra thiết kế"]:
        counts = Counter(r[5] for r in rows if r[1] == name)
        lines.append(f"| {name} | {counts['Đạt']}/{counts.total()} | {counts['Đang chạy']} | "
                     f"{counts['Không đạt']} | {counts['Bị chặn']} | {counts['Chưa chạy']} |")

    def table(heading, items):
        lines.extend(["", "## " + heading, ""])
        if not items:
            lines.append("Không có mục nào.")
            return
        lines.extend(["| Mã | Việc | Trạng thái | Ghi chú hoặc điều kiện hoàn tất |", "|---|---|---|---|"])
        for code, _, _, title, details, state, _, note in items:
            fields = [code, title, state, note or details]
            lines.append("| " + " | ".join(x.replace("|", r"\|").replace("\n", " ") for x in fields) + " |")

    table("Đang xử lý, chờ kiểm tra hoặc bị chặn",
          [r for r in rows if r[5] in {"Đang làm", "Đang chạy", "Bị chặn", "Không đạt", "Chờ kiểm tra"}])
    table("Lộ trình triển khai", [r for r in rows if r[1] == "Lộ trình"])
    table("Nền tảng đã hoàn tất", [r for r in rows if r[1] == "Nền tảng" and r[5] == "Đã xong"])
    lines.extend(["", END])
    return "\n".join(lines)


def render(rows):
    text = OVERVIEW.read_text(encoding="utf-8")
    if text.count(START) != 1 or text.count(END) != 1 or text.index(END) < text.index(START):
        raise ValueError("Kiểm tra hai mốc progress:start và progress:end ở PROGRESS.md")
    overview = text.split(START)[0] + markdown(rows) + text.split(END)[1]
    template = Path(__file__).with_suffix(".html").read_text(encoding="utf-8")
    if template.count("/*TASK_DATA*/") != 1:
        raise ValueError("Thiếu vị trí dữ liệu trong mẫu HTML")
    payload = json.dumps(rows, ensure_ascii=False, separators=(",", ":")).replace("<", r"\u003c")
    return {OVERVIEW: overview, PAGE: template.replace("/*TASK_DATA*/", payload)}


def save_csv(rows):
    buf = io.StringIO(newline="")
    writer = csv.writer(buf, lineterminator="\n")
    writer.writerows([HEADER, *rows])
    CSV.write_text(buf.getvalue(), encoding="utf-8-sig", newline="\n")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    commands = cli.add_subparsers(dest="command", required=True)
    commands.add_parser("build", help="Cập nhật báo cáo Markdown và HTML từ tasks.csv")
    commands.add_parser("check", help="Kiểm tra danh mục và hai báo cáo mà không ghi tệp")
    edit = commands.add_parser("set", help="Cập nhật một mã và tạo lại báo cáo")
    edit.add_argument("code")
    edit.add_argument("state", choices=sorted(set(WORK + TEST)))
    edit.add_argument("note")
    args = cli.parse_args()
    rows = read_rows()
    if args.command == "set":
        matches = [r for r in rows if r[0] == args.code]
        if len(matches) != 1:
            raise ValueError("Cần đúng một mục mang mã " + args.code)
        matches[0][5:] = [args.state, date.today().isoformat(), args.note.strip()]
    validate(rows)
    reports = render(rows)
    if args.command == "check":
        stale = [p.name for p, text in reports.items() if not p.exists() or p.read_text(encoding="utf-8") != text]
        if stale:
            raise ValueError("Chạy python scripts/progress.py build để cập nhật " + ", ".join(stale))
    else:
        if args.command == "set":
            save_csv(rows)
        for p, text in reports.items():
            if not p.exists() or p.read_text(encoding="utf-8") != text:
                p.write_text(text, encoding="utf-8", newline="\n")
    print(f"OK · {len(rows)} mục · {dict(Counter(r[5] for r in rows))}")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, OSError, KeyError) as error:
        raise SystemExit(str(error)) from error
