# Đồ thị tài liệu HireMind

Mở [graph.html](../../graphify-out/graph.html) trong trình duyệt. Thử tìm `CAN-071`, chọn kết quả, rồi chọn `command_receipts` trong danh sách bên phải. Nét đứt biểu thị liên kết suy luận. Di chuột lên cạnh để xem loại quan hệ.

Đọc [báo cáo](../../graphify-out/GRAPH_REPORT.md) hoặc [wiki theo chủ đề](../../graphify-out/wiki/index.md). [Graph JSON](../../graphify-out/graph.json) chứa mã định danh, vị trí nguồn, dữ liệu bảng và hợp đồng API. Đồ thị có nội dung trích từ tài liệu của dự án nên cần giữ cùng phạm vi chia sẻ với tài liệu.

## Tra cứu bằng PowerShell

Chạy tại thư mục gốc HireMind. Máy hiện tại đã có Graphify 0.9.97 trong môi trường Python. Skill cài ở [`.agents/skills/graphify`](../../.agents/skills/graphify/SKILL.md) bằng `python -m graphify install --platform agents --project`.

```powershell
$env:GRAPHIFY_QUERY_LOG_DISABLE = '1'
python -X utf8 -m graphify explain "CAN-114"
python -X utf8 -m graphify path "P38" "consent_grants"
python -X utf8 -m graphify path "T08" "applications"
python -X utf8 -m graphify explain "submitApplication"
python -X utf8 -m graphify query "CV_JD_MATCHING" --budget 1600
```

Dùng `explain` cho một mã cụ thể. Lệnh `query` tìm rộng và có thể trả về những mã khác cùng phần số. Dòng biến môi trường tắt nhật ký truy vấn cho phiên PowerShell hiện tại.

## Dựng lại sau khi chỉnh sửa tài liệu

```powershell
python -X utf8 tools/graphify/build_docs.py
```

Bộ đọc sử dụng Graphify 0.9.97 (gói `graphifyy`), python-docx 1.2.0, openpyxl 3.1.5 và NetworkX 3.5. Quá trình chạy tại chỗ, không cần khóa API. Tệp HTML nhúng [vis-network 9.1.6](vendor/NOTICE), được đối chiếu với mã băm của trình xuất Graphify. Các tệp trong `graphify-out/wiki/` do Graphify quản lý và có thể được thay thế khi dựng lại.

- Đọc ba bản Word, Excel, OpenAPI JSON, tài liệu Markdown về Spring Boot và hai sơ đồ Draw.io dạng XML chưa nén. Bốn bản PDF cùng nội dung được bỏ qua. Các tệp khác không tự động tham gia.
- Đọc dữ liệu theo số mục và mã nghiệp vụ. Giữ chi tiết cột, khóa ngoại, ràng buộc và chỉ mục trong từng nút bảng. Khi nhiều quan hệ nối cùng một cặp nút, xem thêm thuộc tính `also`. Đồ thị cho phép truy vấn hai chiều. Thuộc tính `_src` và `_tgt` giữ hướng gốc.
- `EXTRACTED` có căn cứ trực tiếp trong tài liệu. `INFERRED` là liên hệ theo nội dung, gồm ánh xạ từ API tới mã thao tác trong `ACTION_MAP`. Các điểm tin cậy này được đặt khi lập ánh xạ, không phải xác suất đo được.
- Quy trình dành cho Final v1.1, System Design 01a, DB 02 và API 01. Khi đổi phiên bản, rà soát tên tệp, mục, số lượng dự kiến trong `check()`, ánh xạ chủ đề và mã API. Tránh dùng `graphify update .` để dựng lại tài liệu vì lệnh này chỉ quét mã nguồn.
