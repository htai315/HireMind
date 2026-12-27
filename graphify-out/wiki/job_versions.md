# job_versions

> God node · 82 connections · `docs/HireMind_DB_02/HireMind_Data_Dictionary.xlsx`

**Community:** [Tin tuyển dụng và phiên bản JD](Tin_tuyển_dụng_và_phiên_bản_JD.md)

## Connections by Relation

### belongs_to
- ERD 06 · Tin, JD và cây yêu cầu `EXTRACTED`

### constrains
- JD · job_versions.state `EXTRACTED`

### foreign_key_to
- [applications](applications.md) `EXTRACTED`
- [jobs](jobs.md) `EXTRACTED`
- [ai_tasks](ai_tasks.md) `EXTRACTED`
- offers `EXTRACTED`
- requirements `EXTRACTED`
- job_reviews `EXTRACTED`
- consent_grants `EXTRACTED`
- job_events `EXTRACTED`
- interview_rounds `EXTRACTED`
- job_search_documents `EXTRACTED`
- source_chunks `EXTRACTED`
- job_embeddings `EXTRACTED`
- job_salaries `EXTRACTED`
- job_change_acknowledgements `EXTRACTED`
- job_locations `EXTRACTED`
- recommendation_items `EXTRACTED`

### owned_by
- Job · module 07 `EXTRACTED`

### related_to
- SYS §10 · Ba phiên bản JD cùng tồn tại `INFERRED`
- F §29 · Bản nào được dùng ở bước nào? `INFERRED`

### shown_in
- ERD 10 · Quyền AI, tác vụ và dẫn chứng `EXTRACTED`
- ERD 11 · Tìm kiếm, gợi ý và phản hồi `EXTRACTED`
- ERD 07 · Đơn ứng tuyển và hồ sơ đã gửi `EXTRACTED`
- ERD 08 · Phỏng vấn và đánh giá `EXTRACTED`
- ERD 09 · Đề nghị nhận việc và hủy `EXTRACTED`

### state_of
- JD · PENDING_REVIEW → APPROVED · Admin duyệt `INFERRED`
- JD · DRAFT / PENDING_REVIEW → Dừng công bố · Tin mẹ đóng `INFERRED`
- JD · DRAFT → PENDING_REVIEW · Gửi `INFERRED`
- JD · PENDING_REVIEW → WITHDRAWN · Rút yêu cầu `INFERRED`
- JD · PENDING_REVIEW → CHANGES_REQUESTED / REJECTED · Admin trả sửa hoặc từ chối `INFERRED`

### uses_table
- GUE-01 · Trang chủ `EXTRACTED`
- GUE-02 · Tìm việc `EXTRACTED`
- GUE-03 · Lọc nâng cao `EXTRACTED`
- GUE-04 · Danh sách tin `EXTRACTED`
- GUE-05 · Chi tiết tin `EXTRACTED`
- GUE-06 · Tin tương tự `EXTRACTED`
- ADM-022 · Duyệt công bố `EXTRACTED`
- CAN-123 · So sánh nhiều việc `EXTRACTED`
- REC-044 · Gửi duyệt `EXTRACTED`
- REC-052 · Tạm dừng `EXTRACTED`
- REC-053 · Tiếp tục `EXTRACTED`
- REC-054 · Đóng `EXTRACTED`
- REC-055 · Gia hạn `EXTRACTED`
- REC-143 · Xác định thay đổi và theo dõi xác nhận JD `EXTRACTED`
- ADM-023 · Duyệt gia hạn `EXTRACTED`
- CAN-124 · Xem dữ liệu mẫu thị trường IT `EXTRACTED`
- REC-039 · Tạo tin `EXTRACTED`
- REC-040 · Lưu nháp `EXTRACTED`
- REC-041 · Sửa tin `EXTRACTED`
- REC-042 · Xóa nháp `EXTRACTED`
- *…and 31 more `uses_table` connection(s) not listed (lowest-degree first to go)*

---

*Part of the graphify knowledge wiki. See [index](index.md) to navigate.*