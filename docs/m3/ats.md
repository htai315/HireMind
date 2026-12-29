# M3-02 · Theo dõi và xét hồ sơ

Dùng hai tài khoản thử riêng như [M3-01](README.md). Sau khi cập nhật mã, chạy `docker compose up -d --build --wait` từ gốc dự án để áp dụng Flyway V010, V011 và cấp quyền lưu tài liệu cho API. Chỉ dùng dữ liệu giả lập.

## Thử trên giao diện

1. Trong [Đơn đã gửi](http://127.0.0.1:8080/applications/), mở một đơn **Đã nộp**. Chọn **Thay CV**, kiểm tra JD đang công bố, chọn bản CV khác rồi xác nhận lại thông tin và quyền AI. Mở **Lần nộp trước** để thấy biên nhận cũ. Nếu tạo đơn mới thất bại, lượt trước vẫn còn hiệu lực.
2. Bấm **Rút đơn** rồi **Nộp lại** khi tin còn nhận. Đơn mới có mã riêng. Mỗi lượt giữ nguyên CV, JD và liên hệ lúc nộp. Chỉ lượt cuối đã rút cho phép nộp tiếp. Đơn bị từ chối không mở lại.
3. Đổi sang nhà tuyển dụng phụ trách. Trong [Hồ sơ đã nhận](http://127.0.0.1:8080/applications/), lọc theo mã đơn, ngày hoặc trạng thái. **Bảng Kanban** nhóm các đơn trên trang hiện tại. Mở đơn, chọn **Bắt đầu xem xét**, sau đó **Chọn qua hồ sơ**. Khi đã bắt đầu xem xét, ứng viên vẫn có thể rút nhưng không thể thay nhanh CV.
4. Ghi chú nội bộ nằm riêng. Từ bước xem xét, có thể từ chối với mã lý do, diễn giải riêng tùy chọn và lời nhắn xem trước. Để trống lời nhắn sẽ dùng kết quả chuẩn. Sau khi xác nhận, nhà tuyển dụng chỉ thấy mã, tin, công ty, trạng thái và hai mốc thời gian trong **Đơn đã kết thúc**.
5. Thử **Yêu cầu bổ sung tài liệu** trên đơn khác. Ứng viên gửi một PDF/DOCX đến 10 MB, một liên kết HTTPS hoặc từ chối. Nhà tuyển dụng có thể hủy yêu cầu đang chờ. Hết hạn không tự loại. Quyền đọc qua ứng dụng dừng khi đơn kết thúc. HireMind không kiểm soát bản đã sao chép hay quyền tại trang ngoài.
6. Sửa lương tin đã công bố, gửi duyệt rồi duyệt bằng tài khoản có quyền. Mở lại đơn để so sánh bản đang áp dụng với đề xuất mới. Ứng viên có thể giữ điều kiện cũ hoặc đồng ý. Đồng ý sẽ thu quyền AI cũ. Bản nộp ban đầu vẫn đọc được. Thay đổi vị trí cần tin mới.

## API hiện hành

Dùng tiền tố `/api/v1/applications` và phiên, Origin, `X-HM-Request` như [M3-01](README.md). Lấy `expectedRev` từ trường `rev` khi mở đơn. Nếu gặp 409, tải lại và kiểm tra dữ liệu trước khi xác nhận. Lệnh rút và thay CV cần `Idempotency-Key` dạng UUID. Gửi lại cùng khóa và nội dung chỉ nhận biên nhận cũ.

| Lệnh | Dữ liệu |
|---|---|
| `POST /{id}/withdraw` | `expectedRev` |
| `POST /{id}/replace-resume` | Thân giống lệnh nộp, thêm `expectedRev`. Cùng tin, khác phiên bản CV, chỉ APPLIED |
| `POST /{id}/actions` | `expectedRev` và `action` theo bảng dưới |
| `POST /{id}/documents/{target}` | Multipart gồm `expectedRev` và `file` |
| `GET /{id}/documents/{target}` | Xem tệp sau khi kiểm tra cả đơn, yêu cầu, chủ tệp và quyền hiện hành |
| `POST /{id}/documents/{target}/link` | JSON gồm `expectedRev` và `url` HTTPS. Máy chủ không mở URL |
| `GET /closed` | Nhà tuyển dụng phụ trách, lọc theo `job` và `page`. Không trả liên hệ, tệp hoặc ghi chú |

| Vai trò | Thao tác và dữ liệu thêm |
|---|---|
| Nhà tuyển dụng | `REVIEW`, `SHORTLIST`, `NOTE` với `note`, `REJECT` với `confirmed=true`, `reason`, tùy chọn `note` và `message` |
| Nhà tuyển dụng | `REQUEST` với `documentType`, `purpose`, `dueAt` ISO có múi giờ. `CANCEL_DOCUMENT` với `target` là mã yêu cầu |
| Ứng viên | `DECLINE_DOCUMENT` với mã yêu cầu. `ACCEPT_JD`, `DECLINE_JD` với `target` là mã đề xuất đang chờ |

## Phạm vi đã triển khai

- Lượt thay CV ghi một sự kiện nghiệp vụ ApplicationReplaced. Rút hoặc từ chối thu hồi quyền phân tích, hủy đề xuất và yêu cầu còn chờ. Worker kiểm tra hạn mỗi 30 giây. API chặn phản hồi quá hạn ngay cả khi worker chưa chạy.
- V010 so sánh trường điều kiện có cấu trúc của JD. Thay đổi riêng tiêu đề hoặc mô tả không tạo đề xuất. V011 ghi lịch sử và một sự kiện TermsProposed cho mỗi đề xuất. [M6](../m6/offers.md) xử lý thông báo đơn qua hộp thư, SSE và email cục bộ. Báo cáo thuộc M7.
- Phạm vi gồm APPLIED, REVIEWING, SHORTLISTED, WITHDRAWN và REJECTED. Phỏng vấn và Offer thuộc M6. Tìm theo tên còn thiếu vì ảnh chụp chưa chốt tên ứng viên. Chưa xác nhận tương thích toàn bộ OpenAPI đề xuất.
- [SubmissionTest](../../backend/src/test/java/com/hiremind/modules/application/internal/SubmissionTest.java) kiểm tra quyền, lỗi giao dịch và cạnh tranh trên PostgreSQL. [jobs.spec.ts](../../tests/e2e/jobs.spec.ts) thử đổi vai trò, thay CV và kiểm tra đường dẫn cũ qua Compose. Xem [lệnh chạy](README.md#xác-minh).
