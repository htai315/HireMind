# Hợp đồng HireMind

- [API nghiệp vụ 01](../docs/HireMind_DB_02/HireMind_API_01.json) giữ nguyên 20 thao tác đề xuất và là nguồn duy nhất cho các thao tác này.
- [API vận hành của M0](openapi/public-api/health.yaml) mô tả điểm kiểm tra được triển khai riêng.
- [FastAPI nội bộ](openapi/internal-ai-api/openapi.json) được xuất từ ứng dụng Python. Từ gốc dự án, dùng Python của môi trường ai-service chạy `python tests/contracts/ai_openapi.py --write` sau khi sửa hợp đồng. Bỏ `--write` để so khớp.
- `events/` và `schemas/` dành cho sự kiện công khai và cấu trúc dữ liệu dùng chung khi các module nghiệp vụ được triển khai.
