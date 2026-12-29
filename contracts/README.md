# Hợp đồng HireMind

- [API tài khoản M1-02](../docs/m1/account.md) mô tả các đường dẫn Auth, cookie, quyền và lỗi.
- [API doanh nghiệp M1-03](../docs/m1/company.md) mô tả hồ sơ, quyền kiểm duyệt, chứng từ riêng và bàn giao.
- [API ứng viên M2-01 và AI-04](../docs/m2/README.md) mô tả hồ sơ, phiên bản CV, quyền đọc và đầu ra có nguồn.
- [API tin M2-02](../docs/m2/jobs.md) mô tả tìm việc công khai, bản nháp, phiên bản JD, duyệt và quản lý vòng đời tin.

- [API ứng tuyển M3-01](../docs/m3/README.md) mô tả xác nhận nộp, biên nhận, xem tệp và quyền AI theo đơn.
- [API xét hồ sơ M3-02](../docs/m3/ats.md) mô tả phiên bản đơn, rút và nộp lại, thay CV, xử lý JD mới và tài liệu riêng.
- [API đối chiếu M4](../docs/m4/README.md) mô tả quyền đọc nguồn, phiên bản CV/JD, embedding nội bộ và thu hồi theo tác vụ.
- [API tìm việc M5](../docs/m5/README.md) mô tả bộ lọc, thứ tự kết quả, gợi ý theo quyền và cấu hình mMARCO.
- [API phỏng vấn M6](../docs/m6/README.md) mô tả lịch theo đơn, đề nghị đổi giờ, mốc nhắc và kết quả từng vòng.
- [API Offer và thông báo M6](../docs/m6/offers.md) mô tả bản nháp, phát hành, hủy sau nhận lời, hộp thư và SSE.

- [API nghiệp vụ 01](../docs/HireMind_DB_02/HireMind_API_01.json) giữ nguyên 20 thao tác đề xuất và là nguồn duy nhất cho các thao tác này.
- [API vận hành của M0](openapi/public-api/health.yaml) mô tả điểm kiểm tra được triển khai riêng.
- [FastAPI nội bộ](openapi/internal-ai-api/openapi.json) được xuất từ ứng dụng Python. Từ gốc dự án, dùng Python của môi trường ai-service chạy `python tests/contracts/ai_openapi.py --write` sau khi sửa hợp đồng. Bỏ `--write` để so khớp.
- `events/` và `schemas/` dành cho sự kiện công khai và cấu trúc dữ liệu dùng chung khi các module nghiệp vụ được triển khai.
