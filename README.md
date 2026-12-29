# HireMind

## Theo dõi công việc

Đọc [tiến độ và bàn giao phiên](PROGRESS.md) để biết việc nào đã xong, đang làm, chờ kiểm tra hoặc bị chặn và nên tiếp tục từ đâu.

- [Sổ công việc](docs/progress/tasks.csv) có thể tra trên GitHub. Mở [bảng lọc ngoại tuyến](docs/progress/index.html) từ máy để tìm theo mã, nhóm, mốc và trạng thái.
- [Nhật ký các phiên](docs/progress/LOG.md) ghi thay đổi và bằng chứng. Xem [cách cập nhật](docs/progress/README.md) khi bắt đầu hoặc kết thúc một việc.

## AI Foundation

[Tìm việc và gợi ý M5](docs/m5/README.md) hướng dẫn tìm theo nghĩa, quản lý tin đã lưu, cấp và thu hồi quyền gợi ý. Trang [Tìm việc](http://127.0.0.1:8080/jobs/) mặc định tìm theo từ khóa. Chọn **Từ khóa và ngữ nghĩa** để dùng thêm MiniLM.

[Đối chiếu CV và JD với MiniLM](docs/m4/README.md) mô tả cách chuẩn bị mô hình cục bộ và thử trên [Tìm việc](http://127.0.0.1:8080/jobs/). Chọn **Đối chiếu CV với JD** trong chi tiết tin. Có thể ứng tuyển khi chưa cấp quyền AI.

[Kết quả thử mô hình](docs/ai/README.md) và [thiết kế RAG với pgvector](docs/ai/architecture.md) phục vụ M2–M5. Các lệnh trong [tools/ai_lab](tools/ai_lab/) chỉ chạy trên dữ liệu giả lập. Chạy Compose bình thường không tải mô hình.

## Thử phỏng vấn, Offer và thông báo M6

[Hướng dẫn Offer và thông báo](docs/m6/offers.md) trình bày cách gửi thư mời nhận việc, phản hồi, xác nhận tuyển và xử lý hủy sau nhận lời. Mở [hộp thư trong ứng dụng](http://127.0.0.1:8080/applications/?notifications=1) để xem cập nhật trực tiếp. Môi trường phát triển dùng [Mailpit cục bộ](http://127.0.0.1:8025/) và dữ liệu giả lập.

Trong [Danh sách đơn](http://127.0.0.1:8080/applications/), người phụ trách mở đơn đã qua hồ sơ và chọn **Tạo vòng và mời phỏng vấn**. Ứng viên mở [lịch tháng](http://127.0.0.1:8080/applications/?calendar=1) để trả lời. [Hướng dẫn M6](docs/m6/README.md) mô tả cách đổi giờ, hủy buổi và ghi kết quả từng vòng.

## Thử ứng tuyển M3

[Hướng dẫn M3-02](docs/m3/ats.md) trình bày cách rút, nộp lại, thay CV và xét hồ sơ trên bảng Kanban. Chỉ dùng dữ liệu giả lập.

Từ [Tìm việc](http://127.0.0.1:8080/jobs/), mở tin rồi chọn **Ứng tuyển**. [Danh sách đơn](http://127.0.0.1:8080/applications/) hiển thị theo vai trò đang dùng. [Hướng dẫn M3-01](docs/m3/README.md) mô tả cách thử với hai tài khoản, phiên bản CV/JD và quyền phân tích của công ty.

## Thử đăng tin và tìm việc M2

Mở [Tìm việc](http://127.0.0.1:8080/jobs/) hoặc [Quản lý và duyệt tin](http://127.0.0.1:8080/jobs/manage/) sau khi khởi động Compose. [Hướng dẫn M2-02](docs/m2/jobs.md) ghi cách tạo JD nhiều phiên bản, phân quyền Admin, duyệt và thử lọc từ khóa khi chưa có vector. Không có Admin mặc định.

## Thử hồ sơ và CV M2

Sau khi chạy `python scripts/development/up.py`, chọn vai trò Ứng viên ở [Tài khoản](http://127.0.0.1:8080/account/) và mở [Hồ sơ và CV](http://127.0.0.1:8080/candidate/). [Hướng dẫn M2-01 và AI-04](docs/m2/README.md) có hai tệp CV giả lập để thử quyền đọc, kiểm tra nguồn và thêm phiên bản.

## Thử tài khoản M1

Sau khi chạy Compose, mở [Tài khoản](http://127.0.0.1:8080/account/) và [Hộp thư thử](http://127.0.0.1:8025). Dùng địa chỉ giả lập như `an@example.test`. [Hướng dẫn M1-02](docs/m1/account.md) giải thích cách đăng ký, chuyển vai trò, đặt lại mật khẩu và cấu hình Google.

[M1-03 · Xác minh và bàn giao](docs/m1/company.md) hướng dẫn mở [hồ sơ tuyển dụng hoặc hàng chờ Admin](http://127.0.0.1:8080/company/), dùng giấy tờ giả lập và kiểm tra thu quyền. Khi nâng cấp môi trường cũ, chạy `python scripts/development/up.py` để thêm mật khẩu riêng cho kho giấy tờ.

## Thử luồng tuyển dụng M0

Sau khi khởi động web, [mở bản mẫu](http://127.0.0.1:8080/demo/) để đổi vai An, Lan, Minh, công ty B và Khách. Dữ liệu giả lập và trạng thái chỉ dùng trong trình duyệt. Bấm **Làm lại** để bắt đầu từ đầu. Không nhập thông tin cá nhân thật.

- [Kịch bản 10 phút và cách kiểm tra](docs/m0/README.md)
- [Dữ liệu chuẩn, CV và cách khôi phục](tests/fixtures/m0/README.md)
- [Quyền, trạng thái, kết quả J1–J6](docs/m0/permissions.md) và [các tình huống P33–P58](docs/m0/cases.md)
- [M1-01 · Migration danh tính, vai trò và phiên](docs/m1/README.md)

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

| Đường dẫn | Trách nhiệm hiện tại |
|---|---|
| [frontend](frontend/) | React, TypeScript, Vite. Trang trạng thái, các vùng giao diện theo vai trò và thư mục theo tính năng. |
| [backend](backend/) | Spring Boot chạy API và Worker. Flyway V001–V009 gồm pgvector, danh tính, công ty, hồ sơ, CV, quyền đọc, JD, chỉ mục từ khóa, đơn và Outbox. Worker nhận việc đọc CV từ PostgreSQL. |
| [ai-service](ai-service/) | FastAPI nội bộ đọc PDF/DOCX, tạo embedding MiniLM và xếp hạng lại bằng mMARCO khi có bản xuất cục bộ. |
| [infra](infra/) | Cấu hình Nginx và các tệp Compose bổ sung. PostgreSQL, MinIO, Mailpit được khai báo tại [compose.yaml](compose.yaml). |
| [contracts](contracts/) | OpenAPI của M0 và liên kết đến 20 thao tác nghiệp vụ đề xuất. |
| [tests](tests/) | Kiểm thử hợp đồng, kết nối và Playwright. Kiểm thử riêng từng ứng dụng nằm cùng mã nguồn ứng dụng. |
| [scripts](scripts/) | Khởi tạo môi trường, chạy hệ thống và kiểm tra database. |
| [.github/workflows](.github/workflows/) | Bốn quy trình kiểm tra frontend, backend, FastAPI và tích hợp. |
| [tools/graphify](tools/graphify/README.md) | Tra cứu [đồ thị thiết kế](graphify-out/GRAPH_REPORT.md) và cách dựng lại khi cập nhật tài liệu đầu vào. |

Xem [quyết định kiến trúc](docs/decisions/0001-monorepo.md) và [tiến độ thực tế](PROGRESS.md). Mẫu UX M0 chạy độc lập. Các API trong tài liệu thiết kế vẫn là đề xuất. Chỉ dùng dữ liệu giả lập khi thử nghiệm.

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
