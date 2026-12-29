# Bộ dữ liệu M0 · Chỉ dùng để thử

[Hướng dẫn diễn tập](../../../docs/m0/README.md) · [Dữ liệu chuẩn](scenario.json) · [Trình kiểm tra](../../../scripts/seed/m0.py)

Mọi danh tính, địa chỉ miền .test và nội dung tệp đều là giả lập. Giữ `synthetic=true` và `use=TEST_ONLY`. Theo P24 và P31, tách bộ kiểm tra này khỏi dữ liệu huấn luyện, chỉnh mô hình và dữ liệu thật. Đồng hồ bắt đầu ngày 28/12/2026 lúc 09 giờ tại Việt Nam. Mỗi lượt chạy dùng cùng giá trị để kết quả lặp lại được.

## Khôi phục từ thư mục gốc

```powershell
python -B -X utf8 scripts/seed/m0.py check
python -B -X utf8 scripts/seed/m0.py reset
python -B -X utf8 -m unittest discover -s tests/m0 -v
```

`check` xác minh danh tính, chủ sở hữu, phiên bản, sáu quyền, nguồn bằng chứng, mã băm SHA-256 của cả hai tệp và văn bản DOCX. Tệp PDF được kiểm tra bằng mã băm của bản đã đọc lại. `reset` chạy kiểm tra trước rồi thay đúng ba tệp trong `tests/fixtures/.runtime/m0/`. Các tệp khác giữ nguyên. Thư mục đích đã loại khỏi Git và Graphify. Lệnh không ghi PostgreSQL hoặc MinIO.

Trang `/demo/` đọc JSON chuẩn lúc xây dựng. Nút **Làm lại** đặt lại trạng thái trong tab. Sửa bản sao trong `.runtime` chỉ ảnh hưởng bài thử dùng bản sao. Khi thay đổi dữ liệu chuẩn, đọc lại cả tệp, đối chiếu câu nguồn, cập nhật mã băm trong JSON, chạy lại kiểm thử và dựng lại web.

## Chủ sở hữu và phạm vi

| Dữ liệu | Chủ thể và cách dùng |
|---|---|
| C01 · An | Hồ sơ cá nhân, lựa chọn tìm việc, kỹ năng tự khai, CV và quyền AI của An. |
| Công ty A · Lan | Lan quản lý tin JOB-042 và các đơn được giao. Ghi chú thuộc công ty theo đơn, chỉ người có quyền mới đọc được. |
| Công ty B · repB | Đối chứng chéo công ty. Không có phân công trên JOB-042. |
| Minh | Được giao xác minh công ty, duyệt tin và hạn chế tin. Không chọn ứng viên. |
| Khách | Không có tài khoản. Chỉ thấy tin được phép công khai. |
| [CV v2](CV-017-v2.pdf) và [CV v3](CV-017-v3.docx) | Cùng CV-017 của An. Đoạn 04 trang 2 PDF chứa SLAS và pgvector. DOCX dùng mã đoạn riêng, Docker Compose xuất hiện ở `cv3-s04`. |
| JOB-042 | V1 mâu thuẫn bị trả, v2 đã duyệt, v3 bổ sung ưu tiên. V4 trong `examples.optionalRevision` là tình huống mở rộng. Các nhãn trạng thái JSON dùng cho diễn tập. Xem thiết kế DB khi tạo enum. |
| HM-017 và HM-025 | Hai ví dụ thuộc C01 và A. Lúc khởi tạo chưa nộp. Mỗi lần xác nhận giữ riêng mã đơn, liên hệ và cặp phiên bản. |
| Tin A–D trong `searchExamples` | Bốn trường hợp kiểm tra bộ lọc. C và D chỉ là dòng minh họa, không phải tài khoản mới. |
| Kết quả J1–J6 | Kết quả riêng của An cho CV v2 và JD v3. J1 dùng tiêu chí của An, J2 dùng nội dung tin. Các câu trong CV có định danh theo phiên bản. |

Các quy ước dựa trên Final v1.1 §04, §05, §09, §27, §29 và System Design 01a §09, §10, §16. Xem [ma trận](../../../docs/m0/permissions.md) trước khi dùng mẫu để thiết kế kiểm tra quyền máy chủ.
