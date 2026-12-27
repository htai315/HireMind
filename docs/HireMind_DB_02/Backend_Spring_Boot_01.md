# HireMind · Backend Spring Boot 01

**Mục tiêu của bản này** là nối DB 02 với 20 thao tác HTTP đầu tiên. Ứng dụng chưa được khởi tạo. Đây là hợp đồng đề xuất để phát triển và kiểm tra các luồng đã sửa ở DB 02.

## Ranh giới mã nguồn

```text
com.hiremind
  bootstrap/                   Cấu hình API và tiến trình worker
  workflow/                    Điều phối lệnh qua nhiều module
  infrastructure/
    transaction/               Giao dịch, đồng hồ và kiểm soát phiên bản
    idempotency/               Tra cứu khóa, biên nhận và dấu nội dung
    outbox/                    Nhận việc, thử lại và thu hồi lượt giữ
  modules/
    application/
      api/                     SubmitApplication, WithdrawApplication, ApplicationView
      events/                  ApplicationSubmitted, ApplicationWithdrawn
      internal/
        domain/                Trạng thái và chính sách nộp lại
        service/               Kiểm tra quyền, điều kiện và chuyển bước
        persistence/           Truy vấn khóa và ghi PostgreSQL
        web/                   Bộ điều khiển, đầu vào và ánh xạ lỗi
    offer/                     Tương tự application
    ...                        17 module còn lại theo System Design 01a
```

Mỗi module chỉ xuất api và events. Chỉ lớp điều phối gọi nhiều module trong cùng giao dịch. Không cho repository của Offer ghi trực tiếp bảng applications. Kiểm thử kiến trúc bắt lỗi chu trình, import internal giữa hai module và truy cập bảng ngoài phạm vi ghi. Bộ điều khiển chỉ trả thành công sau khi giao dịch hoàn tất.

## Luồng nộp đơn

1. Xác thực phiên, xác định ứng viên và kiểm tra quyền. Chuẩn hóa đầu vào rồi lập dấu nội dung. Tra biên nhận theo actor, operation và Idempotency-Key. Trùng khóa khác nội dung trả 409. Trùng nội dung vẫn phải kiểm tra quyền trước khi trả lại.
2. Mở giao dịch ghi READ COMMITTED. Nếu cần dành trước khóa, ghi biên nhận tạm trong cùng giao dịch, xử lý tranh chấp bằng INSERT ON CONFLICT và đọc lại sau khi chờ. Không tạo biên nhận thành công trong giao dịch độc lập.
3. Gọi lock_submission_scope(jobId, candidateId). Trong câu SQL tiếp theo đọc lại quyền, hạn, quyết định đình chỉ, JD, CV, người phụ trách và đơn trước. Trigger khi INSERT kiểm tra lại để bảo vệ cả đường ghi trực tiếp.
4. Với thay CV, kiểm tra rev và APPLIED, rút lượt cũ trước khi thêm mới. Khi nộp, ghi applications, application_snapshots, application_history, consent_events và consent_grants nếu đã được cấp. Audit ghi mã hành động, không ghi nội dung CV.
5. Ghi outbox_events và outbox_deliveries cho từng bên nhận. Chỉ tạo tác vụ Recruiter khi có đúng quyền. Cập nhật biên nhận. Nếu bất kỳ bước nào lỗi, rollback cả lượt cũ và lượt mới. Không gọi FastAPI, email hoặc MinIO trong khi giữ khóa.
6. Giao dịch thành công mới trả 201. Khi gặp deadlock, thử lại toàn bộ lệnh có khóa gửi lại với số lần giới hạn. Lỗi 409 do phiên bản cũ cần yêu cầu xem lại.

## Ranh giới các giao dịch còn lại

| Ca sử dụng | Trình tự ghi | Điều cần kiểm tra |
|---|---|---|
| Công bố JD | Duyệt đúng phiên bản → publish_job → kiểm tra kết quả → commit | Từ khóa cập nhật đồng bộ. Giữ hạn cũ khi tin đang mở. Lệnh đã ghi JobPublished, tránh ghi lần hai. |
| Tiếp tục hoặc gia hạn | Khóa đối tượng, xét quyền → resume_job hoặc approve_extension → Audit và sự kiện | Ghi người thực hiện từ phiên. Không xóa hạn chế độc lập. |
| Offer | Khóa đơn → kiểm tra rev → khóa Offer → ghi Offer → chuyển đơn → ghi lịch sử, Audit, Outbox | Kiểm tra cặp trạng thái có thể lỗi lúc commit. Phải flush theo đúng thứ tự, không phụ thuộc thứ tự tự động của ORM. |
| Hủy sau nhận | Khóa đơn, Offer và yêu cầu → xác minh bên phản hồi → cập nhật yêu cầu và đơn trong cùng giao dịch | Không cho người tạo tự xác nhận. Chỉ chuyển HIRED khi không còn yêu cầu cản trở. |
| Hoàn tất tác vụ AI | Khóa đơn nếu có, quyền theo thứ tự mã, tác vụ → kiểm tra lượt giữ → ghi đoạn, nhận xét, dẫn chứng → SUCCEEDED → hoàn tất lượt giữ | Sai nguồn hoặc mất quyền phải rollback. Tạo bản ghi lỗi kỹ thuật ở giao dịch khác sau rollback. |

## Quy ước triển khai

- Cơ sở dữ liệu là nguồn trạng thái. Dùng SQL tường minh cho lệnh cần khóa, hàm PostgreSQL và cập nhật theo rev. Tắt tự tạo hoặc sửa schema từ ORM khi đã chuyển sang migration. Không tăng rev hai lần trên applications và offers.
- Chỉ Spring có kết nối dữ liệu nghiệp vụ. Chỉ xử lý tác vụ đã được cấp phạm vi. API luôn kiểm tra quyền hiện tại trước khi đọc và trước khi cấp lại nội dung từ cache.
- Định danh actor, company, admin lấy từ phiên và tư cách đang hoạt động. Đọc dữ liệu ngoài phạm vi trả 404. Tác vụ đã biết nhưng không cho phép thực hiện trả 403. Không trả chuỗi lỗi SQL nguyên bản.
- SQLSTATE 23505 cần phân loại theo ràng buộc. Ví dụ xung đột đơn mở trả 409, còn trùng khóa lệnh thì tra lại biên nhận. Các lỗi SUBMISSION_RESTRICTED, STALE_JOB, OFFER_DEADLINE và OFFER_APPLICATION_OUT_OF_SYNC cần mã ngữ nghĩa ổn định và mã theo dõi.
- Kiểm tra truy cập tài liệu theo chủ thể và quyền mỗi lần mở. Trigger xác minh ID nguồn và tọa độ, không thể tự chứng minh đoạn văn đúng nguyên bản. Worker phải lấy nội dung từ đúng tệp, đối chiếu dấu nội dung và dựng câu trích trên máy chủ.

## Thứ tự triển khai module

| Bước | Module và kết quả cần đạt | Điều kiện nghiệm thu |
|---|---|---|
| 1 | Auth, User, Company, Recruiter và quyền tối thiểu của Moderation | Vai trò, công ty và người phụ trách hợp lệ. Khóa phiên và tư cách tách biệt. |
| 2 | Candidate, Resume, Storage, Skill | Hồ sơ, kỹ năng, tệp READY và phiên bản cùng chủ. |
| 3 | Job, Moderation, Search | Đăng, duyệt, lọc từ khóa, đình chỉ, tiếp tục, gia hạn. |
| 4 | Application, Consent | Nộp, thay CV, ATS, ảnh chụp và lựa chọn AI. Kiểm thử khóa với hai phiên và gửi lại. |
| 5 | Interview, Offer | Lịch, vòng, gửi và phản hồi đề nghị, xử lý hủy. |
| 6 | AI, Search | Cấp quyền theo mục đích, truy xuất có nguồn và gợi ý. Core vẫn chạy nếu mô hình lỗi. |
| 7 | Notification, Analytics và hoàn thiện quản trị | Đối soát email, tải bù SSE, số liệu và quyền sau đóng đơn. |

Audit, Outbox, phân quyền, nhật ký và kiểm thử tích hợp áp dụng từ bước 1. Những phần Storage, Consent và Notification cần cho các bước sớm được làm ngay khi phát sinh phụ thuộc.

## Phạm vi API 01

Tiền tố chung là `/api/v1`. Định nghĩa chi tiết trong HireMind_API_01.json. Chưa bao gồm toàn bộ xác thực, tải tệp, lịch, bảng điều khiển, quản trị và các API nội bộ của worker.

| Module | Phương thức và đường dẫn | Nghiệp vụ |
|---|---|---|
| Resume | `POST /resumes/{resumeId}/versions` | Gắn tệp vào CV của tôi |
| Job | `POST /jobs/{jobId}/publish` | Công bố JD đã duyệt |
| Job | `POST /jobs/{jobId}/pause` | Tạm ngừng nhận đơn |
| Job | `POST /jobs/{jobId}/resume` | Tiếp tục tin PAUSED |
| Job | `POST /jobs/{jobId}/extensions/{reviewId}/approve` | Duyệt gia hạn |
| Moderation | `POST /jobs/{jobId}/restrictions` | Đình chỉ xử lý tin |
| Application | `POST /applications` | Xác nhận ứng tuyển |
| Application | `POST /applications/{applicationId}/replace-resume` | Thay CV khi còn APPLIED |
| Application | `GET /applications/{applicationId}` | Đọc tiến độ đơn |
| Application | `POST /applications/{applicationId}/withdraw` | Rút khi đủ điều kiện |
| Consent | `POST /consents/cv-jd-matching` | Cho phép một cặp CV và JD |
| Consent | `POST /consents/cv-jd-matching/{grantId}/revoke` | Thu quyền đối chiếu |
| AI | `POST /analyses` | Yêu cầu đối chiếu có nguồn |
| AI | `GET /analyses/{taskId}` | Mở báo cáo theo quyền hiện tại |
| Offer | `POST /applications/{applicationId}/offers` | Phát hành Offer |
| Offer | `POST /applications/{applicationId}/offers/{offerId}/response` | Phản hồi Offer |
| Offer | `POST /applications/{applicationId}/offers/{offerId}/revoke` | Thu hồi Offer còn hiệu lực |
| Offer | `POST /applications/{applicationId}/offers/{offerId}/cancellations` | Yêu cầu hủy sau nhận lời |
| Offer | `POST /applications/{applicationId}/cancellations/{requestId}/response` | Phản hồi yêu cầu hủy |
| Offer | `POST /applications/{applicationId}/hire` | Công ty xác nhận đã tuyển |
