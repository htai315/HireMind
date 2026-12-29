# M1-02 · Tài khoản và đăng nhập

[Trang tài khoản](http://127.0.0.1:8080/account/) · [Mailpit](http://127.0.0.1:8025) · [Cơ sở dữ liệu](README.md)

## Thử tại máy

1. Từ gốc dự án chạy `python scripts/development/up.py`. Dùng đúng địa chỉ `http://127.0.0.1:8080` cho cả trang và liên kết email. Dùng dữ liệu giả lập theo P24.
2. Mở **Tài khoản → Đăng ký**. Nhập email chưa dùng, chẳng hạn `an@example.test`. Mở thư trong Mailpit và theo liên kết. Người có quyền xem Mailpit đọc được mọi liên kết thử. Chỉ dùng trên máy phát triển riêng.
3. Điền tên hiển thị, chọn Ứng viên hoặc Nhà tuyển dụng rồi đặt mật khẩu từ 12 đến 128 ký tự. Sau khi xác minh, đăng nhập bằng email đó. Thử **Quên mật khẩu** trong cửa sổ khác để kiểm tra phiên cũ bị thu hồi.
4. Một tài khoản mới chỉ có một vai trò. Ứng viên có thể chọn **Đăng ký thêm vai trò tuyển dụng** rồi chuyển không gian. Quyền phụ trách doanh nghiệp cần [xác minh riêng ở M1-03](company.md).
5. Mẫu `/demo/` vẫn dùng dữ liệu giả trong tab. Đổi vai trên trang đó không thay đổi phiên đăng nhập.

Các nút đăng ký và khôi phục đều trả thông báo chung. Nếu không có thư, kiểm tra địa chỉ, luồng đang chọn và tình trạng Mailpit. Đăng ký lại với tài khoản đã xác minh không phát thư đăng ký. Tài khoản chỉ dùng Google không nhận thư đặt lại mật khẩu nội bộ.

## API

Đường dẫn gốc `/api/v1/auth`. Gửi JSON cùng nguồn, `Origin` khớp `HM_ORIGIN` và `X-HM-Request: 1` khi POST. Trình duyệt lưu cookie `HM_SESSION`. Không gửi mã tài khoản hoặc mã công ty để xác định người thực hiện.

| Phương thức và đường dẫn | Đầu vào | Thành công |
|---|---|---|
| POST `/register`, `/forgot` | `email` | 202, đưa thư đủ điều kiện vào hàng đợi sau khi giao dịch kết thúc |
| POST `/verify` | `token`, `displayName`, `password`, `role` | 200, kích hoạt tài khoản và cấp CANDIDATE hoặc RECRUITER |
| POST `/reset` | `token`, `password` | 200, đổi mật khẩu LOCAL và thu mọi phiên cũ |
| POST `/login` | `email`, `password` | 200, đặt cookie mới |
| GET `/me` | Cookie | 200, `id`, `email`, `displayName`, `activeRole`, `roles` |
| POST `/switch` | `role` đã cấp | 200, đổi mã phiên và giữ hạn cũ |
| POST `/logout` | Cookie | 200, thu phiên hiện tại và xóa cookie |
| GET `/options` | Không cần phiên | 200, `google` báo có cấu hình |
| POST `/google/start` | `role` cho đăng nhập hoặc `link=true` và `password` cho liên kết | 200, URL Google và cookie tạm HM_GOOGLE |
| GET `/google/callback` | `state`, `code`, cookie tạm | 303 về `/account/` hoặc báo lỗi qua `?google=existing` hoặc `?google=failed` |

Lỗi 401 khi thông tin đăng nhập hoặc phiên không hợp lệ, 403 khi bị chặn quyền hoặc nguồn, 422 cho dữ liệu và liên kết không hợp lệ, 429 khi vượt hạn mức, 503 nếu chưa cấu hình Google. Các lỗi nghiệp vụ trả `code`, `message` và `trace`. Bộ lọc đầu vào chỉ trả `code`.

## Phiên và giới hạn

- V003 thêm ba mã danh mục. Không tạo tài khoản quản trị. Kiểm tra tài khoản ACTIVE, email đã xác minh, hạn phiên và quyền chưa bị thu trên máy chủ. Các module sau cần kiểm tra thêm phân công, xung đột lợi ích và quyền trên từng tài nguyên theo T31 và T35.
- Mật khẩu dùng PBKDF2-HMAC-SHA256 với 600.000 vòng và salt riêng. Mã phiên và mã xác minh dùng 32 byte ngẫu nhiên. PostgreSQL lưu bản băm SHA-256 của mã. Phiên tồn tại 12 giờ, cookie HttpOnly, SameSite=Lax và Secure khi dùng HTTPS.
- Liên kết nằm sau dấu `#`, được gỡ khỏi thanh địa chỉ sau khi đọc. Mã có hạn 15 phút, gắn với mục đích, tài khoản và email. Sử dụng thành công vô hiệu hóa các mã còn lại cùng mục đích. Khóa tài khoản và cập nhật có điều kiện ngăn hai yêu cầu cùng dùng một mã.
- Mỗi phút giới hạn 120 yêu cầu thay đổi theo IP qua Nginx, 8 lần đăng nhập theo email, 4 yêu cầu thư mỗi mục đích và 6 lần hoàn tất mỗi mã. Bộ đếm, trạng thái chuyển hướng và hàng đợi thư nằm trong bộ nhớ một API. Khi API khởi động lại cần yêu cầu lại thư chưa gửi hoặc bắt đầu lại Google. Chưa có hàng đợi bền vững, kiểm toán đầy đủ hay SMTP ngoài Mailpit.
- Cấu hình Compose mặc định chỉ mở web và giao diện thư thử trên 127.0.0.1. Đặt `MAILPIT_PORT` nếu cần. Với Vite riêng, đặt `HM_ORIGIN` đúng nguồn Vite rồi tạo lại API. Overlay test dùng 18080 và 18025. Overlay production là bản xem trước, không mở hộp thư, cần `HM_PROD_ORIGIN` HTTPS và cấu hình gửi thư thực trước khi triển khai.

## Google

Tạo OAuth client loại ứng dụng web theo [hướng dẫn OpenID Connect của Google](https://developers.google.com/identity/openid-connect/openid-connect). Đăng ký chính xác URI `http://127.0.0.1:8080/api/v1/auth/google/callback` hoặc URI tương ứng với nguồn đã chọn. Lưu `GOOGLE_CLIENT_ID` và `GOOGLE_CLIENT_SECRET` trong `.env` cục bộ rồi chạy `docker compose up -d --wait api`. Không đưa bí mật vào Git hoặc frontend. Khi thiếu cấu hình, giao diện ẩn nút Google.

Máy chủ đối chiếu state một lần, cookie trình duyệt và phiên ban đầu trong 5 phút. Đổi code bằng PKCE, xác minh chữ ký ID token với khóa Google và kiểm tra issuer, audience, thời hạn, nonce, subject và email đã xác minh. Tài khoản đã liên kết được nhận diện theo GOOGLE và subject. Email trùng không tự liên kết. Hãy đăng nhập tài khoản cũ rồi chọn **Liên kết Google**, xác nhận mật khẩu và chọn đúng email.

## Kiểm thử

Cần Docker cho Maven vì Testcontainers chạy PostgreSQL có pgvector riêng. Playwright chạy trên Compose cục bộ và cần quyền chạy `docker compose exec`. Gán `HM_BASE_URL` và `HM_MAIL_URL` khi đổi địa chỉ. Với project test, đặt thêm `COMPOSE_PROJECT_NAME` và `COMPOSE_FILE` trỏ đúng bộ Compose.

```powershell
backend\mvnw.cmd -f backend/pom.xml -B -ntp test
npm.cmd --prefix frontend test
npm.cmd --prefix frontend run build
$env:HM_BROWSER_CHANNEL='msedge'
npm.cmd --prefix tests/e2e test -- account.spec.ts
```

[Kiểm thử trình duyệt](../../tests/e2e/account.spec.ts) dùng email ngẫu nhiên miền .test, dọn bản ghi PostgreSQL của tài khoản thử và để thư thử trong Mailpit. [Kiểm thử Java](../../backend/src/test/java/com/hiremind/modules/auth/internal/) dùng phản hồi mô phỏng tại bước trao đổi mã Google và kiểm tra riêng các trường của token. Chưa xác nhận trao đổi với máy chủ Google thật.
