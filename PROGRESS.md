# Tiến độ HireMind

[Bảng lọc ngoại tuyến](docs/progress/index.html) · [Sổ công việc](docs/progress/tasks.csv) · [Nhật ký bàn giao](docs/progress/LOG.md) · [Hướng dẫn cập nhật](docs/progress/README.md)

## Bàn giao hiện tại · 29/12/2026

**Đã xong M6-01 trong môi trường phát triển.** Xem [phỏng vấn](docs/m6/README.md) và [Offer, thông báo](docs/m6/offers.md). Tại [Danh sách đơn](http://127.0.0.1:8080/applications/), người phụ trách có thể gửi đề nghị từ đơn qua hồ sơ, đã phỏng vấn hoặc cần xem lại sau hết hạn hay thu hồi. Mở [hộp thư](http://127.0.0.1:8080/applications/?notifications=1) và [Mailpit](http://127.0.0.1:8025/) để thử với dữ liệu giả lập.

**Quyết định và giới hạn.** Nhận lời chưa chuyển HIRED. Khi có yêu cầu hủy, khóa xác nhận tuyển tới khi xử lý xong. Tranh chấp hoặc quá 72 giờ chuyển cho Admin có quyền OFFER_REVIEW. Các thư nghiệp vụ chỉ gửi đến Mailpit trong Compose. Thư UNKNOWN cần đối soát thủ công. Chưa có SMTP sản xuất, giao diện theo dõi lỗi gửi REC-132 hay mẫu đánh giá lập trước REC-137. Các API đề xuất còn chờ so khớp tiêu đề CSRF và lỗi.

**Tiếp theo là M7-01** về quản trị, báo cáo và bảo vệ dữ liệu. Ưu tiên kiểm tra quyền khi bàn giao và đình chỉ nhiều lớp (ADM-061–062, KT09–10), sau đó đến báo cáo, khiếu nại và nhật ký. Chưa triển khai bộ đánh giá AI-07. M1-02 chờ Google thật, BASE-09 chờ CI. Dùng [hướng dẫn M5](docs/m5/README.md) khi cần chuẩn bị lại mô hình cục bộ.

**Kiểm chứng ngày 29/12.** Java 81/81, Vitest 14/14, Playwright 24/24. Lộ trình 18/22, MVP 206/312, nghiệm thu 60/80, kiểm tra thiết kế 4/10. Xem [nhật ký](docs/progress/LOG.md). Thay đổi M0–M6 và AI chưa commit.

Các dòng nền tảng, đầu việc lộ trình, thao tác, API và ca thử có thể cùng mô tả một tính năng. Đọc từng phạm vi riêng để tránh đếm trùng. Mẫu số của lộ trình là số đầu việc đã tách, không phải phần trăm hoàn thành sản phẩm.

<!-- progress:start -->

## Tình hình theo phạm vi

| Phạm vi | Hoàn tất | Đang làm | Chờ kiểm tra | Bị chặn | Chưa làm |
|---|---:|---:|---:|---:|---:|
| Nền tảng | 9/10 | 0 | 1 | 0 | 0 |
| Lộ trình | 18/22 | 0 | 1 | 0 | 3 |
| Thao tác MVP | 206/312 | 0 | 12 | 0 | 94 |
| Thao tác GĐ 2 | 0/34 | 0 | 0 | 0 | 34 |
| Thao tác GĐ 3 | 0/3 | 0 | 0 | 0 | 3 |
| API đề xuất | 0/20 | 0 | 13 | 0 | 7 |

| Bộ kiểm thử | Đạt | Đang chạy | Không đạt | Bị chặn | Chưa chạy |
|---|---:|---:|---:|---:|---:|
| Nghiệm thu | 60/80 | 0 | 0 | 0 | 20 |
| Kiểm tra thiết kế | 4/10 | 0 | 0 | 0 | 6 |

## Đang xử lý, chờ kiểm tra hoặc bị chặn

| Mã | Việc | Trạng thái | Ghi chú hoặc điều kiện hoàn tất |
|---|---|---|---|
| BASE-09 | Xác nhận kết quả bốn workflow trên GitHub | Chờ kiểm tra | Chưa có lượt chạy tại thời điểm tra cứu. Cần lưu liên kết kết quả khi có. |
| M1-02 | Đăng ký, đăng nhập, khôi phục và chuyển tư cách | Chờ kiểm tra | S04 và API Auth. Maven 11/11, Playwright 18/18. Google mới thử mô phỏng, chờ OAuth thật. T31/T35 cần thêm dữ liệu nghiệp vụ. |
| ADM-019 | Kiểm tra cảnh báo | Chờ kiểm tra | ExperienceCheck và jobs.spec.ts · cảnh báo theo quy tắc dẫn hai đoạn mâu thuẫn về kinh nghiệm ở bước xem trước và duyệt. Chưa có đánh giá JD bằng mô hình sinh. |
| ADM-061 | Xử lý doanh nghiệp khuyết người phụ trách | Chờ kiểm tra | Thu quyền và tạo yêu cầu khuyết người đã thử. T71 cần bộ dữ liệu ứng tuyển M3. |
| CAN-030 | Phân tích lại | Chờ kiểm tra | Có nút thử lại sau FAILED. Chưa xác minh đầy đủ yêu cầu phân tích lại ở M4. |
| CAN-031 | Đơn đã dùng CV | Chờ kiểm tra | Đã có liên kết theo mã phiên bản trên thư viện và API lọc resume. Cần thử nhiều tin cùng một CV. |
| CAN-058 | Đối chiếu kinh nghiệm | Chờ kiểm tra | Nhận biết JD ghi rõ không yêu cầu kinh nghiệm, cảnh báo điều kiện mâu thuẫn. Chưa tổng hợp kỳ làm việc hay kiểm tra thâm niên. |
| CAN-063 | Lịch sử đối chiếu | Chờ kiểm tra | Thư viện liệt kê các cặp còn quyền và cho thu hồi. Mở lại kết quả từ tin đang nhận hồ sơ. Chưa có màn hình lịch sử riêng. |
| CAN-114 | Cấp và thu hồi quyền AI theo mục đích | Chờ kiểm tra | Đã thử CV_PARSING, CV_JD_MATCHING, RECRUITER_ANALYSIS và JOB_RECOMMENDATION. JobTest chặn gợi ý khi thu quyền giữa lượt xử lý. Còn CV_IMPROVEMENT và MODEL_EVALUATION. |
| GUE-16 | Đăng nhập Google | Chờ kiểm tra | GoogleLoginTest và AuthStoreTest đạt với dữ liệu giả. Chờ cấu hình OAuth web và thử chuyển hướng thật. |
| REC-068 | Đánh giá JD | Chờ kiểm tra | ExperienceCheck và jobs.spec.ts · cảnh báo theo quy tắc dẫn hai đoạn mâu thuẫn về kinh nghiệm ở bước xem trước và duyệt. Chưa có đánh giá JD bằng mô hình sinh. |
| REC-069 | Cảnh báo mâu thuẫn | Chờ kiểm tra | ExperienceCheck và jobs.spec.ts · cảnh báo theo quy tắc dẫn hai đoạn mâu thuẫn về kinh nghiệm ở bước xem trước và duyệt. Chưa có đánh giá JD bằng mô hình sinh. |
| REC-075 | Tìm theo mã, tên trong phạm vi | Chờ kiểm tra | Đã tìm theo đoạn mã đơn có kiểm tra phạm vi. Ảnh chụp chưa chứa tên ứng viên để tìm theo tên. |
| REC-137 | Lập mẫu và ghi nhận xét từng tiêu chí | Chờ kiểm tra | Đã lưu tiêu chí, câu hỏi và nhận xét riêng khi hoàn thành vòng, kiểm tra quyền bằng SubmissionTest. Chưa có mẫu lập sẵn. |
| cancelAfterAcceptance | POST /applications/{applicationId}/offers/{offerId}/cancellations · Yêu cầu hủy sau nhận lời | Chờ kiểm tra | Đã chạy trên /api/v1/applications với phiên bản, Idempotency-Key và kiểm tra quyền. SubmissionTest và jobs.spec.ts. Còn đối chiếu header X-CSRF-Token và lỗi của API 01. Triển khai hiện dùng Origin và X-HM-Request. |
| confirmHire | POST /applications/{applicationId}/hire · Công ty xác nhận đã tuyển | Chờ kiểm tra | Đã chạy trên /api/v1/applications với phiên bản, Idempotency-Key và kiểm tra quyền. SubmissionTest và jobs.spec.ts. Còn đối chiếu header X-CSRF-Token và lỗi của API 01. Triển khai hiện dùng Origin và X-HM-Request. |
| createMatch | POST /analyses · Yêu cầu đối chiếu có nguồn | Chờ kiểm tra | Có luồng tương ứng ở /api/v1/matches. Cấp quyền đối chiếu và tạo tác vụ cá nhân cùng giao dịch. Đường dẫn, header, lỗi và cấu trúc khác hợp đồng đề xuất. |
| getAnalysis | GET /analyses/{taskId} · Mở báo cáo theo quyền hiện tại | Chờ kiểm tra | Có luồng tương ứng ở /api/v1/matches. Cấp quyền đối chiếu và tạo tác vụ cá nhân cùng giao dịch. Đường dẫn, header, lỗi và cấu trúc khác hợp đồng đề xuất. |
| grantMatch | POST /consents/cv-jd-matching · Cho phép một cặp CV và JD | Chờ kiểm tra | Có luồng tương ứng ở /api/v1/matches. Cấp quyền đối chiếu và tạo tác vụ cá nhân cùng giao dịch. Đường dẫn, header, lỗi và cấu trúc khác hợp đồng đề xuất. |
| replaceResume | POST /applications/{applicationId}/replace-resume · Thay CV khi còn APPLIED | Chờ kiểm tra | Đã thử POST với expectedRev và Idempotency-Key. API dùng Origin và X-HM-Request. Chưa xác nhận toàn bộ lỗi và header đề xuất. OFFER_REVIEW và lịch thuộc M6. |
| respondCancellation | POST /applications/{applicationId}/cancellations/{requestId}/response · Phản hồi yêu cầu hủy | Chờ kiểm tra | Đã chạy trên /api/v1/applications với phiên bản, Idempotency-Key và kiểm tra quyền. SubmissionTest và jobs.spec.ts. Còn đối chiếu header X-CSRF-Token và lỗi của API 01. Triển khai hiện dùng Origin và X-HM-Request. |
| respondOffer | POST /applications/{applicationId}/offers/{offerId}/response · Phản hồi Offer | Chờ kiểm tra | Đã chạy trên /api/v1/applications với phiên bản, Idempotency-Key và kiểm tra quyền. SubmissionTest và jobs.spec.ts. Còn đối chiếu header X-CSRF-Token và lỗi của API 01. Triển khai hiện dùng Origin và X-HM-Request. |
| revokeMatch | POST /consents/cv-jd-matching/{grantId}/revoke · Thu quyền đối chiếu | Chờ kiểm tra | Có luồng tương ứng ở /api/v1/matches. Cấp quyền đối chiếu và tạo tác vụ cá nhân cùng giao dịch. Đường dẫn, header, lỗi và cấu trúc khác hợp đồng đề xuất. |
| revokeOffer | POST /applications/{applicationId}/offers/{offerId}/revoke · Thu hồi Offer còn hiệu lực | Chờ kiểm tra | Đã chạy trên /api/v1/applications với phiên bản, Idempotency-Key và kiểm tra quyền. SubmissionTest và jobs.spec.ts. Còn đối chiếu header X-CSRF-Token và lỗi của API 01. Triển khai hiện dùng Origin và X-HM-Request. |
| sendOffer | POST /applications/{applicationId}/offers · Phát hành Offer | Chờ kiểm tra | Đã chạy trên /api/v1/applications với phiên bản, Idempotency-Key và kiểm tra quyền. SubmissionTest và jobs.spec.ts. Còn đối chiếu header X-CSRF-Token và lỗi của API 01. Triển khai hiện dùng Origin và X-HM-Request. |
| submitApplication | POST /applications · Xác nhận ứng tuyển | Chờ kiểm tra | POST /api/v1/applications trả 201, kiểm tra Idempotency-Key và quyền. Khác API đề xuất ở tiền tố, lỗi và bảo vệ Origin + X-HM-Request. Chưa xác nhận toàn bộ hợp đồng. |
| withdrawApplication | POST /applications/{applicationId}/withdraw · Rút khi đủ điều kiện | Chờ kiểm tra | Đã chạy trên /api/v1/applications với phiên bản, Idempotency-Key và kiểm tra quyền. SubmissionTest và jobs.spec.ts. Còn đối chiếu header X-CSRF-Token và lỗi của API 01. Triển khai hiện dùng Origin và X-HM-Request. |

## Lộ trình triển khai

| Mã | Việc | Trạng thái | Ghi chú hoặc điều kiện hoàn tất |
|---|---|---|---|
| M0-01 | Tạo bộ dữ liệu giả lập có thể khôi phục | Đã xong | tests/fixtures/m0 · reset, 5/5 kiểm thử. Đã đọc lại trang 2 PDF và đoạn DOCX. |
| M0-02 | Chốt ma trận quyền, trạng thái và mẫu kết quả | Đã xong | docs/m0/permissions.md và cases.md · đã đối chiếu 6 quyền AI, J1–J6, 13 trạng thái đơn và 26 tình huống P33–P58. |
| M0-03 | Chuẩn bị mẫu UX cho luồng demo | Đã xong | Mẫu /demo/ với 5 góc nhìn. 12/12 Vitest và 14/14 Playwright toàn frontend đạt trên máy. Dữ liệu giả lập, chưa có API nghiệp vụ. |
| M1-01 | Tạo migration danh tính, tài khoản, vai trò và phiên | Đã xong | V002 · 6 bảng, 44 cột xác nhận trên PostgreSQL. Kiểm thử migration trên DB hiện có và DB sạch đạt. |
| M1-02 | Đăng ký, đăng nhập, khôi phục và chuyển tư cách | Chờ kiểm tra | S04 và API Auth. Maven 11/11, Playwright 18/18. Google mới thử mô phỏng, chờ OAuth thật. T31/T35 cần thêm dữ liệu nghiệp vụ. |
| M1-03 | Xác minh công ty, kiểm duyệt và bàn giao | Đã xong | CompanyTest, SubmissionTest và Playwright xác minh T20, T34, T71. Quyền người cũ chấm dứt và người mới chỉ nhận đơn còn hiệu lực trên schema thật. |
| M2-01 | Quản lý hồ sơ, tệp, phiên bản CV và kỹ năng | Đã xong | V006, ProfileController, LibraryController và giao diện /candidate/. LibraryTest 5/5, Playwright 22/22 gồm T29, T35. Xem docs/m2/README.md. |
| M2-02 | Phiên bản JD, duyệt tin, lọc và tìm theo từ khóa | Đã xong | V008, JobDesk, JobController, /jobs/ và /jobs/manage/. Java 30/30, Playwright 24/24. T04, T25, T27, T36, T73 đạt. T05, T37 còn phần nộp đơn ở M3. Xem docs/m2/jobs.md. |
| M3-01 | Ứng tuyển, ảnh chụp hồ sơ và quyền AI | Đã xong | V009, SubmissionService và /applications/. Java 38/38, Playwright 24/24. Chống gửi trùng, chốt CV/JD và liên hệ, quyền AI từng đơn. Xem docs/m3/README.md. |
| M3-02 | Rút, nộp lại, thay CV và ATS cơ bản | Đã xong | V010–V011, docs/m3/ats.md. Java 45/45, Playwright 24/24. Rút, nộp lại, thay CV nguyên tử, JD mới, tài liệu và ATS trước phỏng vấn. T13, T14, T61, T63, T64, T78 đạt. |
| M4-01 | Phân tích CV, JD và đối chiếu có nguồn | Đã xong | V012–V013, docs/m4/README.md. J1–J6 trên dữ liệu giả lập, PDF và DOCX có trích dẫn. Java 55/55, Playwright 24/24 và một lượt tạm dừng AI. T54, T77 đạt. Diễn giải theo mẫu, chưa tích hợp LLM. |
| M5-01 | Tìm kiếm kết hợp, gợi ý và cá nhân hóa | Đã xong | V014 và docs/m5/README.md. Lọc chung, MiniLM, RRF, mMARCO tùy chọn và gợi ý theo quyền. JobTest 14/14, FastAPI 13/13 với hai mô hình thật, Playwright 24/24 có MiniLM. Đánh giá chất lượng riêng thuộc AI-07. |
| M6-01 | Phỏng vấn, Offer và thông báo | Đã xong | V015–V018 và docs/m6. Lịch nhiều vòng, Offer, hủy sau nhận, hộp thư SSE, Mailpit cục bộ. Java 81/81, Playwright 24/24. Chưa có SMTP sản xuất, đối soát thư thủ công và mẫu đánh giá lập sẵn. |
| M7-01 | Quản trị, báo cáo và bảo vệ dữ liệu | Chưa làm | Final §25, §35 · đình chỉ, khiếu nại, thống kê, nhật ký, phục hồi quyền. |
| M8-01 | Hồi quy, đo chất lượng, đóng gói và demo | Chưa làm | Final §25, §35 · T01–74, T77–80, đo độ trễ và chạy lại demo sạch. |
| AI-01 | So sánh và chọn embedding Việt – Anh cho M2–M5 | Đã xong | docs/ai/retrieval.json · thử E5 và MiniLM trên 30 truy vấn. Chọn MiniLM 384 chiều cho vòng phát triển, Recall@10 riêng 0,90. |
| AI-02 | Chọn LLM và mô hình xếp hạng lại | Đã xong | docs/ai/README.md · thử mMARCO top 15, Qwen 0.5B và 1.5B. Chọn 1.5B prompt v3 cho thử nghiệm nền. Chưa bật trong sản phẩm. |
| AI-03 | Thiết kế RAG và dữ liệu vector | Đã xong | docs/ai/architecture.md · xác minh phương án bằng bảng tạm PostgreSQL, pgvector 384, lọc phiên bản, quyền, thu hồi và từ khóa dự phòng. |
| AI-04 | Đọc PDF và DOCX rồi chia đoạn có nguồn | Đã xong | V007, ParsingWorker và FastAPI nội bộ. CV-017 PDF 26 đoạn, DOCX 20 đoạn. pytest 8/8, OpenAPI khớp và Playwright kiểm tra nguồn, xác nhận, thu hồi. |
| AI-05 | Xây dựng dịch vụ embedding nội bộ | Đã xong | MiniLM CPU ONNX, FastAPI POST /internal/embeddings theo lô 1–32. pytest 11/11 với mô hình thật. MatchTest và jobs.spec.ts kiểm tra chuẩn L2, model_key, phiên bản, pgvector, dự phòng và quyền. |
| AI-06 | Tìm kiếm kết hợp và xếp hạng lại | Đã xong | V014 và docs/m5/README.md. Lọc chung, MiniLM, RRF, mMARCO tùy chọn và gợi ý theo quyền. JobTest 14/14, FastAPI 13/13 với hai mô hình thật, Playwright 24/24 có MiniLM. Đánh giá chất lượng riêng thuộc AI-07. |
| AI-07 | Bộ đánh giá hồi quy và chất lượng AI | Chưa làm | M4–M8 · J1–J6, kiểm tra quyền và nguồn, tập giữ riêng, chất lượng và độ trễ. |

## Nền tảng đã hoàn tất

| Mã | Việc | Trạng thái | Ghi chú hoặc điều kiện hoàn tất |
|---|---|---|---|
| BASE-01 | Đọc và lập bản đồ tài liệu thiết kế | Đã xong | README.md, graphify-out/GRAPH_REPORT.md · 1.142 nút, 4.563 liên kết |
| BASE-02 | Cài skill hỗ trợ phát triển | Đã xong | .agents/skills/ · 23 skill, có Graphify |
| BASE-03 | Dựng React và trang trạng thái | Đã xong | 8566ffb · frontend/tests/ · 4/4 Vitest |
| BASE-04 | Dựng Spring API và Worker | Đã xong | 8566ffb · backend/src/test/ · 4/4 Maven |
| BASE-05 | Dựng dịch vụ FastAPI nội bộ | Đã xong | 8566ffb · ai-service/tests/ · 2/2 pytest, hợp đồng khớp |
| BASE-06 | Chạy Compose, Nginx và Flyway V001 | Đã xong | compose.yaml · 7/7 healthy, pgvector 0.8.6, tests/integration/smoke.py đạt |
| BASE-07 | Kiểm tra kết nối và thử lại trên trình duyệt | Đã xong | 8566ffb · tests/e2e/status.spec.ts · 4/4 Playwright |
| BASE-08 | Đưa bộ khung lên nhánh main và khai báo CI | Đã xong | 8566ffb · htai315/HireMind · 4 workflow active |
| BASE-10 | Thiết lập theo dõi tiến độ và bàn giao phiên | Đã xong | PROGRESS.md, AGENTS.md · 3/3 kiểm thử, đã thử bảng lọc trên máy tính và điện thoại giả lập. |

<!-- progress:end -->
