# M5-01 và AI-06 · Tìm việc và gợi ý

## Thử trên máy phát triển

1. Dùng dữ liệu giả lập. [Công bố một tin](../m2/jobs.md) rồi mở [Tìm việc](http://127.0.0.1:8080/jobs/). Thử **Từ khóa** trước. Chọn **Từ khóa và ngữ nghĩa** rồi nhập “software engineering” để tìm trong các mô tả tiếng Việt. Mở **Xem căn cứ tìm kiếm** để xem trích đoạn và phiên bản JD.
2. Với vai trò ứng viên, khai vị trí mục tiêu trong [Hồ sơ và CV](http://127.0.0.1:8080/candidate/). Trên trang Tìm việc, mở **Bật gợi ý cá nhân**, đọc nội dung và cấp quyền rồi chọn **Gợi ý cho tôi**. Kiểm tra **Vì sao có gợi ý này?**, lưu tin, phản hồi hoặc chọn lý do ẩn. Mở **Đã ẩn** để bỏ ẩn tin hoặc công ty.
3. Trong **Quản lý quyền gợi ý**, thu hồi rồi tải lại trang. Luồng gợi ý cần cấp quyền lại. Vẫn có thể tìm theo từ khóa, xem việc đã lưu và nộp hồ sơ. Tạm dừng tìm việc cũng chặn gợi ý.
4. Với quản trị viên đã có quyền `SEARCH_RANKING`, bật hoặc tắt xếp hạng lại ngay trên trang Tìm việc. Không có tài khoản quản trị mặc định. Có thể so sánh cùng truy vấn bằng ô **Bỏ qua xếp hạng lại**. mMARCO mặc định tắt, chỉ áp dụng khi xếp theo độ liên quan.

## Mô hình cục bộ

Chuẩn bị môi trường Python 3.11 và xuất MiniLM theo [hướng dẫn M4](../m4/README.md). Để dùng thêm mMARCO trên CPU, chạy từ thư mục dự án.

```powershell
$py = '.ai-cache\export-env\Scripts\python.exe'
& $py tools/ai_lab/models.py rank
& $py tools/ai_lab/export_rank.py
docker compose up -d --build --wait --wait-timeout 180
```

Hai thư mục `.ai-cache/minilm-v1` và `.ai-cache/mmarco-v1` nằm ngoài Git, gắn vào FastAPI ở chế độ chỉ đọc. Mô hình được nạp khi cần. Dịch vụ kiểm tra SHA-256 khi nạp. Nếu bản xuất khác, kiểm tra nguồn, phiên bản thư viện và đầu ra trước khi duyệt mã kiểm mới. Khởi động lại dịch vụ AI khi thay bản đã nạp.

Lần nạp đầu có thể lâu hơn thời gian chờ 3,5 giây của Spring. Khi thiếu vector hoặc bộ mã hóa bận, trang vẫn tìm theo từ khóa. Khi mMARCO bận hoặc lỗi, trang giữ thứ tự RRF. Thử lại sau khi mô hình đã nạp. Kiểm tra trạng thái dịch vụ riêng với kết quả suy luận.

## Cách xếp và giới hạn

- Flyway V014 lên lịch tạo vector theo phiên bản JD công khai. Worker lấy việc bằng khóa hàng, chia đoạn theo trường, gửi tối đa 32 đoạn mỗi lô và kiểm tra lại phiên bản trước khi ghi. PostgreSQL dùng pgvector 384 chiều. Bản mới tìm được theo từ khóa ngay khi công bố. Không dùng lại vector bản cũ.
- Hai nhánh dùng chung bộ lọc, điều kiện công khai, phiên bản và danh sách ẩn. Từ khóa dùng PostgreSQL với chuẩn hóa dấu. Nhánh ngữ nghĩa tính khoảng cách cosine chính xác, chọn đoạn gần nhất mỗi tin và giữ tối đa 100 tin cùng tối đa hai trích đoạn mỗi tin. RRF cộng `1 / (60 + thứ hạng)` cho mỗi nhánh có kết quả. mMARCO chỉ đổi thứ tự tối đa 15 tin đầu, mỗi cặp giới hạn 256 token. Kết quả được kiểm tra lại trước khi trả. Thứ hạng biểu thị độ liên quan tương đối, không xác nhận ứng viên đạt điều kiện tuyển dụng.
- Quyền `JOB_RECOMMENDATION` độc lập với quyền đọc và đối chiếu CV. Chế độ hiện tại dùng chức danh từng khai và kỹ năng đã duyệt, bỏ qua kỹ năng đang học. Chế độ mục tiêu dùng vị trí mong muốn. Chế độ kết hợp dùng cả hai. Hệ thống gộp các mục tiêu đã khai và công nghệ mong muốn. Kiểm tra lại hồ sơ và quyền khi gọi mô hình và trước khi trả gợi ý. Không đưa CV hay báo cáo riêng vào chỉ mục tin.
- Bộ lọc trên trang áp dụng cùng điều kiện bắt buộc trong hồ sơ. Ghi mức lương rõ đơn vị, cơ sở và kỳ, ví dụ “12 triệu VND gross/tháng”. Nếu không đọc được mức bắt buộc, ứng dụng yêu cầu sửa. “Không đến văn phòng” chỉ nhận tin từ xa có tần suất `NONE`. Phản hồi hữu ích và chưa phù hợp được lưu riêng, chưa dùng để tự điều chỉnh trọng số. Chưa đánh giá chất lượng trên tập giữ riêng hoặc tải lớn (AI-07).

## API triển khai

`GET /api/v1/jobs` giữ [bộ lọc M2](../m2/jobs.md), thêm `mode=keyword|hybrid|personal`, `saved=true`, `rerank=off`. Trang bắt đầu từ 0, mỗi trang 12 tin. Kết quả có `items`, `more` và `outcome` thuộc KEYWORD, KEYWORD_FALLBACK, RRF, RRF_FALLBACK hoặc RERANKED. Khi có hồ sơ, `required` đếm các điều kiện bắt buộc và `noOffice` cho biết yêu cầu không đến văn phòng.

`GET /api/v1/jobs/discovery` trả lựa chọn theo vai trò và phiên đăng nhập. Gửi JSON đến `POST /api/v1/jobs/discovery` cùng cookie, Origin của ứng dụng và `X-HM-Request: 1`. Thành công trả 204.

| action | Dữ liệu |
|---|---|
| GRANT, REVOKE | Cấp quyền gợi ý hoặc thu hồi theo UUID `grant` hiện tại |
| SAVE | `id` của tin |
| HIDE_JOB, HIDE_COMPANY | `id` của tin hoặc công ty và `reason` thuộc SALARY, LOCATION, SKILLS, LEVEL, COMPANY, APPLIED, OTHER |
| FEEDBACK | `id` của tin và `reason` USEFUL hoặc IRRELEVANT |
| RERANK | Quản trị viên có quyền gửi `enabled` và `revision` bằng `rev` vừa đọc. Ghi Audit và từ chối phiên bản cũ |

Dùng `remove: true` để bỏ lưu, bỏ ẩn hoặc xóa phản hồi. Mạng nội bộ phục vụ [POST /internal/embeddings và POST /internal/rerank](../../contracts/openapi/internal-ai-api/openapi.json). Bảng `search_metrics` chỉ đếm lượt theo ngày, chế độ, mã mô hình, phiên bản cấu hình và kết quả xử lý. Không ghi truy vấn, hồ sơ hay mã người dùng vào bảng này.

## Kiểm tra

- Chạy `backend\mvnw.cmd -f backend/pom.xml -Dtest=JobTest test` với Docker để thử T25, T26, T39, T40, T50 và T72 trên PostgreSQL. Bộ thử này kiểm soát đầu ra mô hình bằng dữ liệu giả lập.
- Đặt `HM_ENCODER_DIR` và `HM_RANKER_DIR` trỏ tới hai thư mục bản xuất rồi chạy `ai-service\.venv\Scripts\python.exe -m pytest -q ai-service/tests` để thử mô hình thật.
- Khi Compose đã chạy và có MiniLM, đặt `HM_EXPECT_EMBEDDINGS=1` rồi chạy `npm.cmd --prefix tests/e2e test -- jobs.spec.ts --workers=1`. Lượt này kiểm tra tin đã có vector và mở căn cứ tìm kiếm. Bỏ biến này nếu muốn kiểm tra trên máy chưa cài mô hình.
