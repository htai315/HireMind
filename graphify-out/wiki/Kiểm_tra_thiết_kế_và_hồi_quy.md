# Kiểm tra thiết kế và hồi quy

> 22 nodes · cohesion 0.18

## Key Concepts

- **SYS §20 · Mười ca kiểm tra trước khi bàn giao** (22 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **DB §12 · Từ lỗi đã tái hiện đến kiểm tra hồi quy** (12 connections) — `docs/HireMind_DB_02/HireMind_Database_Design.docx`
- **P53 · Thêm trạng thái kết thúc CANCELLED_AFTER_ACCEPTANCE, giữ lịch sử đồng ý.** (12 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P45 · Phân loại sửa JD sau nộp, lưu bản gốc và lần xác nhận thay đổi độc lập.** (10 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **F §45 · Từ Offer đến khi kết thúc đơn** (8 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **REC-139 · Ghi nhận, phản hồi hủy sau chấp nhận** (8 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **F §42 · Khi công ty sửa JD sau lúc nộp** (7 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **CAN-118 · Xem khác biệt và phản hồi JD mới** (6 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **T61 · Sau nộp, JD v4 giảm lương. An chưa phản hồi** (6 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **T69 · Hai bên xác nhận hủy sau nhận lời** (6 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **SYS §10 · Ba phiên bản JD cùng tồn tại** (5 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **SYS §12 · Hủy sau khi đã nhận lời** (5 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **KT10 · Bàn giao xong khi tin còn bị khóa và Offer quá hạn.** (4 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **KT01 · An chỉ cấp quyền đọc CV rồi chọn phân tích một tin.** (3 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **KT02 · Tạm dừng worker sau khi gửi yêu cầu. Thu quyền rồi cấp lại trước lúc trả kết quả.** (3 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **KT03 · Nộp v3, chấp nhận v4, công bố v5.** (3 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **KT04 · Hai thẻ cùng xác nhận, một thẻ gửi phản hồi v4 đã cũ.** (3 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **KT05 · Lời mời chưa nhận, đến đúng giờ khi worker chưa chạy.** (3 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **KT06 · Đề nghị đổi giờ bị bỏ quên, cả hai giờ đã qua.** (3 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **KT07 · Yêu cầu hủy và xác nhận HIRED cùng lúc.** (3 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **KT08 · Quá 72 giờ chưa trả lời rồi Admin ghi kết quả sau xác minh.** (3 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **KT09 · Lan rời công ty ACTIVE, người thay thế có đơn xung đột.** (3 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`

## Relationships

- [Đơn ứng tuyển và ATS](Đơn_ứng_tuyển_và_ATS.md) (13 shared connections)
- [Mốc triển khai và kiểm thử](Mốc_triển_khai_và_kiểm_thử.md) (10 shared connections)
- [Phỏng vấn và lịch hẹn](Phỏng_vấn_và_lịch_hẹn.md) (6 shared connections)
- [Tin tuyển dụng và phiên bản JD](Tin_tuyển_dụng_và_phiên_bản_JD.md) (5 shared connections)
- [Tài khoản, tệp và liên kết dữ liệu](Tài_khoản,_tệp_và_liên_kết_dữ_liệu.md) (5 shared connections)
- [Doanh nghiệp và tư cách tuyển dụng](Doanh_nghiệp_và_tư_cách_tuyển_dụng.md) (4 shared connections)
- [Quyền AI theo mục đích](Quyền_AI_theo_mục_đích.md) (3 shared connections)
- [Phạm vi truy cập và kiểm duyệt](Phạm_vi_truy_cập_và_kiểm_duyệt.md) (2 shared connections)
- [Hợp đồng OpenAPI 01](Hợp_đồng_OpenAPI_01.md) (2 shared connections)
- [Tính năng bổ sung cho ứng viên](Tính_năng_bổ_sung_cho_ứng_viên.md) (1 shared connections)
- [Ứng tuyển và hủy sau chấp nhận](Ứng_tuyển_và_hủy_sau_chấp_nhận.md) (1 shared connections)
- [Vòng đời đơn và đề nghị](Vòng_đời_đơn_và_đề_nghị.md) (1 shared connections)

## Source Files

- `docs/HireMind_DB_02/HireMind_Database_Design.docx`
- `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`

## Audit Trail

- EXTRACTED: 88 (92%)
- INFERRED: 8 (8%)
- AMBIGUOUS: 0 (0%)

---

*Part of the graphify knowledge wiki. See [index](index.md) to navigate.*