# M6-01 · Đề nghị nhận việc và thông báo

## Cách thử

Từ gốc dự án đã cấu hình môi trường, chạy `docker compose up -d --build --wait --wait-timeout 180`. Flyway áp dụng V017 và V018. Compose cấp quyền đọc và ghi thư mời trong vùng riêng `offers/` của MinIO. Chỉ sử dụng tài khoản và tệp giả lập.

1. Mở [Danh sách đơn](http://127.0.0.1:8080/applications/) bằng vai trò tuyển dụng. Chọn một đơn đã qua hồ sơ hoặc đã phỏng vấn. Có thể bỏ qua phỏng vấn. Chọn **Tạo đề nghị nhận việc**, điền điều kiện, ngày bắt đầu, hạn trả lời theo múi giờ trình duyệt và chọn thư PDF hoặc DOCX tối đa 10 MB nếu có.
2. Chọn **Lưu và xem trước**. Kiểm tra đúng người nhận, JD, lương, thời hạn và tệp. Ứng viên chưa thể xem bản nháp. Bấm **Gửi đề nghị** để phát hành bản đang xem. Khi điều kiện thay đổi, thu hồi bản còn hạn và phát hành bản mới.
3. Dùng tài khoản ứng viên để xem trong đơn hoặc [Thông báo](http://127.0.0.1:8080/applications/?notifications=1). Thử chấp nhận hoặc từ chối. Từ chối kết thúc đơn. Khi đã nhận lời, công ty cần **Xác nhận đã tuyển** để ghi nhận tuyển thành công. Chỉ số đã tuyển đếm đơn HIRED của tin. Đủ chỉ tiêu chỉ hiển thị cảnh báo.
4. Thử **Yêu cầu hủy sau nhận lời** trước khi công ty xác nhận tuyển. Bên kia có thể đồng ý hoặc phản đối. Nếu đồng ý hủy, lịch sử giữ nguyên bản đã nhận, đơn kết thúc và không cộng vào số tuyển. Người tạo có thể rút yêu cầu đang chờ.
5. Khi phản đối hoặc quá 72 giờ chưa có phản hồi, hệ thống chuyển vụ việc cho [quản trị viên hỗ trợ](http://127.0.0.1:8080/applications/?offer-cases=1) có quyền `OFFER_REVIEW`. Người xử lý ghi ý kiến hai bên và căn cứ xác minh, sau đó kết luận hủy, giữ thỏa thuận hoặc xác nhận việc rút yêu cầu. Quản trị viên không được tuyển thay công ty. Hệ thống không tạo sẵn tài khoản quản trị.
6. Trong **Thông báo**, thử đọc từng mục, đọc tất cả, mở đơn và tắt email theo vai trò. Dùng [Mailpit cục bộ](http://127.0.0.1:8025/) để kiểm tra thư. Đổi các mốc nhắc trước 24 giờ và 1 giờ ở [lịch tháng](http://127.0.0.1:8080/applications/?calendar=1).

## Trạng thái và quyền

| Tình huống | Kết quả |
|---|---|
| Gửi từ SHORTLISTED, INTERVIEWED hoặc OFFER_REVIEW | Khóa điều khoản, JD hiệu lực, thời hạn và tham chiếu tệp. Trạng thái Offer là SENT, đơn là OFFERED. |
| Ứng viên nhận lời | Offer ACCEPTED, đơn OFFER_ACCEPTED. Chỉ xác nhận tuyển khi không có yêu cầu hủy đang xử lý. |
| Ứng viên từ chối | Offer DECLINED, đơn OFFER_DECLINED. |
| Công ty thu hồi hoặc hết hạn theo đồng hồ máy chủ | Offer REVOKED hoặc EXPIRED, đơn OFFER_REVIEW. Có thể gửi lại bản mới, dừng có lý do hoặc cho ứng viên rút. Chặn phản hồi muộn ngay cả trước lượt chạy Worker. |
| Xác nhận hủy sau nhận lời | Đơn CANCELLED_AFTER_ACCEPTANCE, giữ Offer ACCEPTED. |
| Đơn kết thúc | Thu quyền phân tích, khóa chi tiết, tệp, ghi chú và tài liệu với nhà tuyển dụng. Chỉ danh sách lịch sử tối thiểu còn mở. Chỉ đơn WITHDRAWN mới có thể nộp lại khi tin còn tuyển. |

Khóa đơn trước khi khóa Offer và yêu cầu hủy. Kiểm tra cả phiên bản đơn và đối tượng. PostgreSQL đối chiếu cặp trạng thái khi commit. Worker chạy kiểm tra hạn mỗi 15 giây, kể cả khi công ty bị đình chỉ. Các thay đổi nghiệp vụ ghi lịch sử, Audit và Outbox trong cùng giao dịch. Bản nháp chỉ tăng phiên bản đơn và ghi Audit. Thư dùng bộ kiểm tra PDF/DOCX hiện có. DOCX xem dưới dạng văn bản, không giữ bố cục tài liệu.

## API đang chạy

Các đường dẫn sau tính từ `/api/v1/applications`. Gửi cookie phiên, Origin của ứng dụng và `X-HM-Request: 1` khi ghi. Sáu lệnh phát hành, phản hồi, thu hồi, tạo và phản hồi yêu cầu hủy, xác nhận tuyển cần `Idempotency-Key` là UUID. Lặp lại cùng nội dung và khóa trả biên nhận sau khi kiểm tra quyền. Dùng lại khóa cho nội dung khác trả 409. [API 01](../HireMind_DB_02/HireMind_API_01.json) là hợp đồng đề xuất. Chưa đồng nhất toàn bộ tiêu đề CSRF và định dạng lỗi.

| Đường dẫn | Đầu vào chính |
|---|---|
| GET /{id} | Trả danh sách offers, cancellations và chỉ tiêu cho người phụ trách cùng thông tin đơn. |
| POST /{id}/offers/draft | Multipart gồm phần JSON `data` giống khi gửi và `file` tùy chọn. |
| POST /{id}/offers | `expectedApplicationRev`, `effectiveJobVersionId`, `terms`, `expiresAt` và `letterId` tùy chọn. Các trường điều khoản gồm position, location, compensation, conditions, startDate. |
| GET /{id}/offers/{offer}/letter | Đọc qua Spring sau khi kiểm tra quyền và trạng thái tệp. Không công khai khóa lưu trữ. |
| POST /{id}/offers/{offer}/response | Phiên bản đơn và Offer, decision ACCEPT hoặc DECLINE. |
| POST /{id}/offers/{offer}/revoke | Phiên bản đơn và Offer, reason bắt buộc. |
| POST /{id}/offers/{offer}/cancellations | Phiên bản đơn và Offer, reason bắt buộc. |
| POST /{id}/cancellations/{request}/response | Phiên bản đơn và yêu cầu, decision CONFIRM, DISPUTE hoặc WITHDRAW. Phản đối cần reason. |
| POST /{id}/hire | Phiên bản đơn và Offer cùng offerId. |
| GET /offer-cases, POST /offer-cases/{request} | Danh sách vụ việc và kết luận có căn cứ, kiểm tra quyền quản trị. |

Tên trường phiên bản lần lượt là `expectedApplicationRev`, `expectedOfferRev`, `expectedRequestRev`. Lấy lại đơn sau khi nhận 409.

## Hộp thư và vận hành

- `GET /api/v1/notifications` trả 30 mục theo tài khoản và vai trò, phân trang bằng `before`. `POST /api/v1/notifications/read` nhận một `id` hoặc `through` theo mã mới nhất. `POST /api/v1/notifications/settings` nhận `email` dạng boolean.
- `GET /api/v1/notifications/stream` gửi tín hiệu SSE khi hộp thư thay đổi. Trình duyệt tải lại dữ liệu khi kết nối lại. Không đưa nội dung thư hay hồ sơ lên luồng. Liên kết mở đơn luôn kiểm tra quyền hiện tại.
- Worker xử lý riêng đích Notification của Outbox. Mỗi sự kiện chỉ tạo một mục cho mỗi người và vai trò. Đổi lịch chặn lời nhắc cũ. Sự kiện cũ trước V018 không phát email hồi tố.
- Kênh email tuyển dụng chỉ bật với máy chủ Mailpit trong Compose. Thư không chứa điều khoản, CV hoặc liên kết tệp. Lỗi kết nối được thử tối đa ba lần. Thư không rõ đã chuyển hay chưa mang trạng thái UNKNOWN, cần đối chiếu `delivery_key` với tiêu đề `X-HireMind-Delivery` trước khi quyết định gửi lại. Chưa có giao diện đối soát, SMTP sản xuất hay kiểm thử tải SSE.

## Kiểm tra

```powershell
backend\mvnw.cmd -f backend/pom.xml -B -ntp test
npm.cmd --prefix frontend run build
npm.cmd --prefix frontend test
npm.cmd --prefix tests/e2e test -- --workers=3
```

SubmissionTest dùng PostgreSQL trong Testcontainers. Playwright dùng hai vai trò, xác minh tải tệp riêng, nhận lời, hủy, thu hồi, nhắc lịch, SSE, đánh dấu đã đọc và phát lại sự kiện qua Mailpit. Xem [nhật ký](../progress/LOG.md) để đối chiếu kết quả.
