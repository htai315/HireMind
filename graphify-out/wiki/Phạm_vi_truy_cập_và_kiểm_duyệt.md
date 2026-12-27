# Phạm vi truy cập và kiểm duyệt

> 19 nodes · cohesion 0.16

## Key Concepts

- **F §19 · Kiểm duyệt và xử lý vi phạm** (10 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P54 · Kết thúc đơn thì khóa quyền xem hồ sơ. Tách dữ liệu tuyển dụng và tiếp nhận.** (10 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **SYS §16 · Ai mở được tài liệu nào?** (9 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **F §105 · P01–P08 / Quy tắc bổ sung** (8 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **F §107 · P17–P24 / Quy tắc bổ sung** (8 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P07 · Ngắt quyền xem hồ sơ khi đơn kết thúc, kể cả hủy sau chấp nhận.** (6 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P23 · Bàn giao phải xác minh, chặn tự xử lý đơn, thu quyền cũ và cấp quyền mới cùng lúc.** (6 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P06 · Chỉ xem CV trong ứng dụng và xét quyền mỗi lần mở.** (5 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P20 · Một vai trò Admin trong MVP, chia quyền tác vụ và ghi nhật ký.** (5 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P21 · Khóa riêng tư cách tuyển dụng khi vi phạm chỉ thuộc công ty.** (5 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **SYS §08 · Sự kiện nào được phép chạy lại?** (5 connections) — `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- **P18 · Dùng SSE và hộp thư trong ứng dụng, tải lại khi mất kết nối.** (4 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P19 · Nhắc trước 24 giờ và 1 giờ, cho tùy chỉnh.** (4 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P22 · Đình chỉ ẩn tin, ngắt truy cập hồ sơ và dừng nhắc lịch liên quan.** (4 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P01 · Danh sách mặc định, thêm Kanban dùng chung dữ liệu.** (3 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P02 · Kéo thẻ chỉ mở hộp xác nhận. Có nút thay thế.** (3 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P03 · Mỗi quyết định tuyển chọn áp dụng cho một đơn.** (3 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P17 · Theo dõi số đơn và số ứng viên riêng theo từng tin.** (3 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`
- **P08 · Tóm tắt có dẫn nguồn theo từng đơn, hoãn chat tự do sang GĐ 2.** (2 connections) — `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`

## Relationships

- [Bàn giao và kiểm thử tin tuyển dụng](Bàn_giao_và_kiểm_thử_tin_tuyển_dụng.md) (12 shared connections)
- [Đơn ứng tuyển và ATS](Đơn_ứng_tuyển_và_ATS.md) (9 shared connections)
- [Thông báo và kiểm duyệt](Thông_báo_và_kiểm_duyệt.md) (8 shared connections)
- [Doanh nghiệp và tư cách tuyển dụng](Doanh_nghiệp_và_tư_cách_tuyển_dụng.md) (5 shared connections)
- [Quy tắc doanh nghiệp](Quy_tắc_doanh_nghiệp.md) (3 shared connections)
- [Quyền AI theo mục đích](Quyền_AI_theo_mục_đích.md) (2 shared connections)
- [Kiểm tra thiết kế và hồi quy](Kiểm_tra_thiết_kế_và_hồi_quy.md) (2 shared connections)
- [Phỏng vấn và lịch hẹn](Phỏng_vấn_và_lịch_hẹn.md) (2 shared connections)
- [Ứng tuyển và hủy sau chấp nhận](Ứng_tuyển_và_hủy_sau_chấp_nhận.md) (1 shared connections)
- [Tin tuyển dụng và phiên bản JD](Tin_tuyển_dụng_và_phiên_bản_JD.md) (1 shared connections)
- [Phân tích CV và bằng chứng](Phân_tích_CV_và_bằng_chứng.md) (1 shared connections)
- [Tìm việc và màn hình công khai](Tìm_việc_và_màn_hình_công_khai.md) (1 shared connections)

## Source Files

- `docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx`
- `docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx`

## Audit Trail

- EXTRACTED: 74 (97%)
- INFERRED: 2 (3%)
- AMBIGUOUS: 0 (0%)

---

*Part of the graphify knowledge wiki. See [index](index.md) to navigate.*