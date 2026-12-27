# HireMind

## Chạy bộ khung M0

Từ gốc dự án, mở Docker Desktop ở chế độ Linux containers. Dùng Python 3.11 trở lên để chạy lệnh sau.

```powershell
python scripts/development/up.py
```

Lệnh này tạo `.env` nếu chưa có, kiểm tra Compose, dựng image và đợi các dịch vụ sẵn sàng. Mở [HireMind](http://127.0.0.1:8080) và [API kiểm tra kết nối](http://127.0.0.1:8080/api/v1/health). Trang web kiểm tra đường truyền từ trình duyệt qua Nginx và Spring Boot tới PostgreSQL có extension `vector`. Xem cả bảy dịch vụ bằng `docker compose ps`.

```powershell
docker compose logs --tail 60 api worker
python tests/integration/smoke.py
docker compose stop
docker compose start
```

Dùng `docker compose down` để gỡ container và mạng, giữ lại dữ liệu. Không thêm `-v` nếu cần giữ volume PostgreSQL và MinIO. Giữ riêng tệp `.env` đã tạo. Thay mật khẩu trong tệp này sau lần khởi tạo đầu tiên sẽ không tự cập nhật mật khẩu trong PostgreSQL. Nếu cổng 8080 đang bận, sửa `WEB_PORT` trước khi chạy lại và đặt `$env:HM_BASE_URL` cho kiểm thử.

## Cấu trúc và phạm vi

| Đường dẫn | Trách nhiệm ở M0 |
|---|---|
| [frontend](frontend/) | React, TypeScript, Vite. Trang trạng thái, các vùng giao diện theo vai trò và thư mục theo tính năng. |
| [backend](backend/) | Spring Boot chạy hai tiến trình API và Worker. 19 module có cấu trúc `api`, `events`, `internal`. Flyway V001 bật pgvector. |
| [ai-service](ai-service/) | FastAPI nội bộ cung cấp `GET /internal/health`. Chưa nhận CV, gọi mô hình hoặc giữ thông tin đăng nhập dữ liệu. |
| [infra](infra/) | Cấu hình Nginx và các tệp Compose bổ sung. PostgreSQL, MinIO, Mailpit được khai báo tại [compose.yaml](compose.yaml). |
| [contracts](contracts/) | OpenAPI của M0 và liên kết đến 20 thao tác nghiệp vụ đề xuất. |
| [tests](tests/) | Kiểm thử hợp đồng, kết nối và Playwright. Kiểm thử riêng từng ứng dụng nằm cùng mã nguồn ứng dụng. |
| [scripts](scripts/) | Khởi tạo môi trường, chạy hệ thống và kiểm tra database. |
| [.github/workflows](.github/workflows/) | Bốn quy trình kiểm tra frontend, backend, FastAPI và tích hợp. |
| [tools/graphify](tools/graphify/README.md) | Tra cứu [đồ thị thiết kế](graphify-out/GRAPH_REPORT.md) và cách dựng lại khi cập nhật tài liệu đầu vào. |

Xem [quyết định kiến trúc](docs/decisions/0001-monorepo.md). M0 mới kiểm tra kết nối và ranh giới kiến trúc. Worker chưa xử lý hàng đợi. 98 bảng nghiệp vụ, 20 API đề xuất và các màn hình tuyển dụng thuộc các bước sau. Những thư mục chỉ chứa `.gitkeep` dành cho các bước này. Chỉ dùng dữ liệu giả lập khi thử nghiệm.

## Phát triển và kiểm thử

Có thể chạy toàn bộ bằng Compose mà không cần cài JDK hay Node trên máy. Các lệnh dưới đây dùng PowerShell tại gốc dự án nếu muốn kiểm thử từng phần riêng. Dùng Node 22.19, JDK 17 hoặc 21 và Python 3.11.

```powershell
npm.cmd --prefix frontend ci
npm.cmd --prefix frontend test
npm.cmd --prefix frontend run build

Push-Location backend
.\mvnw.cmd -B -ntp verify
Pop-Location

python -m venv ai-service/.venv
.\ai-service\.venv\Scripts\python.exe -m pip install -e "./ai-service[test]"
.\ai-service\.venv\Scripts\python.exe -m pytest -q ai-service/tests
.\ai-service\.venv\Scripts\python.exe tests/contracts/ai_openapi.py
```

Khi Compose đã chạy, `npm.cmd --prefix frontend run dev` mở giao diện Vite và chuyển tiếp `/api` tới cổng 8080. Dùng `HM_API_PROXY` nếu đổi cổng. Chạy Playwright bằng Edge đã cài sẵn trên Windows.

```powershell
npm.cmd --prefix tests/e2e ci
$env:HM_BROWSER_CHANNEL = 'msedge'
npm.cmd --prefix tests/e2e test
```

Trên Linux, dùng `npm`, `chmod +x backend/mvnw` và `cd backend && ./mvnw verify` với `unzip` để dùng bản ZIP đã xác minh. Python trong môi trường riêng nằm ở `ai-service/.venv/bin/python`. Để chạy Playwright bằng Chromium mặc định, vào `tests/e2e`, chạy `npm ci`, `npx playwright install chromium` và `npm test`.

## Các môi trường Compose

Cấu hình mặc định chỉ công khai web tại địa chỉ loopback. Thêm tệp bằng `docker compose -f compose.yaml -f infra/compose/compose.dev.yaml up -d --build --wait` khi cần kết nối trực tiếp với PostgreSQL, MinIO hoặc Mailpit từ máy phát triển. Dùng cùng cặp tệp khi dừng môi trường.

- `compose.dev.yaml` mở thêm PostgreSQL 5432, MinIO 9000 và 9001, Mailpit 8025 và 1025 trên máy cục bộ.
- `compose.test.yaml` dùng project `hiremind-test`, volume riêng và web cổng 18080. Đặt `$env:HM_BASE_URL='http://127.0.0.1:18080'` để kiểm thử.
- `compose.prod.yaml` dùng thử profile Spring `prod` tại chỗ. Việc triển khai thật còn cần TLS, tài khoản dịch vụ với quyền tối thiểu, quản lý bí mật, sao lưu và dịch vụ gửi thư thật.

## Tài liệu hiện hành

| Nội dung | Bản đọc và bản chỉnh sửa |
|---|---|
| Đặc tả nghiệp vụ Final v1.1 | [PDF](docs/HireMind_Final_v1.1/HireMind_Final_v1.1.pdf) · [Word](docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx) |
| Kiến trúc hệ thống 01a | [PDF](docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.pdf) · [Word](docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx) · [Sơ đồ Draw.io](docs/HireMind_DB_02/System_Design_01a/HireMind_Architecture.drawio) |
| Thiết kế cơ sở dữ liệu 02 | [PDF](docs/HireMind_DB_02/HireMind_Database_Design.pdf) · [Word](docs/HireMind_DB_02/HireMind_Database_Design.docx) · [Từ điển dữ liệu Excel](docs/HireMind_DB_02/HireMind_Data_Dictionary.xlsx) |
| Quan hệ dữ liệu | [ERD dạng PDF](docs/HireMind_DB_02/HireMind_ERD.pdf) · [ERD dạng Draw.io](docs/HireMind_DB_02/HireMind_ERD.drawio) |
| API và Backend | [OpenAPI 01](docs/HireMind_DB_02/HireMind_API_01.json) · [Thiết kế và kế hoạch Spring Boot](docs/HireMind_DB_02/Backend_Spring_Boot_01.md) |

Bắt đầu từ Final v1.1 để hiểu vai trò và luồng tuyển dụng. Khi đọc P38, áp dụng sáu mục đích AI ở mục 09 của System Design 01a. Mục 11–14 của Database Design 02 trình bày các điều chỉnh và kế hoạch triển khai.

OpenAPI 01 là bản đề xuất cho 20 thao tác đầu tiên. Bộ tài liệu này chỉ gồm các bản đọc, bản chỉnh sửa và đặc tả kỹ thuật.
