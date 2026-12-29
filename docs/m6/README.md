# M6-01 · Lịch phỏng vấn theo đơn

Xem thêm [Offer và thông báo](offers.md) để thử thư mời nhận việc, hộp thư, email cục bộ và SSE.

## Thử với hai tài khoản

1. Dùng dữ liệu giả lập, [tạo một đơn](../m3/README.md) và vào [Danh sách đơn](http://127.0.0.1:8080/applications/) bằng tài khoản phụ trách tin. Chọn **Bắt đầu xem xét**, sau đó **Chọn qua hồ sơ**.
2. Trong chi tiết đơn, mở **Tạo vòng và mời phỏng vấn**. Ghi tên vòng, giờ bắt đầu, thời lượng, hạn trả lời nếu cần và chọn liên kết HTTPS hoặc địa chỉ gặp. Trang dùng múi giờ trình duyệt. Khi hai bên ở múi giờ khác nhau, chi tiết hiển thị thêm giờ của người xem.
3. Ứng viên vào [Lịch phỏng vấn](http://127.0.0.1:8080/applications/?calendar=1), chọn tháng, ngày có chấm xanh rồi mở buổi hẹn. Thử xác nhận và **Đề nghị đổi giờ**. Người phụ trách mở lại đơn để trả lời. Mở lại đường dẫn cũ để kiểm tra thông báo phiên bản cũ và giờ mới.
4. Thử từ chối một đề nghị đổi giờ. Cả hai bên phải xác nhận lại trước giờ gốc để tiếp tục. Thử hủy cả buổi, hoặc từ chối lời mời ở vòng sau, rồi kiểm tra trạng thái và lịch sử đơn.
5. Sau khi buổi đã xác nhận kết thúc, người phụ trách mở **Ghi kết quả buổi gặp**. Có thể ghi nhận xét riêng và từng tiêu chí kèm câu hỏi. Chỉ phần phản hồi được đánh dấu công bố mới hiện phía ứng viên. Nếu ghi vắng phải có căn cứ. Kết quả không tự chuyển thành từ chối hồ sơ.
6. Mở **Nhắc lịch trên trang** trong lịch tháng để chọn từng mốc trước 24 giờ hoặc 1 giờ. Worker đưa mốc còn hiệu lực vào [hộp thư](http://127.0.0.1:8080/applications/?notifications=1) theo từng tài khoản. Email tuyển dụng có thể tắt theo vai trò. Chưa đồng bộ lịch ngoài.

## Quy tắc

| Tình huống | Kết quả |
|---|---|
| Gửi lời mời từ SHORTLISTED hoặc INTERVIEWED | Lưu bước trước, JD hiệu lực, vòng, phiên bản và thời điểm UTC kèm múi giờ gốc. Đơn chuyển sang INTERVIEW_SCHEDULED. Mỗi đơn có tối đa một lịch đang mở. |
| Không xác nhận lời mời trước hạn | Hạn mặc định là giờ bắt đầu. Máy chủ chặn xác nhận từ đúng hạn, kể cả trước lượt chạy Worker. Worker đóng lịch và khôi phục bước trước. |
| Đề nghị đổi giờ khi đã xác nhận | Lưu yêu cầu riêng, dừng nhắc. Hạn là mốc sớm nhất giữa hạn trả lời, giờ gốc và giờ đề nghị. Chỉ bên còn lại được trả lời yêu cầu hiện hành. |
| Đồng ý giờ mới | Giữ vòng, thay phiên bản lịch, vô hiệu đường dẫn thao tác cũ. Chỉ tạo các mốc nhắc còn ở tương lai. |
| Từ chối hoặc hết hạn đổi giờ | Nếu giờ gốc còn ở tương lai, chờ cả hai xác nhận lại. Hết giờ thì quay về bước trước vòng. Không tự ghi vắng. |
| Từ chối lời mời, hủy buổi hoặc ghi vắng | Trở về bước trước vòng và giữ kết quả các vòng trước. Khi rút hoặc từ chối đơn, hủy lịch cùng lời nhắc và yêu cầu đổi còn mở. |
| Ghi hoàn thành | Chuyển sang INTERVIEWED. Có thể mở vòng tiếp. Nhận xét và đánh giá tiêu chí chỉ dành cho người phụ trách có quyền xem đơn. |

Giao dịch khóa đơn, kiểm tra lại phiên, vai trò, người phụ trách và phiên bản. Lịch sử đơn, Audit và Outbox được ghi trong cùng giao dịch. Worker kiểm tra hết hạn mỗi 15 giây. Mốc nhắc được kiểm tra lại với lịch đang hiệu lực và quyền hiện tại khi đọc. Cảnh báo trùng giờ trên chi tiết đơn chỉ xét lịch của người xem và không nêu thông tin buổi khác.

## API triển khai

Dùng cookie phiên, Origin của ứng dụng và tiêu đề `X-HM-Request: 1` khi gửi JSON. Đường dẫn dưới đây tính từ `/api/v1/applications`.

- `GET /calendar?from=...&to=...` trả các buổi đang mở có giờ bắt đầu trong khoảng từ `from` đến trước `to`. Dùng thời gian ISO 8601 có độ lệch UTC, thông thường là một tháng.
- `GET /calendar/reminders` và `POST /calendar/reminders` đọc hoặc thay cả hai lựa chọn, ví dụ `{"day":true,"hour":true}`.
- `GET /{id}` trả `rev` và `interviews` theo thứ tự vòng và phiên bản mới nhất trước. `GET /{id}` có thể được mở lại khi nhận lỗi 409. Ứng viên không nhận trường ghi chú riêng hoặc đánh giá nội bộ.
- `POST /{id}/interviews` nhận `action`, `expectedRev` và các trường bên dưới. Thành công trả 204. Gửi UUID `slot` khi tác động lên buổi đã có. Máy chủ xác minh lại kể cả khi tải trang trước giờ hết hạn.

| action | Dữ liệu |
|---|---|
| INVITE | `topic`, `start`, `zone` theo IANA, `minutes`, `mode` ONLINE hoặc ONSITE, `place` và `due` tùy chọn |
| CONFIRM, DECLINE, CANCEL | Xác nhận hoặc xác nhận lại, ứng viên từ chối lời mời, người phụ trách hủy buổi |
| REQUEST_CHANGE | `start`, `zone`, `reason` và `due` tùy chọn |
| ACCEPT_CHANGE, DECLINE_CHANGE | `request` bằng UUID `request_id` của đề nghị đang chờ |
| COMPLETE | `reason` riêng, `criteria` gồm tên `name`, câu hỏi `question` và ghi chú `note`. Chỉ gửi `feedback` khi muốn công bố |
| NO_SHOW | `reason` riêng bắt buộc |

## Kiểm tra

Chạy từ gốc với Docker Desktop đã sẵn sàng. Flyway V015 và V016 thêm lịch, yêu cầu đổi giờ, nhắc và hạn phản hồi.

```powershell
backend\mvnw.cmd -f backend/pom.xml -Dtest=SubmissionTest test
docker compose up -d --build --wait --wait-timeout 180
npm.cmd --prefix tests/e2e test -- jobs.spec.ts --workers=1
```

SubmissionTest dùng PostgreSQL thật trong Testcontainers. Playwright kiểm tra trên máy tính và điện thoại bằng dữ liệu giả lập. Xem bằng chứng và phần còn lại của M6 trong [nhật ký bàn giao](../progress/LOG.md).
