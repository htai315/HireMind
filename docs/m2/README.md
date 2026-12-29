# M2-01 và AI-04 · Hồ sơ, thư viện và đọc CV

## Chạy thử với CV-017

1. Khởi động Docker Desktop và chạy `python scripts/development/up.py` từ gốc dự án. Lần nâng cấp đầu cần thêm thông tin đăng nhập MinIO chỉ đọc cho Worker bằng công cụ thiết lập. Giữ `.env` ngoài Git.
2. Mở [Tài khoản](http://127.0.0.1:8080/account/), đăng ký tài khoản giả lập và xác minh ở [Mailpit](http://127.0.0.1:8025) theo [hướng dẫn M1](../m1/account.md). Chọn vai trò Ứng viên rồi mở [Hồ sơ và CV](http://127.0.0.1:8080/candidate/).
3. Nhập thông tin, kinh nghiệm, mục tiêu và kỹ năng. Thanh tiến độ tính theo sáu phần gồm giới thiệu, điện thoại, kỹ năng, học vấn hoặc kinh nghiệm mở rộng, vị trí mong muốn và CV. Chỉ số này dùng để nhắc việc điền hồ sơ. Ảnh JPEG/PNG tối đa 2 MB và 4096 px mỗi cạnh được cắt vuông ở giữa và mã hóa lại.
4. Thêm [PDF giả lập](../../tests/fixtures/m0/CV-017-v2.pdf), để trống ô cho phép đọc. Vẫn có thể xem trước, tải về và đặt mặc định. Chọn **Đọc CV và gợi ý kỹ năng** rồi **Đồng ý và đọc CV**. Khi có kết quả, bấm nguồn của Spring Boot để xem đoạn thuộc SLAS ở trang 2.
5. Chọn **Thêm phiên bản** trên cùng CV, dùng [DOCX giả lập](../../tests/fixtures/m0/CV-017-v3.docx) và cho phép đọc. Tìm Docker Compose trong mục Môi trường phát triển. DOCX xem trước ở dạng văn bản. Số phiên bản trong thư viện bắt đầu từ 1 theo thứ tự tải lên. Bản PDF vẫn là mặc định.
6. Xác nhận riêng kỹ năng hoặc sửa nội dung của một đoạn trước khi thêm vào hồ sơ. Thu hồi quyền đọc PDF rồi kiểm tra kết quả DOCX vẫn còn. Các mục đã xác nhận là thông tin tự khai và được giữ lại.

## API đang chạy

Các đường dẫn dưới đây tính từ `/api/v1/candidate`. Dùng phiên `HM_SESSION` ở vai trò `CANDIDATE`. Yêu cầu ghi từ giao diện cùng nguồn gửi `X-HM-Request: 1`. Gửi lại `rev` của đối tượng khi chỉnh sửa. Nếu nhận 409 do dữ liệu cũ, tải lại trước khi sửa tiếp.

| Phương thức và đường dẫn | Chức năng |
|---|---|
| `GET /` (dùng đường dẫn gốc không có dấu gạch cuối) | Thông tin cá nhân, các mục hồ sơ và kỹ năng |
| `POST /profile`, `POST /entry`, `POST /skills` | Lưu thông tin, quản lý mục và kỹ năng đang học hoặc đã sử dụng |
| `GET /avatar`, `POST /avatar` | Xem ảnh hoặc cập nhật qua multipart với `rev`, `file` hoặc `remove` |
| `GET /resumes`, `POST /resumes` | Liệt kê phiên bản hoặc gửi multipart gồm `file`, `name` cho CV mới hoặc `resume` và `rev` cho phiên bản mới. `parse` mặc định tắt |
| `POST /resumes/change` | Gửi `id`, `rev`, `action` cùng `name` hoặc `version` khi cần. Có `rename`, `archive`, `default`, `unset`, `parse`, `retry` và `revoke` |
| `GET /resumes/{version}/file` | Tải bản gốc hoặc thêm `?preview=true` để xem trước |
| `GET /resumes/{version}/analysis` | Đọc đoạn, cảnh báo và kỹ năng có liên kết tới nguồn khi tác vụ thành công và quyền còn hiệu lực |

Tải tệp và gắn phiên bản đang dùng chung một yêu cầu. Hợp đồng đề xuất `addVersion` tách hai bước và vẫn được theo dõi riêng. Thư viện chứa tối đa 10 CV đang sử dụng. Từng tệp PDF hoặc DOCX tối đa 10 MB, PDF từ 1 đến 100 trang, không khóa bằng mật khẩu. Gỡ CV giải phóng chỗ, bỏ mặc định và thu hồi quyền đọc các phiên bản. Bản gốc vẫn được lưu riêng. Cơ chế lưu giữ và xóa vật lý cần được hoàn thiện trước khi dùng dữ liệu thật.

## Luồng đọc nội bộ

- Flyway V006 tạo hồ sơ và thư viện. V007 ghi quyền `CV_PARSING` theo phiên bản, sự kiện, tác vụ và đoạn nguồn. Quyền này chỉ dùng cho việc đọc CV cá nhân. Năm mục đích khác theo P38 cần triển khai riêng.
- Worker lấy việc qua PostgreSQL với `FOR UPDATE SKIP LOCKED`, thời hạn giữ việc 2 phút và tối đa 3 lần thử tự động khi lỗi tạm thời. Worker kiểm tra quyền trước khi gửi tệp và khi ghi kết quả. Thu hồi sẽ hủy tác vụ, xóa đoạn nguồn và cảnh báo. Kết quả trả muộn của lần cấp quyền cũ bị loại.
- FastAPI nhận multipart tại [`POST /internal/resumes/parse`](../../contracts/openapi/internal-ai-api/openapi.json) trong mạng nội bộ. PDF ghi trang, dòng và phần. DOCX ghi số đoạn, phần và tiêu đề, để trống số trang. Giới hạn 1.500 đoạn, mỗi thân đoạn tối đa 96 byte UTF-8. AI-05 cần kiểm tra lại theo tokenizer của mô hình.
- Đo trên CV-017 với tokenizer MiniLM thử nghiệm, gồm cả nhãn nguồn, PDF có 26 đoạn và dài nhất 36 token, DOCX có 20 đoạn và dài nhất 31 token. Gợi ý kỹ năng dùng từ điển và bí danh đã duyệt. Ứng dụng chưa chạy embedding, truy xuất vector, reranker hoặc LLM.
- Chỉ dùng dữ liệu giả lập. Lọc mẫu email, điện thoại và URL có thể bỏ sót thông tin nhận dạng. Chưa có OCR, quét mã độc, đọc đầu trang và chân trang DOCX hay tự tách toàn bộ trường hồ sơ. [M3-01](../m3/README.md) đã thử nộp và giữ nguyên phiên bản. Các bước xử lý ATS còn chờ M3-02.

## Kiểm tra từ thư mục gốc

Dùng môi trường và phụ thuộc theo [README](../../README.md). Playwright cần Compose đang chạy, Docker CLI và trình duyệt đã cài. Trên Windows, có thể đặt `$env:HM_BROWSER_CHANNEL='msedge'` để dùng Edge. Chạy trên môi trường thử riêng vì bộ kiểm thử tạo và dọn dữ liệu giả lập.

```powershell
backend\mvnw.cmd -f backend/pom.xml -B -ntp test
ai-service\.venv\Scripts\python.exe -B -m pytest -q ai-service/tests
ai-service\.venv\Scripts\python.exe -B tests/contracts/ai_openapi.py
npm.cmd --prefix frontend run build
npm.cmd --prefix frontend test
npm.cmd --prefix tests/e2e test -- --workers=3
```

[LibraryTest](../../backend/src/test/java/com/hiremind/modules/resume/internal/LibraryTest.java) dùng PostgreSQL qua Testcontainers. Ca sức chứa giả lập riêng phần ghi MinIO. [Playwright](../../tests/e2e/candidate.spec.ts) kiểm tra qua Nginx, API, PostgreSQL, MinIO, Worker và FastAPI. Thử liên tiếp nhiều lượt trong cùng phút có thể gặp giới hạn ghi HTTP 429.
