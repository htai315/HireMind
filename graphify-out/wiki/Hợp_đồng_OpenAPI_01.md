# Hợp đồng OpenAPI 01

> 51 nodes · cohesion 0.10

## Key Concepts

- **Spring Boot · Phạm vi API 01** (21 connections) — `docs/HireMind_DB_02/Backend_Spring_Boot_01.md`
- **API · Problem** (20 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **API · HM_SESSION** (20 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **API · X-CSRF-Token** (18 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **API · Idempotency-Key** (18 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **Offer · module 10** (16 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **createMatch · POST /analyses · Yêu cầu đối chiếu có nguồn** (11 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **submitApplication · POST /applications · Xác nhận ứng tuyển** (11 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **cancelAfterAcceptance · POST /applications/{applicationId}/offers/{offerId}/cancellations · Yêu cầu hủy sau nhận lời** (10 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **publishJob · POST /jobs/{jobId}/publish · Công bố JD đã duyệt** (10 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **respondCancellation · POST /applications/{applicationId}/cancellations/{requestId}/response · Phản hồi yêu cầu hủy** (10 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **respondOffer · POST /applications/{applicationId}/offers/{offerId}/response · Phản hồi Offer** (10 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **addVersion · POST /resumes/{resumeId}/versions · Gắn tệp vào CV của tôi** (9 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **approveExtension · POST /jobs/{jobId}/extensions/{reviewId}/approve · Duyệt gia hạn** (9 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **confirmHire · POST /applications/{applicationId}/hire · Công ty xác nhận đã tuyển** (9 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **pauseJob · POST /jobs/{jobId}/pause · Tạm ngừng nhận đơn** (9 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **replaceResume · POST /applications/{applicationId}/replace-resume · Thay CV khi còn APPLIED** (9 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **restrictJob · POST /jobs/{jobId}/restrictions · Đình chỉ xử lý tin** (9 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **resumeJob · POST /jobs/{jobId}/resume · Tiếp tục tin PAUSED** (9 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **revokeOffer · POST /applications/{applicationId}/offers/{offerId}/revoke · Thu hồi Offer còn hiệu lực** (9 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **sendOffer · POST /applications/{applicationId}/offers · Phát hành Offer** (9 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **withdrawApplication · POST /applications/{applicationId}/withdraw · Rút khi đủ điều kiện** (9 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **getAnalysis · GET /analyses/{taskId} · Mở báo cáo theo quyền hiện tại** (8 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **API · Application** (7 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- **getApplication · GET /applications/{applicationId} · Đọc tiến độ đơn** (6 connections) — `docs/HireMind_DB_02/HireMind_API_01.json`
- *... and 26 more nodes in this community*

## Relationships

- [Quyền AI theo mục đích](Quyền_AI_theo_mục_đích.md) (12 shared connections)
- [Đơn ứng tuyển và ATS](Đơn_ứng_tuyển_và_ATS.md) (10 shared connections)
- [Phân tích CV và bằng chứng](Phân_tích_CV_và_bằng_chứng.md) (9 shared connections)
- [Tin tuyển dụng và phiên bản JD](Tin_tuyển_dụng_và_phiên_bản_JD.md) (9 shared connections)
- [Tài khoản, tệp và liên kết dữ liệu](Tài_khoản,_tệp_và_liên_kết_dữ_liệu.md) (8 shared connections)
- [Phỏng vấn và lịch hẹn](Phỏng_vấn_và_lịch_hẹn.md) (3 shared connections)
- [Tính năng bổ sung cho ứng viên](Tính_năng_bổ_sung_cho_ứng_viên.md) (2 shared connections)
- [Kiểm tra thiết kế và hồi quy](Kiểm_tra_thiết_kế_và_hồi_quy.md) (2 shared connections)
- [Kiến trúc module](Kiến_trúc_module.md) (1 shared connections)
- [Tìm việc và màn hình công khai](Tìm_việc_và_màn_hình_công_khai.md) (1 shared connections)
- [Vòng đời đơn và đề nghị](Vòng_đời_đơn_và_đề_nghị.md) (1 shared connections)
- [Thông báo và kiểm duyệt](Thông_báo_và_kiểm_duyệt.md) (1 shared connections)

## Source Files

- `docs/HireMind_DB_02/Backend_Spring_Boot_01.md`
- `docs/HireMind_DB_02/HireMind_API_01.json`
- `docs/HireMind_DB_02/HireMind_Database_Design.docx`
- `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`

## Audit Trail

- EXTRACTED: 159 (83%)
- INFERRED: 33 (17%)
- AMBIGUOUS: 0 (0%)

---

*Part of the graphify knowledge wiki. See [index](index.md) to navigate.*