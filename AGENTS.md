# HireMind

## Bàn giao giữa các phiên

- Khi bắt đầu phiên, đọc [PROGRESS.md](PROGRESS.md) và mục mới nhất trong [nhật ký](docs/progress/LOG.md). Kiểm tra `git status -sb`, commit gần nhất và các mã liên quan trong [sổ công việc](docs/progress/tasks.csv). Tôn trọng yêu cầu mới của người dùng và giữ thay đổi chưa commit.
- Với công việc làm thay đổi tiến độ, ghi mã hiện có hoặc thêm mã theo [hướng dẫn](docs/progress/README.md). Cập nhật bằng `python -X utf8 scripts/progress.py set MÃ "TRẠNG THÁI" "GHI CHÚ"`. Chỉ đánh dấu **Đã xong** hoặc **Đạt** sau khi xác minh và ghi bằng chứng. Ghi phần còn dở hoặc nguyên nhân bị chặn nếu có.
- Trước khi kết thúc phiên có thay đổi, cập nhật phần bàn giao đầu PROGRESS.md và thêm mục mới nhất lên đầu nhật ký, nêu kết quả, lệnh đã chạy, phần chưa xong và bước tiếp theo. Không ghi bí mật hay dữ liệu cá nhân. Nếu chỉnh CSV trực tiếp, chạy `python -X utf8 scripts/progress.py build`. Xác minh bằng `python -X utf8 scripts/progress.py check`.
- Phiên chỉ hỏi đáp không cần sửa sổ. Đồ thị mô tả thiết kế. Thư mục khung, tệp đề xuất và dịch vụ healthy chưa đủ để xác nhận chức năng nghiệp vụ hoàn tất.

## Tra cứu thiết kế bằng Graphify

Dùng skill [graphify](.agents/skills/graphify/SKILL.md) và đồ thị sẵn có trong `graphify-out/` để tìm quan hệ nghiệp vụ. Chạy từ gốc dự án. Trên Windows có thể gọi CLI bằng `python -X utf8 -m graphify`.

- Tra một mã bằng `python -X utf8 -m graphify explain "CAN-114"`. Tìm quan hệ bằng `python -X utf8 -m graphify path "P38" "consent_grants"`.
- [Wiki](graphify-out/wiki/index.md) nhóm các chủ đề. Đối chiếu `source_file` và `source_location` với [tài liệu hiện hành](README.md), nhất là liên kết `INFERRED`.
- P38 áp dụng sáu mục đích AI theo System Design 01a §09. OpenAPI 01 là hợp đồng đề xuất.
- Khi tài liệu đầu vào thay đổi, chạy `python -X utf8 tools/graphify/build_docs.py` theo [hướng dẫn](tools/graphify/README.md). Lệnh `graphify update .` chỉ xử lý mã nguồn. Đồ thị hiện tại dành cho tài liệu thiết kế.
