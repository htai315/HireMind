# jobs

> God node · 80 connections · `docs/HireMind_DB_02/HireMind_Data_Dictionary.xlsx`

**Community:** [Tin tuyển dụng và phiên bản JD](Tin_tuyển_dụng_và_phiên_bản_JD.md)

## Connections by Relation

### belongs_to
- ERD 06 · Tin, JD và cây yêu cầu `EXTRACTED`

### constrains
- JD · jobs.current_version_id `EXTRACTED`
- JD · jobs.state `EXTRACTED`

### foreign_key_to
- [applications](applications.md) `EXTRACTED`
- [job_versions](job_versions.md) `EXTRACTED`
- companies `EXTRACTED`
- offers `EXTRACTED`
- memberships `EXTRACTED`
- job_events `EXTRACTED`
- interview_rounds `EXTRACTED`
- job_search_documents `EXTRACTED`
- restrictions `EXTRACTED`
- moderation_cases `EXTRACTED`
- daily_metrics `EXTRACTED`
- analytics_events `EXTRACTED`
- job_change_acknowledgements `EXTRACTED`
- search_feedback `EXTRACTED`
- saved_jobs `EXTRACTED`
- search_history `EXTRACTED`
- evaluation_templates `EXTRACTED`

### mentions
- DB §05 · JD phải tìm được ngay khi công bố `EXTRACTED`
- SYS §17 · Hợp đồng đầu tiên cho giao diện `EXTRACTED`
- F §32 · Hợp đồng API cho luồng đầu tiên `EXTRACTED`

### owned_by
- Job · module 07 `EXTRACTED`

### shown_in
- ERD 13 · Kiểm duyệt, nhật ký và báo cáo `EXTRACTED`
- ERD 11 · Tìm kiếm, gợi ý và phản hồi `EXTRACTED`
- ERD 07 · Đơn ứng tuyển và hồ sơ đã gửi `EXTRACTED`
- ERD 08 · Phỏng vấn và đánh giá `EXTRACTED`
- ERD 09 · Đề nghị nhận việc và hủy `EXTRACTED`

### state_of
- Tin · UNPUBLISHED → OPEN · Duyệt bản đầu `INFERRED`
- Tin · OPEN → PAUSED · Recruiter tạm dừng `INFERRED`
- Tin · PAUSED → OPEN · Tiếp tục `INFERRED`
- Tin · OPEN / PAUSED → EXPIRED · Đủ hạn `INFERRED`
- Tin · EXPIRED → OPEN · Admin duyệt gia hạn `INFERRED`
- Tin · OPEN / PAUSED / EXPIRED → CLOSED · Recruiter đóng `INFERRED`
- Tin · Bất kỳ, kể cả CLOSED → Khóa xử lý · Admin đình chỉ `INFERRED`
- Tin · Đang bị khóa → Xét lại điều kiện · Gỡ biện pháp `INFERRED`

### uses_table
- CAN-039 · Tìm việc `EXTRACTED`
- CAN-040 · Lọc nâng cao `EXTRACTED`
- CAN-041 · Tìm theo nghĩa `EXTRACTED`
- CAN-044 · Tin tương tự `EXTRACTED`
- GUE-01 · Trang chủ `EXTRACTED`
- GUE-02 · Tìm việc `EXTRACTED`
- GUE-03 · Lọc nâng cao `EXTRACTED`
- GUE-04 · Danh sách tin `EXTRACTED`
- GUE-05 · Chi tiết tin `EXTRACTED`
- GUE-06 · Tin tương tự `EXTRACTED`
- GUE-10 · Việc theo kỹ năng `EXTRACTED`
- GUE-11 · Việc theo địa điểm `EXTRACTED`
- GUE-12 · Việc theo vị trí `EXTRACTED`
- ADM-022 · Duyệt công bố `EXTRACTED`
- REC-044 · Gửi duyệt `EXTRACTED`
- REC-052 · Tạm dừng `EXTRACTED`
- REC-053 · Tiếp tục `EXTRACTED`
- REC-054 · Đóng `EXTRACTED`
- REC-055 · Gia hạn `EXTRACTED`
- ADM-023 · Duyệt gia hạn `EXTRACTED`
- *…and 23 more `uses_table` connection(s) not listed (lowest-degree first to go)*

---

*Part of the graphify knowledge wiki. See [index](index.md) to navigate.*