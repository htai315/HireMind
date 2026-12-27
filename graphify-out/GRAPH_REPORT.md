# HireMind · Tài liệu thiết kế

[Đồ thị ngoại tuyến](graph.html) · [Wiki](wiki/index.md) · [Nguồn](../README.md) · [Dựng lại](../tools/graphify/README.md)

- 1,142 nút, 4,563 liên kết, 29 cộng đồng. Đồ thị vô hướng phục vụ tra cứu.
- 4,346 liên kết trích trực tiếp và 217 liên kết suy luận. Đối chiếu nguồn trước khi áp dụng các liên kết suy luận.
- 349 thao tác (312 MVP), 208 quyết định, 36 màn hình, 80 ca nghiệm thu và 10 ca kiểm tra thiết kế.
- 19 module, 98 bảng, 864 cột và 221 dòng mô tả khóa ngoại. API 01 đề xuất 20 thao tác.
- **P38** áp dụng sáu mục đích AI theo System Design 01a §09. Quy định này thay cho Final v1.1 §38.
- F là Final v1.1, SYS là System Design 01a, DB là Database Design 02. Đọc các bản chỉnh sửa, bỏ qua bốn bản PDF trùng nguồn.
- Dựng cục bộ bằng Graphify và bộ đọc định dạng của HireMind. Không gọi API mô hình.

## Đường dẫn nên thử

- P38 → CAN-114 → consent_grants. Xem thêm T54, T77, CV_JD_MATCHING.
- T08 → CAN-071 → applications. Xem thêm command_receipts và submitApplication.
- Các liên kết từ operationId đến mã thao tác là suy luận theo mô tả nghiệp vụ.

# Graph Report - docs  (2026-12-26)

## Corpus Check
- 8 files · ~84,453 words
- Verdict: corpus is large enough that graph structure adds value.

## Summary
- 1142 nodes · 4563 edges · 29 communities
- Extraction: 95% EXTRACTED · 5% INFERRED · 0% AMBIGUOUS · INFERRED: 217 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Community Hubs (Navigation)
- Tìm việc và màn hình công khai
- Đơn ứng tuyển và ATS
- Doanh nghiệp và tư cách tuyển dụng
- Phỏng vấn và lịch hẹn
- Phân tích CV và bằng chứng
- Thông báo và kiểm duyệt
- Tin tuyển dụng và phiên bản JD
- Bàn giao và kiểm thử tin tuyển dụng
- Tài khoản, tệp và liên kết dữ liệu
- Hợp đồng OpenAPI 01
- Kỹ năng và dữ liệu danh mục
- Quy tắc tìm việc và đối chiếu
- Tính năng bổ sung cho ứng viên
- Quyền AI theo mục đích
- Nền tảng và khách truy cập
- Vòng đời đơn và đề nghị
- Kiểm tra thiết kế và hồi quy
- Ứng tuyển và hủy sau chấp nhận
- Quy tắc hồ sơ và CV
- Vận hành và đánh giá AI
- Phạm vi truy cập và kiểm duyệt
- Trình tự đối chiếu CV và JD
- Mốc triển khai và kiểm thử
- Quy tắc doanh nghiệp
- RAG và tạo JD
- Kiến trúc hệ thống
- Trợ lý nghề nghiệp
- Kiến trúc module
- Phạm vi HireMind

## God Nodes (most connected - your core abstractions)
1. `F §35 · Từ một mốc đến bằng chứng bàn giao` - 219 edges
2. `applications` - 115 edges
3. `job_versions` - 82 edges
4. `jobs` - 80 edges
5. `users` - 73 edges
6. `S02 · Chi tiết JD, tin liên quan, báo cáo` - 63 edges
7. `S04 · Đăng ký, đăng nhập và chọn không gian` - 52 edges
8. `files` - 52 edges
9. `F §06 · Từ khám phá đến hồ sơ cá nhân` - 48 edges
10. `ai_tasks` - 48 edges

## Surprising Connections (you probably didn't know these)
- `SYS §07 · Nộp đúng một lần dù mất kết nối` --related_to--> `submitApplication · POST /applications · Xác nhận ứng tuyển`  [INFERRED]
  docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx → docs/HireMind_DB_02/HireMind_API_01.json
- `createMatch · POST /analyses · Yêu cầu đối chiếu có nguồn` --related_to--> `CV_JD_MATCHING`  [INFERRED]
  docs/HireMind_DB_02/HireMind_API_01.json → docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx
- `getAnalysis · GET /analyses/{taskId} · Mở báo cáo theo quyền hiện tại` --related_to--> `CV_JD_MATCHING`  [INFERRED]
  docs/HireMind_DB_02/HireMind_API_01.json → docs/HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx
- `addVersion · POST /resumes/{resumeId}/versions · Gắn tệp vào CV của tôi` --supports--> `CAN-019 · Tải lên CV`  [INFERRED]
  docs/HireMind_DB_02/HireMind_API_01.json → docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx
- `createMatch · POST /analyses · Yêu cầu đối chiếu có nguồn` --supports--> `CAN-055 · Chọn CV và JD`  [INFERRED]
  docs/HireMind_DB_02/HireMind_API_01.json → docs/HireMind_Final_v1.1/HireMind_Final_v1.1.docx

## Communities (29 total, 0 thin omitted)

### Community 0 - "Tìm việc và màn hình công khai"
Cohesion: 0.08
Nodes (114): Auth · module 01, CAN-001 · Xem hồ sơ, CAN-002 · Sửa thông tin, CAN-003 · Đổi ảnh đại diện, CAN-004 · Giới thiệu cá nhân, CAN-005 · Học vấn, CAN-006 · Kinh nghiệm, CAN-007 · Kỹ năng (+106 more)

### Community 1 - "Đơn ứng tuyển và ATS"
Cohesion: 0.08
Nodes (94): Application · module 08, CAN-065 · Ứng tuyển, CAN-066 · Chọn CV, CAN-067 · Tải CV mới lúc nộp, CAN-068 · Thư giới thiệu, CAN-069 · AI viết thư giới thiệu, CAN-070 · Xem trước, CAN-071 · Xác nhận nộp (+86 more)

### Community 2 - "Doanh nghiệp và tư cách tuyển dụng"
Cohesion: 0.07
Nodes (90): ADM-001 · Tìm tài khoản, ADM-002 · Xem tư cách, ADM-003 · Khóa tư cách, ADM-004 · Khóa tài khoản, ADM-005 · Khôi phục, ADM-006 · Xem lịch sử biện pháp, ADM-007 · Hàng chờ, ADM-008 · Đối chiếu giấy tờ (+82 more)

### Community 3 - "Phỏng vấn và lịch hẹn"
Cohesion: 0.07
Nodes (88): CAN-081 · Danh sách lịch, CAN-082 · Chi tiết lịch, CAN-083 · Xác nhận lịch, CAN-084 · Từ chối lịch, CAN-085 · Đề nghị đổi lịch, CAN-086 · Lịch dạng tháng, CAN-087 · Nhắc lịch, CAN-088 · Lịch sử phỏng vấn (+80 more)

### Community 4 - "Phân tích CV và bằng chứng"
Cohesion: 0.10
Nodes (86): AI · module 11, CAN-019 · Tải lên CV, CAN-020 · Danh sách CV, CAN-021 · Xem trước, CAN-022 · Đổi tên, CAN-023 · Tải xuống CV của mình, CAN-024 · Gỡ khỏi thư viện, CAN-025 · Đặt mặc định (+78 more)

### Community 5 - "Thông báo và kiểm duyệt"
Cohesion: 0.08
Nodes (65): ADM-026 · Tiếp nhận báo cáo, ADM-027 · Phân loại, ADM-028 · Gộp báo cáo trùng, ADM-029 · Yêu cầu bổ sung, ADM-030 · Ghi nhận kết luận, ADM-031 · Thông báo kết quả, ADM-032 · Xem xét lại, ADM-046 · Xem tiến độ (+57 more)

### Community 6 - "Tin tuyển dụng và phiên bản JD"
Cohesion: 0.13
Nodes (62): ADM-017 · Lọc hàng chờ, ADM-018 · So sánh phiên bản, ADM-019 · Kiểm tra cảnh báo, ADM-020 · Trả sửa, ADM-021 · Từ chối, ADM-022 · Duyệt công bố, ADM-023 · Duyệt gia hạn, ADM-024 · Đình chỉ tin (+54 more)

### Community 7 - "Bàn giao và kiểm thử tin tuyển dụng"
Cohesion: 0.07
Nodes (55): D119 · Biểu mẫu tạo tin nhiều bước., D120 · Cho lưu bản nháp., D121 · Tự lưu bản nháp., D122 · Quản lý phiên bản JD., D123 · Giữ bản công khai còn hiệu lực khi bản mới đang chờ., D124 · Tách trạng thái tin khỏi trạng thái duyệt phiên bản., D125 · Một tin có thể có nhiều địa điểm., D126 · MVP chỉ dùng VND. (+47 more)

### Community 8 - "Tài khoản, tệp và liên kết dữ liệu"
Cohesion: 0.12
Nodes (55): DB §02 · Bản đồ 13 nhóm dữ liệu, DB §03 · Phân biệt ràng buộc và quyền, F §16 · Phát hành và trả lời Offer, F §28 · Ranh giới lưu trữ và sở hữu, F §64 · Nhà tuyển dụng / REC-001–009, F §73 · Nhà tuyển dụng / REC-110–119, F §86 · Tài liệu và hủy sau nhận lời, Bổ sung · Chưa có → PENDING · Gửi yêu cầu (+47 more)

### Community 9 - "Hợp đồng OpenAPI 01"
Cohesion: 0.10
Nodes (51): API · X-CSRF-Token, API · Idempotency-Key, API · AddVersionRequest, API · Analysis, API · Application, API · ApproveExtensionRequest, API · CancelAfterAcceptanceRequest, API · Cancellation (+43 more)

### Community 10 - "Kỹ năng và dữ liệu danh mục"
Cohesion: 0.11
Nodes (42): ADM-033 · Quản lý vị trí, ADM-034 · Cấp bậc, ADM-035 · Loại hình làm việc, ADM-036 · Địa điểm, ADM-037 · Kỹ năng chuẩn, ADM-038 · Tên tương đương, ADM-039 · Duyệt kỹ năng mới, ADM-040 · Vô hiệu mục và lưu lịch sử (+34 more)

### Community 11 - "Quy tắc tìm việc và đối chiếu"
Cohesion: 0.10
Nodes (34): D39 · Trích xuất JSON có cấu trúc và dẫn nguồn., D40 · Dùng chung danh mục kỹ năng., D41 · Đưa đánh giá CV vào MVP., D42 · Đo độ hoàn thiện bằng checklist công khai tiêu chí., D43 · Gợi ý sửa từng đoạn CV., D44 · Lưu lịch sử phân tích AI., D45 · Cho người dùng phản hồi kết quả AI., D46 · Hạn mức AI có thể cấu hình. (+26 more)

### Community 12 - "Tính năng bổ sung cho ứng viên"
Cohesion: 0.13
Nodes (25): CAN-111 · Xem các nguồn của kỹ năng, CAN-113 · Thống kê từng bản CV, CAN-115 · Phân tích kỹ năng của nhóm tin, CAN-116 · Xem và xác nhận các kỳ kinh nghiệm, CAN-117 · Chọn lý do ẩn tin hoặc công ty và hoàn tác, CAN-122 · Yêu cầu hoặc phản hồi hủy sau chấp nhận, F §109 · P33–P40 / Quy tắc bổ sung, F §41 · Kỹ năng theo mục tiêu nghề nghiệp (+17 more)

### Community 13 - "Quyền AI theo mục đích"
Cohesion: 0.21
Nodes (23): API · Grant, API · GrantMatchRequest, API · RevokeMatchRequest, CAN-114 · Cấp và thu hồi quyền AI theo mục đích, CV_IMPROVEMENT, CV_JD_MATCHING, CV_PARSING, Consent · module 17 (+15 more)

### Community 14 - "Nền tảng và khách truy cập"
Cohesion: 0.16
Nodes (23): D01 · Tập trung vào tuyển dụng ngành IT., D02 · Một tài khoản có thể có nhiều vai trò. Tách không gian làm việc., D03 · Thiết kế nhiều thành viên, MVP chỉ một Recruiter hoạt động ở mỗi công ty., D04 · Admin xác minh doanh nghiệp., D05 · Admin duyệt từng tin tuyển dụng., D06 · Recruiter chỉ xem hồ sơ đã nộp thuộc phạm vi mình phụ trách., D07 · Nhận CV có sẵn, hoãn trình tạo CV., D08 · Hỗ trợ email, mật khẩu và đăng nhập Google. (+15 more)

### Community 15 - "Vòng đời đơn và đề nghị"
Cohesion: 0.19
Nodes (23): D80 · Quản lý phỏng vấn trong MVP., D81 · Hỗ trợ nhiều vòng., D82 · Hỗ trợ online và trực tiếp., D83 · Ứng viên được đề xuất đổi lịch., D84 · Từ chối lịch không tự kết thúc đơn., D85 · Có lịch dạng Calendar trong MVP., D86 · Hoãn đồng bộ Google Calendar sang giai đoạn 2., D87 · Quản lý đề nghị tuyển dụng cơ bản trong MVP. (+15 more)

### Community 16 - "Kiểm tra thiết kế và hồi quy"
Cohesion: 0.18
Nodes (22): CAN-118 · Xem khác biệt và phản hồi JD mới, DB §12 · Từ lỗi đã tái hiện đến kiểm tra hồi quy, F §42 · Khi công ty sửa JD sau lúc nộp, F §45 · Từ Offer đến khi kết thúc đơn, KT01 · An chỉ cấp quyền đọc CV rồi chọn phân tích một tin., KT02 · Tạm dừng worker sau khi gửi yêu cầu. Thu quyền rồi cấp lại trước lúc trả kết quả., KT03 · Nộp v3, chấp nhận v4, công bố v5., KT04 · Hai thẻ cùng xác nhận, một thẻ gửi phản hồi v4 đã cũ. (+14 more)

### Community 17 - "Ứng tuyển và hủy sau chấp nhận"
Cohesion: 0.15
Nodes (22): CAN-121 · Rút đơn sau Offer mất hiệu lực, D68 · Cho tải CV mới ngay khi nộp., D69 · Thư giới thiệu là tùy chọn., D70 · Hoãn AI viết thư giới thiệu sang giai đoạn 2., D71 · Bắt buộc xem trước khi gửi., D72 · Giữ nguyên dữ liệu đã xác nhận lúc nộp., D73 · Mỗi cặp ứng viên và tin có tối đa một đơn hoạt động., D74 · Sau khi rút, được nộp lượt mới nếu tin còn mở và không có Offer còn hiệu lực hoặc đơn đang mở. (+14 more)

### Community 18 - "Quy tắc hồ sơ và CV"
Cohesion: 0.19
Nodes (20): D21 · Hồ sơ nghề nghiệp đầy đủ., D22 · Cho nhập tay và dùng AI điền hồ sơ., D23 · Ứng viên duyệt từng trường trước khi cập nhật từ AI., D24 · Tách mục dự án cá nhân khỏi kinh nghiệm., D25 · Phân biệt điều kiện bắt buộc với ưu tiên., D26 · Cho chọn nhiều vị trí mong muốn., D27 · Có thanh tiến độ hoàn thiện hồ sơ., D28 · Nộp khi có CV hợp lệ và đủ liên hệ, không bắt buộc hoàn thiện Profile. (+12 more)

### Community 19 - "Vận hành và đánh giá AI"
Cohesion: 0.12
Nodes (20): F §108 · P25–P32 / Quy tắc bổ sung, F §20 · Dữ liệu và vận hành, F §87 · T01–T10 / Nguồn và tìm kiếm, P25 · Bộ từ điển có lịch sử và hoàn tác. AI chỉ đề xuất từ mới., P26 · Thử lại tác vụ lỗi chỉ khi nguồn và quyền còn hiệu lực., P27 · Mức lương tối thiểu áp dụng theo cận dưới và cùng Gross hoặc Net., P28 · Lương thỏa thuận và loại lương chưa rõ chỉ hiện riêng khi người dùng chọn., P29 · Chặn ứng tuyển vào tin do chính người nộp quản lý trong MVP. (+12 more)

### Community 20 - "Phạm vi truy cập và kiểm duyệt"
Cohesion: 0.16
Nodes (19): F §105 · P01–P08 / Quy tắc bổ sung, F §107 · P17–P24 / Quy tắc bổ sung, F §19 · Kiểm duyệt và xử lý vi phạm, P01 · Danh sách mặc định, thêm Kanban dùng chung dữ liệu., P02 · Kéo thẻ chỉ mở hộp xác nhận. Có nút thay thế., P03 · Mỗi quyết định tuyển chọn áp dụng cho một đơn., P06 · Chỉ xem CV trong ứng dụng và xét quyền mỗi lần mở., P07 · Ngắt quyền xem hồ sơ khi đơn kết thúc, kể cả hủy sau chấp nhận. (+11 more)

### Community 21 - "Trình tự đối chiếu CV và JD"
Cohesion: 0.18
Nodes (19): 03 CV–JD matching, FastAPI, 1 Gửi CV + JD, 2 Ghi task, quyền, 3 202 + mã task, 4 Nhận tác vụ, React, 5 Trích xuất (+11 more)

### Community 22 - "Mốc triển khai và kiểm thử"
Cohesion: 0.26
Nodes (18): CAN-123 · So sánh nhiều việc, CAN-124 · Xem dữ liệu mẫu thị trường IT, F §112 · P57–P60 / Quy tắc bổ sung, F §25 · Lộ trình một người phát triển, F §50 · Đưa thay đổi vào từng mốc, F §94 · T71–T80 / Quyền và ngoại lệ, P57 · Lưu VND theo tháng, giờ hoặc dự án, cận công bố và cơ sở gross hoặc net. Không tự quy đổi., P59 · So sánh từ hai đến bốn tin, có nguồn, giữ khác biệt và dữ liệu chưa rõ. (+10 more)

### Community 23 - "Quy tắc doanh nghiệp"
Cohesion: 0.28
Nodes (17): D105 · Hồ sơ Recruiter tách biệt Candidate., D106 · Email công việc có thể khác email đăng nhập., D107 · Xác thực email công việc., D108 · Một Recruiter thuộc một công ty trong MVP., D109 · Có tài liệu xác minh doanh nghiệp., D110 · Kiểm tra trùng doanh nghiệp., D111 · Có danh mục công nghệ của doanh nghiệp., D112 · Hỗ trợ nhiều địa điểm doanh nghiệp. (+9 more)

### Community 24 - "RAG và tạo JD"
Cohesion: 0.37
Nodes (15): D138 · AI tạo bản nháp JD trong MVP., D139 · AI tách yêu cầu JD trong MVP., D140 · Chuẩn hóa bằng từ điển chung., D141 · Kiểm tra mâu thuẫn JD., D142 · Gợi ý cải thiện JD., D143 · Hoãn dịch JD sang giai đoạn 2., D144 · Recruiter phải xác nhận nội dung AI., D145 · Lưu lịch sử hỗ trợ JD. (+7 more)

### Community 25 - "Kiến trúc hệ thống"
Cohesion: 0.30
Nodes (12): 01 System Architecture, Dịch vụ email Hộp thư thử, React + TypeScript Giao diện, SSE, Spring Boot API Quyền và giao dịch, Google Đăng nhập, MinIO Tệp riêng, PostgreSQL + pgvector Đơn, chỉ mục, outbox (+4 more)

### Community 26 - "Trợ lý nghề nghiệp"
Cohesion: 0.45
Nodes (11): D100 · Ưu tiên luyện phỏng vấn bằng văn bản., D101 · Kho tri thức IT ở giai đoạn 2., D102 · Người dùng kiểm soát lịch sử hội thoại., D103 · Lộ trình học ở giai đoạn 3., D104 · Agentic RAG và gọi công cụ ở giai đoạn 2–3., D97 · Chatbot tìm việc ở giai đoạn 2., D98 · Hỏi đáp CV và JD ở giai đoạn 2., D99 · Luyện phỏng vấn AI ở giai đoạn 2. (+3 more)

### Community 27 - "Kiến trúc module"
Cohesion: 0.31
Nodes (10): DB §14 · Bảy bước triển khai theo phụ thuộc, 02 Module Architecture, React API và SSE, Điều phối ca sử dụng Spring Boot, Tác vụ nền Sự kiện đã ghi, Danh tính và tổ chức Auth · User Company · Recruiter, Quy trình tuyển dụng Job · Application Interview · Offer, Hồ sơ và tìm kiếm Candidate · Resume Skill · Search · AI (+2 more)

### Community 28 - "Phạm vi HireMind"
Cohesion: 0.29
Nodes (7): F §01 · HireMind giải quyết việc gì?, F §02 · Mục lục theo công việc, F §03 · Những gì nằm trong bản đầu, F §04 · An nộp đúng bản CV nào?, F §23 · Ranh giới giữa nghiệp vụ và AI, F §24 · Một lượt demo trong 10 phút, F §34 · Khi nào một tính năng được coi là xong?

## Knowledge Gaps
- **32 isolated node(s):** `SYS §18 · Các mặc định cần thử trên dữ liệu mẫu`, `DB §09 · Chỉ thử lại bên nhận bị lỗi`, `DB §13 · Lệnh nào đi vào giao dịch nào?`, `F §22 · AI có giúp người dùng tìm đúng việc?`, `F §31 · Khi nhiều thao tác xảy ra cùng lúc` (+27 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 32 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `F §35 · Từ một mốc đến bằng chứng bàn giao` connect `Bàn giao và kiểm thử tin tuyển dụng` to `Tìm việc và màn hình công khai`, `Đơn ứng tuyển và ATS`, `Doanh nghiệp và tư cách tuyển dụng`, `Phỏng vấn và lịch hẹn`, `Phân tích CV và bằng chứng`, `Thông báo và kiểm duyệt`, `Tin tuyển dụng và phiên bản JD`, `Tài khoản, tệp và liên kết dữ liệu`, `Kỹ năng và dữ liệu danh mục`, `Quy tắc tìm việc và đối chiếu`, `Quyền AI theo mục đích`, `Nền tảng và khách truy cập`, `Vòng đời đơn và đề nghị`, `Ứng tuyển và hủy sau chấp nhận`, `Vận hành và đánh giá AI`, `Phạm vi truy cập và kiểm duyệt`, `Mốc triển khai và kiểm thử`, `Quy tắc doanh nghiệp`, `RAG và tạo JD`?**
  _High betweenness centrality (0.434) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `F §35 · Từ một mốc đến bằng chứng bàn giao` (e.g. with `F §25 · Lộ trình một người phát triển` and `F §50 · Đưa thay đổi vào từng mốc`) actually correct?**
  _`F §35 · Từ một mốc đến bằng chứng bàn giao` has 2 INFERRED edges - model-reasoned connections that need verification._
- **What connects `SYS §18 · Các mặc định cần thử trên dữ liệu mẫu`, `DB §09 · Chỉ thử lại bên nhận bị lỗi`, `DB §13 · Lệnh nào đi vào giao dịch nào?` to the rest of the system?**
  _32 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `Tìm việc và màn hình công khai` be split into smaller, more focused modules?**
  _Cohesion score 0.07793820835274026 - nodes in this community are weakly interconnected._
- **Why does `applications` connect `Đơn ứng tuyển và ATS` to `Tìm việc và màn hình công khai`, `Doanh nghiệp và tư cách tuyển dụng`, `Phỏng vấn và lịch hẹn`, `Phân tích CV và bằng chứng`, `Thông báo và kiểm duyệt`, `Tin tuyển dụng và phiên bản JD`, `Tài khoản, tệp và liên kết dữ liệu`, `Tính năng bổ sung cho ứng viên`, `Vòng đời đơn và đề nghị`, `Ứng tuyển và hủy sau chấp nhận`?**
  _High betweenness centrality (0.137) - this node is a cross-community bridge._
- **Are the 17 inferred relationships involving `applications` (e.g. with `F §17 · Vòng đời đơn ứng tuyển` and `Đơn · Chưa nộp / lần cũ WITHDRAWN → APPLIED · Xác nhận lượt mới`) actually correct?**
  _`applications` has 17 INFERRED edges - model-reasoned connections that need verification._
- **Should `Đơn ứng tuyển và ATS` be split into smaller, more focused modules?**
  _Cohesion score 0.08213223518645618 - nodes in this community are weakly interconnected._