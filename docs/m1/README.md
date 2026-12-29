# M1-01 · Danh tính, vai trò và phiên

Xem [M1-02 · Tài khoản và đăng nhập](account.md) để chạy giao diện và kiểm thử các API dùng sáu bảng này.

Migration `V002__identity_and_sessions.sql` tạo nhóm 01 của Database Design 02 trên nền `V001`.

## Phạm vi

- `users` giữ tài khoản dùng chung, email ở dạng chuẩn hóa, trạng thái tài khoản và số phiên bản `rev`.
- `roles` là danh mục ba vai trò hệ thống gồm `CANDIDATE`, `RECRUITER` và `ADMIN`.
- `user_roles` lưu lịch sử cấp và thu vai trò. Chỉ có một cấp còn hiệu lực cho cùng cặp tài khoản và vai trò nhờ chỉ mục một phần `ix_01_03_1`.
- `auth_identities` tách nhà cung cấp `LOCAL` và `GOOGLE`. Danh tính nội bộ bắt buộc có `password_hash`, còn Google không được giữ mật khẩu nội bộ.
- `sessions` chỉ giữ `token_hash`, vai trò đang chọn và thời hạn. Mã phiên gốc không được lưu trong database.
- `verification_tokens` phục vụ `SIGNUP`, `RESET`, `LINK` và `WORK`, có thời hạn và trạng thái đã tiêu thụ.

Các khóa ngoại dùng `ON DELETE RESTRICT` để giữ lịch sử tài khoản. Migration không seed tài khoản, mật khẩu hay token. Việc đăng ký, đăng nhập, khôi phục và chuyển tư cách thuộc M1-02.

## Kiểm tra

Từ gốc dự án, khi Docker Compose đang chạy:

```powershell
python -B -X utf8 tests/integration/m1_01.py
```

Script kiểm tra sự tồn tại của sáu bảng, các constraint, chín chỉ mục được thiết kế và chạy một giao dịch probe có rollback. Probe bao gồm vai trò đang hoạt động, cấp lại sau khi thu, hai loại auth identity, thời hạn phiên, mục đích token và khóa xóa tài khoản đang được tham chiếu.

Migration là forward-only. Nếu cần phục hồi, khôi phục database từ backup trước khi chạy migration. Không sửa `V002` sau khi đã được áp dụng trên môi trường dùng chung.
