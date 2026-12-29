# M3-01 · Xác nhận và xem bản nộp

## Chạy thử

Dùng dữ liệu giả lập theo P24. Khởi động Docker Desktop và chạy `python scripts/development/up.py`. Cần một [tin đang tuyển đã duyệt](../m2/jobs.md) và một [tài khoản ứng viên](../m1/account.md) riêng. Người đang phụ trách không thể tự nộp vào tin của mình kể cả khi đổi vai trò.

1. Mở [Tìm việc](http://127.0.0.1:8080/jobs/), chọn tin và bấm **Ứng tuyển**. Chọn phiên bản từ [thư viện](../m2/README.md) hoặc tải PDF/DOCX mới. Tệp mới được lưu riêng, chưa gửi cho công ty. Nếu thư viện đã đủ 10 CV, vào thư viện để thêm phiên bản.
2. Xác nhận email, nhập điện thoại và thư giới thiệu nếu muốn. Ô cho phép công ty dùng AI mặc định tắt. Có thể nộp ngay cả khi chưa hoàn thiện hồ sơ hoặc chưa phân tích CV.
3. Chọn **Xem trước hồ sơ** để kiểm tra tên công ty, phiên bản JD, toàn bộ tệp, thông tin liên hệ, thư và lựa chọn AI. Tích xác nhận rồi chọn **Xác nhận nộp**. Bản sửa đang chờ duyệt giữ nguyên JD công khai. Nếu bản mới đã được công bố, cần xem lại và xác nhận lần nữa.
4. Mở [Đơn đã gửi](http://127.0.0.1:8080/applications/) để xem mã đơn, lịch sử, CV, JD và thay đổi quyền phân tích của riêng lần nộp. Đổi liên hệ, thêm phiên bản hoặc gỡ CV khỏi thư viện không thay nội dung đơn cũ.
5. Chuyển sang tài khoản nhà tuyển dụng đang phụ trách. Từ [Quản lý tin](http://127.0.0.1:8080/jobs/manage/), chọn **Hồ sơ đã nhận**. Người phụ trách chỉ xem bản được nộp của đơn còn quyền. Tệp PDF hiển thị trong trình duyệt, DOCX ở dạng văn bản. Người nhận có thể đọc cả dữ liệu liên hệ nằm sẵn trong tệp. Chế độ xem trong trình duyệt không bảo đảm ngăn sao chép.
6. Đóng tin sẽ dừng nhận mới. Đình chỉ tin hoặc công ty còn chặn quyền đọc của người phụ trách. Sau bàn giao, người cũ mất quyền. Người mới chỉ có thể xem các mốc tối thiểu của đơn đã kết thúc.

## API đang chạy

Dùng phiên `HM_SESSION`. Yêu cầu ghi phải đến từ Origin đã cấu hình, có `Content-Type: application/json` và `X-HM-Request: 1` theo cơ chế dùng chung với M1. OpenAPI 01 đề xuất `X-CSRF-Token` và cấu trúc lỗi riêng. Chưa xác nhận tương thích toàn bộ hợp đồng đó.

| Lệnh | Dữ liệu và hành vi |
|---|---|
| `POST /api/v1/applications` | Cần `Idempotency-Key` UUID. Thân gồm `jobId`, `jobVersionId`, `resumeVersionId`, `email`, `confirmed=true`, `recruiterAnalysisAllowed` và `policyVersion=recruiter-1`. Có thể thêm `phone` và `coverLetter`. Thành công trả 201 với `applicationId`, trạng thái APPLIED và mã các phiên bản |
| `GET /api/v1/applications` | Lọc theo `job`, `resume` (mã phiên bản), `state`, `code` (một phần mã đơn), `day` (YYYY-MM-DD, giờ Việt Nam) và `page` từ 0, mỗi trang 20 đơn. Phạm vi phụ thuộc tài khoản và vai trò đang dùng |
| `GET /api/v1/applications/{id}` | Biên nhận, liên hệ đã xác nhận, JD lúc nộp, lịch sử công khai và tình trạng quyền AI |
| `GET /api/v1/applications/{id}/preview` | Kiểm tra quyền theo đơn trước và sau khi đọc kho riêng. Không cấp liên kết MinIO. Ghi nhật ký khi cho phép xem |
| `POST /api/v1/applications/{id}/consent` | Chính chủ gửi `allowed`, `policyVersion`, `jobVersionId` của bản đang áp dụng và mã `grantId` hiện hành khi thu hồi. Lần cấp mới có mã khác |

## Giao dịch và giới hạn

- [Migration V009](../../backend/src/main/resources/db/migration/V009__application_submission.sql) khóa phạm vi công ty, người phụ trách, tin và ứng viên. [SubmissionService](../../backend/src/main/java/com/hiremind/modules/application/internal/SubmissionService.java) kiểm tra lại sau khi khóa ở READ COMMITTED. Trigger kiểm tra trực tiếp khi thêm đơn. Chỉ có một lượt mở trên mỗi cặp ứng viên và tin.
- Khi mất phản hồi, gửi lại cùng mã và nội dung đã xác nhận. Máy chủ xác thực lại trước khi trả biên nhận cũ. Dùng lại mã với nội dung khác hoặc cố nộp trùng khi đang có đơn mở trả 409. Thông tin liên hệ được lưu riêng, CV và JD trỏ tới đúng phiên bản bất biến.
- Ghi đơn, ảnh chụp, lịch sử, lựa chọn AI, audit, biên nhận, Outbox và các hàng giao sự kiện trong cùng giao dịch. Chưa có tiến trình phát thư hay xử lý thống kê cho `ApplicationSubmitted`. Không gọi email, MinIO hoặc mô hình trong giao dịch ghi.
- Quyền `RECRUITER_ANALYSIS` gắn với đơn, công ty qua tin, bản CV và JD đã xác nhận. Tách biệt với quyền đọc và đối chiếu cá nhân. Từ chối AI vẫn cho phép bên nhận đọc thủ công. Xem [đối chiếu M4](../m4/README.md).
- Xem [M3-02](ats.md) để thử rút, nộp lại, thay CV, xét hồ sơ, bổ sung tài liệu và đổi điều kiện JD.

## Xác minh

[SubmissionTest](../../backend/src/test/java/com/hiremind/modules/application/internal/SubmissionTest.java) dùng PostgreSQL riêng để thử cạnh tranh, rollback và phân quyền. [jobs.spec.ts](../../tests/e2e/jobs.spec.ts) tạo dữ liệu giả lập qua Compose, nộp PDF và DOCX, đối chiếu phiên bản, sau đó dọn dữ liệu của từng ca.

```powershell
backend\mvnw.cmd -f backend/pom.xml -B -ntp test
npm.cmd --prefix frontend run build
npm.cmd --prefix frontend test
npm.cmd --prefix tests/e2e test -- --workers=3
```

Có thể đặt `$env:HM_BROWSER_CHANNEL='msedge'` trên Windows. Khi chạy cả bộ, [trình chạy Playwright](../../tests/e2e/run.mjs) chờ sang phút mới giữa hai lượt máy tính và điện thoại do hạn mức ghi chung của API. Chạy riêng `npm.cmd --prefix tests/e2e test -- jobs.spec.ts` sẽ chạy hai kích thước cùng lúc.
