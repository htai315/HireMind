# M2-02 · Đăng, duyệt và tìm việc

## Thử qua trình duyệt

Khởi động Docker Desktop và chạy `python scripts/development/up.py` từ gốc dự án. Chỉ dùng dữ liệu giả lập theo P24. Có thể mở [Tìm việc](http://127.0.0.1:8080/jobs/) khi chưa đăng nhập. Danh sách ban đầu có thể trống. Bộ kiểm thử tự tạo và dọn tin riêng của từng lượt chạy.

1. Dùng tài khoản Nhà tuyển dụng có email công việc đã xác minh và đang phụ trách một [công ty đủ điều kiện](../m1/company.md). Mở [Quản lý tin](http://127.0.0.1:8080/jobs/manage/) từ trang tài khoản.
2. Chọn **Tạo tin**. Sáu bước gồm thông tin, lương và nơi làm, mô tả, yêu cầu, phúc lợi và xem trước. Giao diện tự lưu nháp sau 2,2 giây ngừng nhập. Đợi thông báo đã lưu trước khi rời trang. Có thể lưu bằng tay.
3. Thử tin Backend ở Hà Nội với lương 8–15 triệu gross/tháng. Mỗi dòng là một điều kiện. Viết `Java | Kotlin` cho một lựa chọn, `2: SQL | Git | Docker` cho hai trong ba. Tách bắt buộc và ưu tiên. Xem lại thông tin rồi xác nhận gửi duyệt.
4. Dùng Admin độc lập mở [Hàng chờ công bố](http://127.0.0.1:8080/jobs/manage/?filter=PUBLISH). Kiểm tra nội dung, trả sửa hoặc từ chối có lý do, hoặc duyệt công bố. Quản trị viên từng thuộc công ty không được duyệt tin của công ty đó. Chưa có cảnh báo mâu thuẫn bằng mô hình.
5. Tìm `ha noi` ở ô địa điểm và `Java` ở ô kỹ năng. Mức tối thiểu 10 triệu gross/tháng phải loại tin trên, mức 8 triệu phải tìm được. Khi sửa JD, khách vẫn thấy bản đã duyệt cho tới lúc công bố bản mới. So sánh hai phiên bản trên trang duyệt.
6. Thử tạm dừng, tiếp tục, xin gia hạn và đóng tin. Tin đã đóng chỉ có thể sao chép thành tin khác. Tin hết hạn trả HTTP 410 khi còn đủ các điều kiện hiển thị khác. Xem [M3-01](../m3/README.md) để thử nộp hồ sơ.

## Quyền quản trị trên môi trường thử

Không tạo Admin mặc định. Nếu cần thử bằng tay, dùng tài khoản quản trị thử riêng theo [M1-03](../m1/company.md#quyền-quản-trị-thử-nghiệm). Người vận hành có thể dùng SQL sau trên PostgreSQL cục bộ sau khi xác nhận đúng tài khoản thử. Chỉ giữ các dòng quyền cần thiết. Các quyền công ty và tài khoản không tự cấp quyền tin.

```sql
INSERT INTO admin_permissions(user_id,permission)
SELECT u.id,p.permission FROM users u
JOIN user_roles g ON g.user_id=u.id AND g.revoked_at IS NULL
JOIN roles r ON r.id=g.role_id AND r.code='ADMIN'
CROSS JOIN (VALUES ('JOB_REVIEW'),('JOB_EXTEND'),('JOB_RESTRICT')) p(permission)
WHERE u.email='reviewer@example.test' AND u.state='ACTIVE' AND u.email_verified_at IS NOT NULL
ON CONFLICT DO NOTHING;
```

| Quyền | Phạm vi |
|---|---|
| JOB_REVIEW | Duyệt công bố, trả sửa và từ chối JD |
| JOB_EXTEND | Quyết định yêu cầu gia hạn |
| JOB_RESTRICT | Đình chỉ tin hoặc gỡ đình chỉ có lý do |

## Giao diện API thực tế

| Đường dẫn | Hành vi |
|---|---|
| `GET /api/v1/jobs` | Khách được tìm, 12 tin/trang, trả `items` và `more`. Trang bắt đầu từ 0 |
| `GET /api/v1/jobs/{id}` | Chỉ công bố nội dung JD hiện hành. Trả 404 cho tin chưa công khai hoặc đang bị chặn |
| `GET /api/v1/jobs/manage` | Cần phiên đúng vai trò. Dùng `filter` và `page` cho danh sách, `id` cho chi tiết. Bản nháp chỉ dành cho bên phụ trách. Hiển thị tối đa 50 phiên bản gần nhất cùng bản hiện hành và 50 sự kiện mới nhất |
| `POST /api/v1/jobs/manage` | Lệnh JSON gồm `action`, `id` và `expectedRev` cho tin hiện có. Khi tạo mới bỏ hai trường định danh. Bắt buộc cookie phiên, Origin hợp lệ và `X-HM-Request: 1` |

Các lệnh nhà tuyển dụng gồm `save`, `submit`, `discard`, `withdraw`, `pause`, `resume`, `close`, `extend`. Xem cấu trúc `draft` trong [model.ts](../../frontend/src/jobs/model.ts). Sao chép dùng `source` và tạo mã mới. Gia hạn gửi `end` theo ISO 8601. Admin dùng `approve`, `return`, `reject`, `restrict`, `lift`. Gửi `review` đúng mã yêu cầu khi quyết định hoặc rút. Gửi `reason` khi trả sửa, từ chối, đình chỉ hoặc gỡ. Khi gặp 409, tải lại bản mới trước khi quyết định. Các đường dẫn riêng trong OpenAPI 01 vẫn là đề xuất.

## Dữ liệu và tìm kiếm

- [Flyway V008](../../backend/src/main/resources/db/migration/V008__job_publication.sql) lưu bản đang soạn trong `job_drafts`. Gửi duyệt tạo `job_versions`, các hàng lương, địa điểm, cây yêu cầu và một yêu cầu chờ. Mỗi tin tối đa một yêu cầu đang chờ. Trả sửa rồi gửi lại tạo phiên bản tiếp theo. Đổi vị trí sau công bố cần tin mới.
- [JobDesk](../../backend/src/main/java/com/hiremind/modules/job/internal/JobDesk.java) khóa tin, kiểm tra mã yêu cầu và số sửa đổi. Công bố thay `current_version_id`, cập nhật `job_search_documents` và ghi sự kiện cùng giao dịch. Tin đang mở giữ hạn. Duyệt gia hạn giữ trạng thái tạm dừng. Đóng tin vô hiệu hóa yêu cầu chờ. Bàn giao tư cách phụ trách cập nhật tin của cùng công ty.
- `job_state` tính hạn khi đọc. `public_jobs` chỉ chọn bản đã duyệt của tin đang mở, còn hạn, không đình chỉ, đúng người phụ trách và công ty hợp lệ. [JobController](../../backend/src/main/java/com/hiremind/modules/job/internal/JobController.java) tìm toàn văn với PostgreSQL, `unaccent` và GIN, đối chiếu đúng mã phiên bản. Từ khóa có dấu câu như C++ dùng tìm chuỗi. Không cần vector, LLM hoặc dịch vụ AI.
- Dùng `q`, `skill`, `location`, `office`, `allowed`, `position`, `company`, `work_mode`, `employment`, `level`, `noOffice`. Mức sàn `minimum` tính bằng VND và so đúng `basis`, `period`. `uncertain=true` cho phép thêm kết quả chưa đủ thông tin, có nhãn riêng. Không tự đổi gross/net hoặc quy đổi chu kỳ.
- M3-01 kiểm tra lại quyền, hạn và mã JD ngay khi nộp đơn. Màn hình tìm việc không cấp quyền nộp. Còn chờ ATS, xử lý phản ánh, thông báo và đối chiếu CV. Tìm kiếm kết hợp thuộc AI-05 và AI-06.

## Kiểm tra

Chạy các lệnh từ gốc dự án sau khi cài phụ thuộc theo [README](../../README.md). [JobTest](../../backend/src/test/java/com/hiremind/modules/job/internal/JobTest.java) chạy PostgreSQL riêng qua Testcontainers. [jobs.spec.ts](../../tests/e2e/jobs.spec.ts) dùng Compose và hai kích thước màn hình. Trên Windows có thể đặt `$env:HM_BROWSER_CHANNEL='msedge'`.

```powershell
backend\mvnw.cmd -f backend/pom.xml -B -ntp "-Dtest=JobTest" test
npm.cmd --prefix tests/e2e test -- jobs.spec.ts --workers=2
```
