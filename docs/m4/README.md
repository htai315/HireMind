# M4-01 và AI-05 · Đối chiếu có nguồn

## Thử với dữ liệu giả lập

1. Mở [Tìm việc](http://127.0.0.1:8080/jobs/) bằng tài khoản ứng viên, chọn một tin đang tuyển và bấm **Đối chiếu CV với JD**. Dùng [CV-017](../../tests/fixtures/m0/README.md) hoặc tệp giả lập khác. Nếu CV chưa được đọc, bấm **Đồng ý và đọc CV** trước. Sau khi đọc xong, bấm **Cho phép và đối chiếu** để cấp quyền riêng cho cặp phiên bản.
2. Kiểm tra địa điểm văn phòng và mức lương gross tháng trên máy người dùng. Các trường này không gửi đến mô hình. Mở từng bằng chứng theo trang và dòng PDF hoặc mục và đoạn DOCX. Chọn phiên bản khác để xem đúng kết quả của bản đó. Thu hồi từ trang tin hoặc phần quyền đối chiếu ở [thư viện](http://127.0.0.1:8080/candidate/), kể cả khi tin đã đóng.
3. Thử [nộp đơn](../m3/README.md) và tự chọn cho phép công ty phân tích. Người phụ trách mở [chi tiết đơn](http://127.0.0.1:8080/applications/), bấm **Phân tích theo quyền của đơn** và **Đối chiếu hồ sơ đã nộp**. Công ty không xem được phân tích cá nhân. Khi ứng viên thu quyền, rút đơn hoặc đồng ý JD khác, báo cáo cũ không còn mở được.
4. Khi tạo JD, thử điền “Không yêu cầu kinh nghiệm” nhưng lại ghi “Từ 1 năm kinh nghiệm” trong mô tả. Ở bước xem trước và màn hình duyệt, cảnh báo theo quy tắc dẫn ra hai đoạn để người có thẩm quyền kiểm tra. Hệ thống không tự quyết định duyệt tin hay loại ứng viên.

## Chuẩn bị mô hình trên máy mới

Máy phát triển hiện có bản xuất tại `.ai-cache/minilm-v1`. Git bỏ qua thư mục này. Compose chỉ gắn thư mục đó ở chế độ đọc. Khi chưa có mô hình, ứng dụng vẫn chạy, dịch vụ đọc CV hoạt động và đối chiếu có thể dùng từ khóa. Để tạo bản xuất trên máy mới, dùng Python 3.11 và [các phiên bản của phòng thử](../ai/README.md). Chỉ lệnh tải MiniLM và cài thư viện mới cần mạng.

```powershell
python -m venv .ai-cache/export-env
$py = '.ai-cache\export-env\Scripts\python.exe'
& $py -m pip install -r tools/ai_lab/requirements.txt onnx==1.17.0 protobuf==5.29.6 "numpy<2"
& $py tools/ai_lab/models.py mini
& $py tools/ai_lab/export_mini.py
docker compose up -d --build --wait
```

Bản đã thử dùng PyTorch 2.4.1 CPU, Transformers 4.44.2, opset 17. Kiểm tra SHA-256 nguồn trước khi xuất và SHA-256 mô hình cùng tokenizer trước khi nạp trong FastAPI. Nếu bản xuất khác, kiểm tra phiên bản công cụ và độ tương đương trên mẫu trước khi duyệt cấu hình mới. Khởi động lại dịch vụ AI sau khi đổi tệp đã nạp.

## Luồng xử lý

```mermaid
flowchart LR
  C[Ứng viên] --> P[Quyền đọc CV và đoạn cá nhân]
  P --> M[Quyền đối chiếu cặp CV và JD]
  R[Người phụ trách] --> A[Quyền riêng của đơn và JD hiệu lực]
  A --> F[Đọc lại đúng tệp đã nộp]
  F --> W[Worker]
  M --> W
  W --> E[FastAPI MiniLM]
  E --> W
  W --> V[PostgreSQL và pgvector]
  V --> S[Spring kiểm tra nguồn và quyền]
  S --> U[Nhận xét kèm trích dẫn]
```

- [V012](../../backend/src/main/resources/db/migration/V012__scoped_matching.sql) và [V013](../../backend/src/main/resources/db/migration/V013__match_parse_scope.sql) ràng buộc mục đích, tác vụ đọc nguồn, phiên bản và lần cấp. Thu quyền đọc cá nhân sẽ thu các quyền đối chiếu phụ thuộc. Thu quyền đối chiếu riêng vẫn giữ bản đọc ban đầu. Trigger xóa dữ liệu dẫn xuất và hủy tác vụ cũ. Cấp lại không khôi phục kết quả cũ.
- Worker nhận việc bằng khóa hàng, kiểm tra phiên làm việc và quyền trước khi gửi từng lô và khi ghi kết quả. Lease 3 phút, tối đa 3 lần cho lỗi dịch vụ tạm thời. FastAPI chỉ chạy trong mạng compute. Mỗi lô 1–32 đoạn, tối đa 128 token mỗi đoạn. Không cắt bớt yêu cầu dài. Khi không thể vector hóa do độ dài hoặc dịch vụ tạm thời không sẵn sàng, loại toàn bộ vector dở dang và hiển thị rõ chế độ từ khóa nếu có văn bản. Sai model_key, số chiều hoặc chuẩn vector làm tác vụ lỗi.
- MiniLM dùng mean pooling có mặt nạ, chuẩn hóa L2, 384 chiều. Đoạn CV giới hạn 96 byte, giữ vị trí và ẩn liên hệ phổ biến. JD dùng từng yêu cầu lá. Với một cặp tài liệu nhỏ, pgvector xếp thứ tự cosine chính xác trong phạm vi tác vụ. Spring kiểm tra tên và bí danh đã duyệt, ngữ cảnh sử dụng, phủ định và số lựa chọn tối thiểu. Mức tương tự không tự chứng minh kỹ năng. Xem [quyết định kiến trúc](../ai/architecture.md).
- Cảnh báo trang hoặc phần chưa đọc khiến kết luận âm chuyển thành **Chưa thể kiểm tra**. Docker riêng lẻ không chứng minh Docker Compose. Dữ liệu tự khai không được đưa vào bằng chứng CV. Phần diễn giải hiện theo mẫu có nguồn. Đối chiếu M4 chưa dùng Qwen hoặc hội thoại RAG. Truy xuất vector trên nhiều tin và xếp hạng lại thuộc [M5](../m5/README.md). Chưa tự kiểm chứng số năm, chuyên môn hay độ xác thực của nội dung. Vẫn cần người đọc đối chiếu bản gốc.

## API đang chạy

Các API web dùng phiên HM_SESSION và cơ chế bảo vệ Origin cùng X-HM-Request của M1. Các đường dẫn dưới đây khác OpenAPI nghiệp vụ đề xuất. Máy chủ tự tra quyền của công ty.

| Lệnh | Mục đích |
|---|---|
| GET /api/v1/matches | Liệt kê đối chiếu cá nhân còn quyền. Với nhà tuyển dụng, cần tham số application |
| POST /api/v1/matches | Idempotency-Key dạng UUID, resumeVersion, jobVersion. Ứng viên gửi policyVersion bằng matching-1 sau khi đọc CV. Nhà tuyển dụng gửi application |
| GET /api/v1/matches/{id} | Trạng thái. Chỉ khi SUCCEEDED và nguồn còn đủ, trả tiêu chí, trích dẫn, giới hạn đọc và vector_ready |
| POST /api/v1/matches/{id}/revoke | Thu quyền cá nhân. Thu quyền của công ty qua API consent của đơn |
| POST /internal/embeddings | Nội bộ, thân gồm model_key và texts. Trả model_key và vectors cùng thứ tự. Xem [OpenAPI](../../contracts/openapi/internal-ai-api/openapi.json) |

## Kiểm thử

```powershell
$env:HM_ENCODER_DIR = (Resolve-Path .ai-cache/minilm-v1).Path
ai-service\.venv\Scripts\python.exe -m pytest -q ai-service/tests
ai-service\.venv\Scripts\python.exe tests/contracts/ai_openapi.py
backend\mvnw.cmd -f backend/pom.xml -B -ntp test
npm.cmd --prefix frontend test
$env:HM_BROWSER_CHANNEL = 'msedge'
$env:HM_EXPECT_EMBEDDINGS = '1'
npm.cmd --prefix tests/e2e test -- --workers=3
```

Với MiniLM thật, yêu cầu J4 tìm đúng đoạn cv2-s04 ở vị trí đầu, vector chạy đơn và theo lô trùng trong sai số tuyệt đối 0,00001. Kiểm tra J1–J6 trên dữ liệu giả lập, kết quả muộn khi thu quyền, tệp thiếu trang và trường hợp dịch vụ trả 503. Các mẫu này phục vụ hồi quy chức năng. Chất lượng trên tập đánh giá độc lập, thời gian phản hồi khi nhiều người dùng và recall của tìm kiếm nhiều tin thuộc AI-06 và AI-07.
