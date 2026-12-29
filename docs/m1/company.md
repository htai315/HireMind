# M1-03 · Xác minh và bàn giao doanh nghiệp

[Đăng nhập](http://127.0.0.1:8080/account/) · [Hồ sơ hoặc hàng chờ](http://127.0.0.1:8080/company/) · [Mailpit](http://127.0.0.1:8025)

## Dùng thử tại máy

Chạy `python scripts/development/up.py` từ gốc dự án. Với môi trường đã có, chương trình bổ sung `MINIO_APP_PASSWORD` nếu thiếu và giữ các mật khẩu cũ. Tác vụ Compose `private-storage` tạo bucket và quyền giới hạn trong `verification/` rồi thoát với mã 0. Bảy dịch vụ còn lại chạy liên tục. Chỉ dùng thông tin và PDF giả lập theo P24.

1. Đăng ký hai tài khoản thử ở [S04](account.md). Chọn Nhà tuyển dụng hoặc chọn **Đăng ký thêm vai trò tuyển dụng** từ tài khoản Ứng viên rồi chuyển vai trò. Mở **Hồ sơ tuyển dụng**.
2. Tại S17, lưu chức danh, điện thoại và email công việc. Mở thư mới nhất trong Mailpit bằng trình duyệt đang đăng nhập đúng vai trò. Bấm xác nhận trong 15 phút. Thư mới vô hiệu hóa thư trước. Email đăng nhập vẫn giữ nguyên.
3. Tại S18, tra mã đăng ký, nhập liên hệ, căn cứ đại diện và nộp PDF. Mã được viết hoa và bỏ khoảng trắng, dấu chấm, gạch ngang. Khi trùng mã, liên hệ quản trị để đối chiếu. Hệ thống không tự gắn người gửi vào công ty.
4. Dùng một quản trị viên độc lập để xem S28. Tải chứng từ để đối chiếu, ghi lý do và chọn xác minh, bổ sung hoặc từ chối. Hồ sơ bổ sung có lượt duyệt mới. Sửa pháp lý sau khi xác minh giữ nguyên bản đã duyệt cho đến khi bản mới được duyệt. Đình chỉ hoạt động là một quyết định riêng.
5. Người phụ trách nhập email công việc đã xác minh của người nhận. Người nhận mở mục **Tiếp nhận bàn giao** để gửi chứng từ. Khi khuyết người phụ trách, một đại diện khác có thể nộp chứng từ bằng mã đăng ký. Admin phải đối chiếu trước khi duyệt. Nếu hồ sơ bị từ chối khi công ty còn khuyết người, hệ thống mở lại yêu cầu.
6. Tại S27, Admin có quyền tài khoản có thể tìm theo email đăng nhập, xem lịch sử biện pháp, khóa và mở khóa. Để chỉ dừng quyền doanh nghiệp, dùng **Khóa tư cách phụ trách** tại S28. Khóa tài khoản thu hồi phiên. Mở khóa không khôi phục phân công cũ.

## Quyền quản trị thử nghiệm

Không có Admin mặc định. [Bài kiểm thử trình duyệt](../../tests/e2e/company.spec.ts) tự tạo và dọn các tài khoản thử. Để thử tay trên máy phát triển riêng, đăng ký và xác minh một tài khoản thử độc lập `reviewer@example.test`. Người vận hành có quyền cơ sở dữ liệu có thể cấp vai trò và quyền bằng SQL sau trong PostgreSQL của môi trường thử. Chỉ thực hiện sau khi kiểm tra đúng tài khoản và môi trường. Đăng nhập lại và chọn **Quản trị viên**.

```sql
BEGIN;
INSERT INTO user_roles(user_id,role_id)
SELECT u.id,r.id FROM users u CROSS JOIN roles r
WHERE u.email='reviewer@example.test' AND u.state='ACTIVE'
  AND u.email_verified_at IS NOT NULL AND r.code='ADMIN'
ON CONFLICT DO NOTHING;
INSERT INTO admin_permissions(user_id,permission)
SELECT u.id,p.permission FROM users u CROSS JOIN
  (VALUES ('COMPANY_REVIEW'),('ACCOUNT_REVIEW')) p(permission)
WHERE u.email='reviewer@example.test' AND u.state='ACTIVE'
  AND u.email_verified_at IS NOT NULL
ON CONFLICT DO NOTHING;
COMMIT;
```

## API đang chạy

Dùng cookie và tiêu đề giống [API tài khoản](account.md). `POST /api/v1/auth/recruiter` chỉ cho phép ứng viên đăng ký vai trò tuyển dụng lần đầu. Đổi vai qua `POST /api/v1/auth/switch`. Các đường dẫn bên dưới dùng tiền tố `/api/v1/company`.

| Phương thức và đường dẫn | Nội dung |
|---|---|
| GET | Hồ sơ, công ty hiện tại, lời mời và kết quả bàn giao gần nhất hoặc hàng chờ theo quyền Admin |
| POST `/profile` | `email, title, phone` và `rev` khi chỉnh sửa |
| POST `/confirm` | `token` một lần gắn với người dùng và email công việc |
| GET `/check?code=...` | Kiểm tra trùng trước khi nộp |
| POST `/submit` | Multipart gồm `name, code, contact, basis, pdf` và `company, rev` khi gửi lại |
| GET `/documents/{id}` | Tải qua API, kiểm tra quyền từng lần, ghi audit, không chia sẻ URL MinIO |
| POST `/about` | `company, rev, about, website` |
| POST `/invite` | `company, rev, email, reason` |
| POST `/claim` | Multipart gồm `code, basis, pdf` |
| POST `/decision` | `company, rev, action, reason` và `target` là mã lượt xác minh hoặc bàn giao tương ứng |
| POST `/accounts/find` và `/accounts/change` | Tìm theo `email`, áp dụng `id, rev, lock, reason` với quyền ACCOUNT_REVIEW |

Quyết định doanh nghiệp dùng quyền COMPANY_REVIEW. Mã hành động gồm `VERIFIED`, `NEEDS_REVISION`, `REJECTED`, `SUSPEND`, `RESTORE`, `REMOVE_MEMBER`, `APPROVE_HANDOVER` và `REJECT_HANDOVER`. Người từng phụ trách, người nộp và người đang nhận bàn giao không thể tự duyệt. Khi bị từ chối do dữ liệu cũ, tải lại trước khi quyết định.

## Phạm vi kiểm chứng và phần tiếp theo

- [V004](../../backend/src/main/resources/db/migration/V004__company_verification.sql) và [V005](../../backend/src/main/resources/db/migration/V005__company_moderation.sql) tạo dữ liệu cần thiết cho xác minh và kiểm duyệt. Truy vấn `recruiting_companies` chỉ trả công ty đã xác minh, đang hoạt động và có người phụ trách hợp lệ. Lịch sử phân công được giữ lại. Mỗi lần bàn giao cập nhật tư cách trong cùng giao dịch. Thông báo hiện nằm trên trang sau khi tải lại.
- PDF tối đa 5 MiB, kiểm tra loại, dấu đầu và cuối, đối chiếu SHA-256 khi tải. Chưa có quét mã độc hoặc bộ phân tích cấu trúc PDF đầy đủ. Không dùng giấy tờ thật. Mailpit giữ thư thử. Tác vụ dọn tệp mồ côi sau sự cố tiến trình còn cần bổ sung.
- [CompanyTest](../../backend/src/test/java/com/hiremind/modules/company/internal/CompanyTest.java) dùng PostgreSQL biệt lập. [M3-01](../m3/README.md) đã thay bảng mô phỏng bằng quan hệ ứng viên, tin và đơn của Flyway. CompanyTest và SubmissionTest kiểm tra xung đột P55, quyền người cũ, người nhận và phạm vi đơn còn hiệu lực. Tiếp tục thử cạnh tranh giữa nộp và bàn giao khi mở rộng ATS. Không cấp quyền CV hay quyền AI theo P38 khi duyệt doanh nghiệp.
- Ảnh, địa điểm, danh mục công nghệ, trang công khai và thông báo đa kênh chưa thuộc luồng kiểm thử này.
