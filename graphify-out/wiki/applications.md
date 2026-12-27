# applications

> God node · 115 connections · `docs/HireMind_DB_02/HireMind_Data_Dictionary.xlsx`

**Community:** [Đơn ứng tuyển và ATS](Đơn_ứng_tuyển_và_ATS.md)

## Connections by Relation

### belongs_to
- ERD 07 · Đơn ứng tuyển và hồ sơ đã gửi `EXTRACTED`

### constrains
- Nộp đơn · restrictions, applications `EXTRACTED`
- Offer · offers, applications `EXTRACTED`

### foreign_key_to
- [job_versions](job_versions.md) `EXTRACTED`
- [jobs](jobs.md) `EXTRACTED`
- [ai_tasks](ai_tasks.md) `EXTRACTED`
- candidates `EXTRACTED`
- resume_versions `EXTRACTED`
- offers `EXTRACTED`
- application_history `EXTRACTED`
- consent_grants `EXTRACTED`
- interview_rounds `EXTRACTED`
- application_snapshots `EXTRACTED`
- command_receipts `EXTRACTED`
- application_notes `EXTRACTED`
- offer_cancellation_requests `EXTRACTED`
- analytics_events `EXTRACTED`
- document_requests `EXTRACTED`
- job_change_acknowledgements `EXTRACTED`
- file_access_log `EXTRACTED`

### mentions
- SYS §07 · Nộp đúng một lần dù mất kết nối `EXTRACTED`
- DB §06 · Một lượt nộp giữ những gì? `EXTRACTED`
- Spring Boot · Luồng nộp đơn `EXTRACTED`
- SYS §17 · Hợp đồng đầu tiên cho giao diện `EXTRACTED`
- F §32 · Hợp đồng API cho luồng đầu tiên `EXTRACTED`
- Spring Boot · Quy ước triển khai `EXTRACTED`
- DB §01 · Bắt đầu từ một đơn ứng tuyển `EXTRACTED`
- DB §10 · Khi hai lệnh đến cùng lúc `EXTRACTED`
- DB §03 · Phân biệt ràng buộc và quyền `EXTRACTED`
- Spring Boot · Ranh giới mã nguồn `EXTRACTED`

### owned_by
- Application · module 08 `EXTRACTED`

### related_to
- F §17 · Vòng đời đơn ứng tuyển `INFERRED`

### shown_in
- ERD 10 · Quyền AI, tác vụ và dẫn chứng `EXTRACTED`
- ERD 13 · Kiểm duyệt, nhật ký và báo cáo `EXTRACTED`
- ERD 04 · Tệp và phiên bản CV `EXTRACTED`
- ERD 08 · Phỏng vấn và đánh giá `EXTRACTED`
- ERD 09 · Đề nghị nhận việc và hủy `EXTRACTED`

### state_of
- Đơn · OFFERED → OFFER_REVIEW · Hết hạn hoặc thu hồi `INFERRED`
- Đơn · SHORTLISTED / INTERVIEWED / OFFER_REVIEW → OFFERED · Recruiter phát hành Offer `INFERRED`
- Đơn · Chưa nộp / lần cũ WITHDRAWN → APPLIED · Xác nhận lượt mới `INFERRED`
- Đơn · OFFERED → OFFER_DECLINED · Ứng viên từ chối `INFERRED`
- Đơn · REVIEWING / SHORTLISTED / INTERVIEW_SCHEDULED / INTERVIEWED / OFFER_REVIEW → REJECTED · Recruiter dừng có xác nhận `INFERRED`
- Đơn · APPLIED / REVIEWING / SHORTLISTED / INTERVIEW_SCHEDULED / INTERVIEWED → WITHDRAWN · Ứng viên chủ động rút `INFERRED`
- Đơn · APPLIED → REVIEWING · Recruiter bắt đầu xem `INFERRED`
- Đơn · REVIEWING → SHORTLISTED · Recruiter chọn qua hồ sơ `INFERRED`
- Đơn · SHORTLISTED / INTERVIEWED → INTERVIEW_SCHEDULED · Recruiter gửi lịch `INFERRED`
- Đơn · INTERVIEW_SCHEDULED → Bước trước lịch · Từ chối lời mời, hủy buổi hoặc vắng `INFERRED`
- Đơn · INTERVIEW_SCHEDULED → INTERVIEWED · Recruiter ghi đã gặp `INFERRED`
- Đơn · OFFERED → OFFER_ACCEPTED · Ứng viên chấp nhận `INFERRED`
- Đơn · OFFER_ACCEPTED → HIRED · Công ty xác nhận `INFERRED`
- Đơn · OFFER_REVIEW → WITHDRAWN · Ứng viên dừng tham gia `INFERRED`
- Đơn · OFFER_ACCEPTED → CANCELLED_AFTER_ACCEPTANCE · Hoàn tất yêu cầu hủy `INFERRED`
- Đơn · APPLIED → WITHDRAWN và APPLIED trên mã mới · Thay nhanh CV `INFERRED`

### uses_table
- CAN-071 · Xác nhận nộp `EXTRACTED`
- CAN-070 · Xem trước `EXTRACTED`
- CAN-078 · Nộp lại sau rút `EXTRACTED`
- REC-090 · Đối chiếu yêu cầu `EXTRACTED`
- REC-091 · Mở dẫn chứng `EXTRACTED`
- REC-113 · Gửi đề nghị `EXTRACTED`
- CAN-065 · Ứng tuyển `EXTRACTED`
- CAN-066 · Chọn CV `EXTRACTED`
- CAN-067 · Tải CV mới lúc nộp `EXTRACTED`
- CAN-068 · Thư giới thiệu `EXTRACTED`
- CAN-074 · Chi tiết đơn `EXTRACTED`
- CAN-077 · Rút đơn `EXTRACTED`
- REC-089 · Tóm tắt có nguồn `EXTRACTED`
- REC-092 · Đánh dấu cần làm rõ `EXTRACTED`
- REC-093 · Gợi ý câu hỏi `EXTRACTED`
- REC-094 · Báo dẫn chứng sai `EXTRACTED`
- REC-095 · Yêu cầu kiểm tra lại `EXTRACTED`
- REC-115 · Thu hồi đề nghị chưa nhận `EXTRACTED`
- REC-119 · Xác nhận đã tuyển `EXTRACTED`
- CAN-072 · Danh sách đơn `EXTRACTED`
- *…and 42 more `uses_table` connection(s) not listed (lowest-degree first to go)*

---

*Part of the graphify knowledge wiki. See [index](index.md) to navigate.*