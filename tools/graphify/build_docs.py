"""Build the HireMind design graph locally. Run from D:/HireMind with Python 3.11+."""
import base64
import hashlib
import json
import re
from collections import Counter, defaultdict
from pathlib import Path
from xml.etree import ElementTree

import docx
import networkx as nx
import openpyxl
from docx.table import Table
from docx.text.paragraph import Paragraph
from graphify.analyze import god_nodes, suggest_questions, surprising_connections
from graphify.build import build_from_json
from graphify.cluster import cluster, score_all
from graphify.detect import save_manifest
from graphify.export import to_html, to_json
from graphify.report import generate
from graphify.wiki import to_wiki

OUT = Path("graphify-out")
HERE = Path(__file__).resolve().parent
DOCS = Path("docs")
SOURCES = {}
nodes, links = {}, {}
word_count = 0


def source(filename):
    p, = DOCS.rglob(filename)
    SOURCES[filename] = p.as_posix()
    return p.as_posix()


def clean(s):
    return " ".join(str(s or "").split())


def node(key, label, kind, file, location, detail="", **attrs):
    if key in nodes:
        raise ValueError(f"Duplicate id {key}")
    nodes[key] = dict(id=key, label=clean(label), kind=kind, file_type="document",
                      source_file=file, source_location=str(location),
                      description=clean(detail), **attrs)
    return key


def edge(a, b, relation, file=None, location=None, score=1.0):
    # Graphify uses a simple graph. Keep parallel references with their own provenance.
    if a == b:
        return
    evidence = dict(source=a, target=b, relation=relation,
                    source_file=file or nodes[a]["source_file"],
                    source_location=str(location or nodes[a]["source_location"]),
                    confidence="EXTRACTED" if score == 1 else "INFERRED",
                    confidence_score=score, weight=score)
    key = tuple(sorted((a, b)))
    if key not in links:
        links[key] = evidence
    else:
        current = links[key]
        if score > current["confidence_score"]:
            current, links[key] = evidence, {**evidence, "also": [links[key]]}
        elif evidence != {k: v for k, v in current.items() if k != "also"}:
            if evidence not in current.setdefault("also", []):
                current["also"].append(evidence)


def sections(path):
    """Preserve the order of paragraphs and tables and use the printed section numbers."""
    title = ""
    paragraphs, rows = [], []
    for block in docx.Document(path).iter_inner_content():
        if isinstance(block, Table):
            rows.extend([[clean(c.text) for c in r.cells] for r in block.rows[1:]])
        elif isinstance(block, Paragraph) and block.style.name == "Heading 1":
            header = paragraphs.pop()
            if title:
                yield number, title, header_text, paragraphs, rows
            number = int(header.split("/")[0])
            header_text, title, paragraphs, rows = header, clean(block.text), [], []
        elif block.text.strip():
            paragraphs.append(clean(block.text))
    yield number, title, header_text, paragraphs, rows


def read_word():
    global word_count
    for tag, name in (("SYS", "System_Design"), ("DB", "Database_Design"), ("F", "Final_v1.1")):
        file = source(f"HireMind_{name}.docx")
        for i, title, header, paragraphs, rows in sections(file):
            key = f"{tag}{i:02}"
            where = f"§{i:02}"
            body = " ".join([header, *paragraphs, *(" ".join(r) for r in rows)])
            word_count += len(body.split())
            if key == "F38":
                title += " (đã thay bằng System Design 01a §09)"
            node(key, f"{tag} §{i:02} · {title}", "section", file, where,
                 " ".join([header, *paragraphs]), rows=rows)
            for n, row in enumerate(rows, 1):
                code, *fields = row
                loc = f"{where} · {code}"
                detail = " · ".join(fields)
                if tag == "F" and i >= 51:
                    if re.fullmatch(r"S\d\d", code):
                        node(code, f"{code} · {fields[1]}", "screen", file, loc, detail)
                    elif re.fullmatch(r"(?:GUE|CAN|REC|ADM)-\d+", code):
                        node(code, f"{code} · {fields[0]}", "action", file, loc, detail,
                             stage=fields[1], screens=fields[2])
                    elif re.fullmatch(r"T\d\d", code):
                        node(code, f"{code} · {fields[0]}", "test", file, loc, detail,
                             expected=fields[1])
                        edge(code, fields[2], "tests")
                    elif re.fullmatch(r"[DP]\d+", code):
                        rule = fields[1] if code.startswith("D") else fields[0]
                        if code == "P38":
                            rule = "Sáu mục đích AI theo System Design 01a §09"
                            detail = rule + ". Bản cũ đã thay thế · " + detail
                        node(code, f"{code} · {rule}", "decision", file, loc, detail)
                    elif 81 <= i <= 86:
                        code = node(f"{key}_transition_{n}", f"{row[0]} → {row[2]} · {row[1]}",
                                    "transition", file, f"{where} · {n}", " · ".join(row))
                    else:
                        raise ValueError((key, row))
                    edge(code, key, "listed_in")
                elif tag == "SYS" and 4 <= i <= 6:
                    mod = code.split()[1]
                    node(mod, f"{mod} · module {code.split()[0]}", "module", file, loc, detail)
                    edge(mod, key, "specified_in")
                elif key == "SYS09":
                    node(code, code, "ai_purpose", file, loc, detail)
                    edge(code, key, "defined_in")
                    edge("P38", code, "permits_choice_of", file, loc)
                elif key == "DB08":
                    edge(key, code, "limits_scope_of", file, loc)
                elif key == "SYS20":
                    test = code.split()[0]
                    node(test, f"{test} · {fields[0]}", "design_test", file, loc, detail)
                    edge(test, key, "listed_in")
    for a, b in (("SYS09", "P38"), ("SYS09", "F38")):
        edge(a, b, "supersedes", location="§09")
    edge("SYS09", "CAN-114", "clarifies", score=0.96)


def dictionary():
    global word_count
    file = source("HireMind_Data_Dictionary.xlsx")
    book = openpyxl.load_workbook(file, read_only=True, data_only=True)
    sheets = {s.title: list(s.values)[3:] for s in book}
    book.close()
    word_count += sum(len(clean(v).split()) for sheet in sheets.values() for row in sheet for v in row)
    for num, name, *_ in sheets["Tra cứu"]:
        node("erd"+num, f"ERD {num} · {name}", "data_group", file, "Tra cứu · "+num)
    for i, (num, name, owner, purpose, count, *rules) in enumerate(sheets["Bảng"], 4):
        if owner == "Infra" and owner not in nodes:
            node(owner, "Infra · hạ tầng dùng chung", "infrastructure", file, f"Bảng!{i}")
        node(name, name, "table", file, f"Bảng!{i}", purpose, owner=owner, columns=[],
             constraints=[], indexes=[], foreign_keys=[], rules=rules, column_count=count)
        edge(name, owner, "owned_by")
        edge(name, "erd"+num[:2], "belongs_to")
    for sheet, field in (("Cột", "columns"), ("Ràng buộc", "constraints"), ("Chỉ mục", "indexes")):
        for i, (_, name, *values) in enumerate(sheets[sheet], 4):
            nodes[name][field].append([i, *values])
    for i, (_, name, cols, parent, pk, *rules) in enumerate(sheets["Liên kết"], 4):
        nodes[name]["foreign_keys"].append([i, cols, parent, pk, *rules])
        edge(name, parent, "foreign_key_to", file, f"Liên kết!{i} · {cols} → {pk}")
    for i, (_, name, left, right, keys, note) in enumerate(sheets["Nhiều nhiều"], 4):
        for other in (left, right):
            edge(name, other, "joins", file, f"Nhiều nhiều!{i} · {keys} · {note}")
    for i, (code, name, stage, screens, _, tables, scope) in enumerate(sheets["Chức năng"], 4):
        item = nodes[code]
        if (item["label"], item["stage"], item["screens"]) != (f"{code} · {name}", stage, screens):
            raise ValueError(f"Word/Excel mismatch for {code}")
        item["scope"] = scope
        for table in tables.split(", "):
            if table != "—":
                edge(code, table, "uses_table", file, f"Chức năng!{i}")
    for i, (topic, tables, rule, check) in enumerate(sheets["DB 02"], 4):
        key = node(f"guard_{i}", f"{topic} · {tables}", "db_rule", file, f"DB 02!{i}", rule, check=check)
        for ref in tables.split(", "):
            edge(key, ref.split(".")[0], "constrains")
        edge(key, "DB11", "related_to", score=0.83)
    if set(row[0] for row in sheets["Chức năng"]) != ids("action"):
        raise ValueError("Incomplete action crosswalk")


def ids(kind):
    return {key for key, value in nodes.items() if value["kind"] == kind}


# The API spec has no business codes. These reviewed mappings are inferences.
ACTION_MAP = {
    "addVersion": "CAN-019", "publishJob": "ADM-022", "pauseJob": "REC-052",
    "resumeJob": "REC-053", "approveExtension": "ADM-023", "restrictJob": "ADM-024",
    "submitApplication": "CAN-071", "replaceResume": "CAN-120", "getApplication": "CAN-074",
    "withdrawApplication": "CAN-077", "grantMatch": "CAN-114", "revokeMatch": "CAN-114",
    "createMatch": "CAN-055 CAN-056", "getAnalysis": "CAN-060", "sendOffer": "REC-113",
    "respondOffer": "CAN-091 CAN-092", "revokeOffer": "REC-115",
    "cancelAfterAcceptance": "CAN-122 REC-139", "respondCancellation": "CAN-122 REC-139",
    "confirmHire": "REC-119",
}


def backend():
    global word_count
    md = source("Backend_Spring_Boot_01.md")
    text = Path(md).read_text(encoding="utf8")
    word_count += len(text.split())
    routes = {}
    for i, line in enumerate(text.splitlines(), 1):
        if line.startswith("## "):
            key = node(f"backend{len(ids('backend'))+1}", "Spring Boot · "+line[3:], "backend", md, f"L{i}")
        elif line.startswith("| ") and re.search(r"(POST|GET) /", line):
            mod, route, _ = line.strip("|").split("|")
            routes[route.strip().strip(chr(96))] = (mod.strip(), f"L{i}")
        elif line.strip() and ids("backend"):
            nodes[key]["description"] += " " + clean(line)
    file = source("HireMind_API_01.json")
    raw = Path(file).read_text(encoding="utf-8-sig")
    word_count += len(raw.split())
    spec = json.loads(raw)
    prefix = spec["servers"][0]["url"]
    for group, entries in spec["components"].items():
        for name, schema in entries.items():
            ref = f"#/components/{group}/{name}"
            kind = "schema" if group == "schemas" else "api_control"
            node(ref, f"API · {schema.get('name', name)}", kind, file, ref,
                 schema.get("description", ""), schema=schema)
    for ref in sorted(ids("schema") | ids("api_control")):
        for dep in sorted(set(re.findall(r'"\$ref": "([^"]+)"', json.dumps(nodes[ref]["schema"])))):
            edge(ref, dep, "references")
    for path, item in spec["paths"].items():
        for method, op in item.items():
            if method not in {"get", "post", "put", "patch", "delete"}:
                continue
            key = op["operationId"]
            route = method.upper()+" "+path
            owner, line = routes.pop(route)
            if owner not in op["tags"]:
                raise ValueError(f"Check API ownership {route}")
            node(key, f"{key} · {route} · {op['summary']}", "endpoint", file, route,
                 op.get("description", ""), url=prefix+path, contract=op)
            edge(key, owner, "exposed_by", md, line)
            edge(key, "backend6", "documented_in", md, line)
            for dep in sorted(set(re.findall(r'"\$ref": "([^"]+)"', json.dumps(op)))):
                edge(key, dep, "references")
            for auth in op.get("security", spec["security"]):
                for scheme in auth:
                    edge(key, "#/components/securitySchemes/"+scheme, "requires")
            for action in ACTION_MAP[key].split():
                edge(key, action, "supports", score=0.88)
            if key in {"grantMatch", "revokeMatch", "createMatch", "getAnalysis"}:
                edge(key, "CV_JD_MATCHING", "related_to", score=0.93)
    if routes or set(ACTION_MAP) != ids("endpoint"):
        raise ValueError(f"Check API crosswalk {routes}")


def diagrams():
    global word_count
    for kind in ("ERD", "Architecture"):
        file = source(f"HireMind_{kind}.drawio")
        for page in ElementTree.parse(file).findall("diagram"):
            pid, name = page.get("id"), clean(page.get("name"))
            cells = page.findall(".//mxCell")
            if not cells:
                raise ValueError(f"Expected uncompressed Draw.io page {name}")
            labels = {v.get("id"): clean(v.get("value")) for v in cells if v.get("vertex")}
            word_count += sum(len(v.split()) for v in labels.values())
            arrows = [(v.get("source"), v.get("target")) for v in cells if v.get("edge") and v.get("source") and v.get("target")]
            if kind == "ERD":
                num = int(name[:2])
                if num <= 13:
                    for table in sorted(ids("table").intersection(labels)):
                        edge(table, f"erd{num:02}", "shown_in", file, name)
                elif num == 14:
                    for a, b in arrows:
                        edge(f"erd{int(a[1:]):02}", f"erd{int(b[1:]):02}", "group_fk_to", file, name)
                elif num == 15:
                    if not ids("table").issubset(labels):
                        raise ValueError("Check ERD against the data dictionary")
                    for a, b in arrows:
                        edge(a, b, "diagram_fk_to", file, name)
                continue
            node(pid, name, "diagram", file, name)
            edge(pid, {"HM1":"SYS02", "HM2":"SYS03", "HM3":"SYS14"}[pid], "illustrates", score=0.93)
            steps = []
            for cid, label in labels.items():
                if not label:
                    continue
                key = node(pid+"_"+cid, label, "component", file, name+" · "+cid)
                edge(key, pid, "appears_in")
                if pid == "HM2":
                    for mod in sorted(ids("module")):
                        if re.search(r"\b"+mod+r"\b", label):
                            edge(key, mod, "groups")
                if pid == "HM3" and label.split()[0].isdigit():
                    steps.append((int(label.split()[0]), key))
            for a, b in arrows:
                edge(pid+"_"+a, pid+"_"+b, "diagram_link", file, name)
            for (_, a), (_, b) in zip(sorted(steps), sorted(steps)[1:]):
                edge(a, b, "next_step")


# Match S11–12 or P51–P54. Avoid artificially linking broad index ranges.
CODE = re.compile(r"\b(GUE-|REC-|CAN-|ADM-|KT|[DSPT])(\d{2,3})(?:[–—-](?:\1)?(\d{2,3}))?\b")


def connect():
    tables = ids("table")
    for key, item in nodes.items():
        kind = item["kind"]
        if kind in {"table", "data_group", "component", "schema", "api_control"}:
            continue
        text = item["description"]
        if kind == "design_test":
            text += " "+item["source_location"]
        if kind == "section":
            if key.startswith("F") and int(key[1:]) > 50:
                continue
            text += " " + " ".join(" ".join(row) for row in item["rows"])
        for prefix, start, stop in CODE.findall(text):
            a, b = int(start), int(stop or start)
            if b-a > 20:
                continue
            for i in range(a, b+1):
                code = prefix+str(i).zfill(len(start))
                if code in nodes and (kind != "test" or nodes[code]["kind"] != "action"):
                    edge(key, code, "shown_on" if kind == "action" and prefix == "S" else "references")
        for table in sorted(tables.intersection(re.findall(r"\b[a-z][a-z_]+\b", text))):
            edge(key, table, "mentions")
        if kind == "decision":
            for n in re.findall(r"\b[Mm]ục (\d{1,2})\b", text):
                if "F"+n.zfill(2) in nodes:
                    edge(key, "F"+n.zfill(2), "references")
        if kind == "transition":
            subject = text.split(" · ")[0]
            owner = {"Đơn":"applications", "Lịch":"interview_schedules", "Offer":"offers",
                     "Doanh nghiệp":"companies", "JD":"job_versions", "Tin":"jobs",
                     "Đổi giờ":"reschedule_requests", "Bổ sung":"document_requests",
                     "Hủy sau nhận":"offer_cancellation_requests"}.get(subject)
            if owner:
                edge(key, owner, "state_of", score=0.9)
    for num, *_ in nodes["DB02"]["rows"]:
        edge("DB02", "erd"+num, "describes")
    # Named business themes span several registers, e.g. D47–D58.
    for section in range(95, 105):
        for code, category, _ in nodes[f"F{section}"]["rows"]:
            group = "topic_"+category.replace(" ", "_")
            if group not in nodes:
                node(group, category, "topic", nodes[code]["source_file"], nodes[code]["source_location"])
            edge(code, group, "classified_as")
    # Topical links reviewed against Final v1.1, System Design 01a and DB 02.
    topics = {
        "topic_Nền_tảng":"F01", "topic_Khách":"F06", "topic_Hồ_sơ_và_CV":"Resume Candidate",
        "topic_Phân_tích_CV":"AI", "topic_Tìm_việc":"Search", "topic_Đối_chiếu":"CV_JD_MATCHING",
        "topic_Ứng_tuyển":"Application", "topic_Phỏng_vấn_và_đề_nghị":"Interview Offer",
        "topic_Thông_báo":"Notification", "topic_Trợ_lý_nghề_nghiệp":"F26",
        "topic_Doanh_nghiệp":"Company", "topic_Tin_tuyển_dụng":"Job", "topic_AI_cho_JD":"Job AI",
        "F01":"F02 F03 F04 F23", "F02":"F36 F50", "F03":"F25 F26",
        "F04":"Application F10", "F05":"Auth User", "F06":"Search Candidate",
        "F07":"Resume Storage", "F08":"Search", "F09":"CV_JD_MATCHING",
        "F10":"CAN-071", "F11":"Recruiter Company", "F12":"Job",
        "F13":"Application", "F14":"RECRUITER_ANALYSIS", "F15":"Interview", "F16":"Offer",
        "F17":"applications", "F18":"Analytics Notification", "F19":"Moderation",
        "F20":"Audit", "F21":"SYS14 SYS15 Search", "F22":"MODEL_EVALUATION",
        "F23":"SYS02 SYS03", "F24":"F04 F34", "F25":"F35 SYS21", "F26":"F25",
        "F27":"F28 DB01", "F28":"DB02", "F29":"resume_versions job_versions",
        "F30":"SYS07 command_receipts", "F31":"DB10", "F32":"SYS17", "F33":"findings citations",
        "F34":"SYS20", "F35":"F50", "F36":"F37", "F37":"Candidate", "F39":"Skill",
        "F40":"requirements", "F41":"career_goals", "F42":"SYS10", "F43":"document_requests",
        "F44":"Interview", "F45":"SYS12", "F46":"SYS13", "F47":"job_salaries",
        "F48":"restrictions", "F49":"Analytics Search", "F50":"SYS21",
        "SYS01":"SYS02 SYS03", "SYS02":"HM1_3", "SYS03":"backend1", "SYS07":"submitApplication",
        "SYS08":"outbox_events", "SYS09":"Consent", "SYS10":"job_versions", "SYS11":"Interview",
        "SYS12":"offer_cancellation_requests", "SYS13":"handovers", "SYS14":"AI HM3",
        "SYS15":"Search source_chunks", "SYS16":"Storage", "SYS17":"backend6",
        "SYS18":"backend4", "SYS19":"HM1", "SYS21":"DB14",
        "DB01":"applications", "DB03":"backend4", "DB04":"Resume", "DB05":"job_search_documents",
        "DB06":"application_snapshots", "DB07":"Interview Offer", "DB08":"SYS09",
        "DB09":"outbox_deliveries", "DB10":"applications", "DB12":"DB11",
        "DB13":"backend3", "DB14":"backend5", "backend1":"Application",
        "backend2":"submitApplication applications", "backend3":"Offer publishJob",
        "backend4":"command_receipts", "backend5":"SYS03", "HM3":"CV_JD_MATCHING",
    }
    for key, refs in topics.items():
        for ref in refs.split():
            if tuple(sorted((key, ref))) not in links:
                edge(key, ref, "related_to", score=0.84)


def build():
    read_word()
    dictionary()
    backend()
    diagrams()
    connect()
    unknown = {x for pair in links for x in pair if x not in nodes}
    if unknown:
        raise ValueError(f"Missing targets {unknown}")
    graph = build_from_json(dict(nodes=list(nodes.values()), edges=list(links.values())),
                            root=".", dedup=False)
    if set(graph) != set(nodes) or graph.number_of_edges() != len(links):
        raise ValueError("Unexpected Graphify normalization. Check input IDs.")
    return graph


# Name a community by a recognizable anchor rather than its numeric cluster ID.
NAMES = {
    "S02":"Tìm việc và màn hình công khai", "applications":"Đơn ứng tuyển và ATS",
    "companies":"Doanh nghiệp và tư cách tuyển dụng", "interview_schedules":"Phỏng vấn và lịch hẹn",
    "ai_tasks":"Phân tích CV và bằng chứng", "notifications":"Thông báo và kiểm duyệt",
    "job_versions":"Tin tuyển dụng và phiên bản JD", "F35":"Bàn giao và kiểm thử tin tuyển dụng",
    "users":"Tài khoản, tệp và liên kết dữ liệu", "backend6":"Hợp đồng OpenAPI 01",
    "skills":"Kỹ năng và dữ liệu danh mục", "F98":"Quy tắc tìm việc và đối chiếu",
    "F63":"Tính năng bổ sung cho ứng viên", "P38":"Quyền AI theo mục đích",
    "F95":"Nền tảng và khách truy cập", "F100":"Vòng đời đơn và đề nghị",
    "SYS20":"Kiểm tra thiết kế và hồi quy", "P52":"Ứng tuyển và hủy sau chấp nhận",
    "F96":"Quy tắc hồ sơ và CV", "F108":"Vận hành và đánh giá AI",
    "P54":"Phạm vi truy cập và kiểm duyệt", "HM3":"Trình tự đối chiếu CV và JD",
    "F50":"Mốc triển khai và kiểm thử", "F102":"Quy tắc doanh nghiệp",
    "F104":"RAG và tạo JD", "HM1":"Kiến trúc hệ thống", "F101":"Trợ lý nghề nghiệp",
    "HM2":"Kiến trúc module", "F01":"Phạm vi HireMind",
}


def check(g):
    counts = Counter(item["kind"] for item in nodes.values())
    expected = dict(endpoint=20, action=349, table=98, module=19, ai_purpose=6,
                    decision=208, test=80, design_test=10, screen=36, schema=29)
    if any(counts[k] != n for k, n in expected.items()) or not nx.is_connected(g):
        raise ValueError(f"Check design coverage and disconnected nodes {counts}")
    if sum(i.get("stage") == "MVP" for i in nodes.values()) != 312:
        raise ValueError("Review MVP scope")
    if any(len(nodes[n]["columns"]) != nodes[n]["column_count"] for n in ids("table")):
        raise ValueError("Check column counts")
    if not ids("ai_purpose").issubset(g["P38"]) or not ids("ai_purpose").issubset(g["SYS09"]):
        raise ValueError("Check P38 against System Design 01a §09")
    for path in ("P38 CAN-114 consent_grants", "T54 CAN-114 T77", "T08 CAN-071 applications",
                 "submitApplication CAN-071 command_receipts", "grantMatch CV_JD_MATCHING SYS09"):
        if not nx.is_path(g, path.split()):
            raise ValueError(path)


def offline_html(g, communities, labels):
    path = OUT / "graph.html"
    to_html(g, communities, str(path), community_labels=labels)
    html = path.read_text(encoding="utf8")
    # Keep Graphify's integrity check when embedding its exact pinned JS offline.
    bundle = (HERE / "vendor/vis-network.min.js").read_bytes()
    digest = base64.b64encode(hashlib.sha384(bundle).digest()).decode()
    tag = re.search(r'<script src="https://unpkg.com/vis-network@[^>]+></script>', html)
    if not tag or "sha384-"+digest not in tag[0]:
        raise ValueError("Review Graphify's pinned vis-network version")
    js = bundle.decode().split("//# sourceMappingURL=")[0]
    html = html.replace(tag[0], "<script>\n"+js+"\n</script>")
    # Add exact ID lookup and show the most useful evidence in the native side panel.
    details = {}
    for k, item in nodes.items():
        summary = item.get("expected", item["description"])
        if k == "P38":
            summary = "System Design 01a §09 thay thế Final §38. " + ", ".join(sorted(ids("ai_purpose")))
        if item["kind"] == "table":
            summary += " · " + ", ".join(c[1] for c in item["columns"])
        details[k] = item["source_location"]+" · "+summary[:500]
    data = json.dumps(details, ensure_ascii=True).replace("<", r"\u003c")
    html = html.replace("const RAW_NODES =", "const EVIDENCE = "+data+";\nconst RAW_NODES =", 1)
    html = html.replace("const matches = RAW_NODES.filter(n => n.label.toLowerCase().includes(q))",
                        "const matches = RAW_NODES.filter(n => n.label.toLowerCase().includes(q) || "
                        "n.id.toLowerCase() === q).sort((a,b) => Number(b.id.toLowerCase() === q) - "
                        "Number(a.id.toLowerCase() === q))")
    html = html.replace("document.getElementById('info-content').innerHTML = html;",
                        """const info = document.getElementById('info-content');
  info.innerHTML = html;
  const evidence = document.createElement('div');
  evidence.className = 'field';
  evidence.style.overflowWrap = 'anywhere';
  evidence.textContent = EVIDENCE[nodeId];
  info.insertBefore(evidence, info.children[1]);""")
    path.write_text(html, encoding="utf8")


def export(g):
    communities = cluster(g)
    labels = {i: next((name for k, name in NAMES.items() if k in group),
                      nodes[max(group, key=g.degree)]["label"][:48])
              for i, group in communities.items()}
    scores = score_all(g, communities)
    hubs = god_nodes(g)
    files = {"document": list(SOURCES.values())}
    detection = dict(total_files=len(SOURCES), total_words=word_count, files=files)
    report = generate(g, communities, scores, labels, hubs, surprising_connections(g, communities),
                      detection, dict(input=0, output=0), "docs",
                      suggested_questions=suggest_questions(g, communities, labels))
    totals = Counter(e["confidence"] for _, _, e in g.edges(data=True))
    intro = f"""# HireMind · Tài liệu thiết kế

[Đồ thị ngoại tuyến](graph.html) · [Wiki](wiki/index.md) · [Nguồn](../README.md) · [Dựng lại](../tools/graphify/README.md)

- {len(g):,} nút, {g.number_of_edges():,} liên kết, {len(communities)} cộng đồng. Đồ thị vô hướng phục vụ tra cứu.
- {totals['EXTRACTED']:,} liên kết trích trực tiếp và {totals['INFERRED']:,} liên kết suy luận. Đối chiếu nguồn trước khi áp dụng các liên kết suy luận.
- 349 thao tác (312 MVP), 208 quyết định, 36 màn hình, 80 ca nghiệm thu và 10 ca kiểm tra thiết kế.
- 19 module, 98 bảng, 864 cột và 221 dòng mô tả khóa ngoại. API 01 đề xuất 20 thao tác.
- **P38** áp dụng sáu mục đích AI theo System Design 01a §09. Quy định này thay cho Final v1.1 §38.
- F là Final v1.1, SYS là System Design 01a, DB là Database Design 02. Đọc các bản chỉnh sửa, bỏ qua bốn bản PDF trùng nguồn.
- Dựng cục bộ bằng Graphify và bộ đọc định dạng của HireMind. Không gọi API mô hình.

## Đường dẫn nên thử

- P38 → CAN-114 → consent_grants. Xem thêm T54, T77, CV_JD_MATCHING.
- T08 → CAN-071 → applications. Xem thêm command_receipts và submitApplication.
- Các liên kết từ operationId đến mã thao tác là suy luận theo mô tả nghiệp vụ.

"""
    OUT.mkdir(exist_ok=True)
    if not to_json(g, communities, str(OUT/"graph.json"), community_labels=labels):
        raise ValueError("Graphify refused a smaller graph. Check source coverage.")
    (OUT/"GRAPH_REPORT.md").write_text(intro+report, encoding="utf8")
    (OUT/".graphify_labels.json").write_text(json.dumps(labels, ensure_ascii=False, indent=2), encoding="utf8")
    offline_html(g, communities, labels)
    to_wiki(g, communities, OUT/"wiki", labels, scores, hubs)
    save_manifest(files, str(OUT/"manifest.json"), root=Path.cwd())
    print(f"{len(g)} nodes, {g.number_of_edges()} edges, {len(communities)} communities", totals)
    print("Sources", sorted(SOURCES))


if __name__ == "__main__":
    graph = build()
    check(graph)
    export(graph)
