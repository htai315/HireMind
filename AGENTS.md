# HireMind

## Tra cứu thiết kế bằng Graphify

Dùng skill [graphify](.agents/skills/graphify/SKILL.md) và đồ thị sẵn có trong `graphify-out/` để tìm quan hệ nghiệp vụ. Chạy từ gốc dự án. Trên Windows có thể gọi CLI bằng `python -X utf8 -m graphify`.

- Tra một mã bằng `python -X utf8 -m graphify explain "CAN-114"`. Tìm quan hệ bằng `python -X utf8 -m graphify path "P38" "consent_grants"`.
- [Wiki](graphify-out/wiki/index.md) nhóm các chủ đề. Đối chiếu `source_file` và `source_location` với [tài liệu hiện hành](README.md), nhất là liên kết `INFERRED`.
- P38 áp dụng sáu mục đích AI theo System Design 01a §09. OpenAPI 01 là hợp đồng đề xuất.
- Khi tài liệu đầu vào thay đổi, chạy `python -X utf8 tools/graphify/build_docs.py` theo [hướng dẫn](tools/graphify/README.md). Lệnh `graphify update .` chỉ xử lý mã nguồn. Đồ thị hiện tại dành cho tài liệu thiết kế.
