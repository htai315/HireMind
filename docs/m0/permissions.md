# M0 · Ma trận quyền, phiên bản và trạng thái

[Chạy bản mẫu](README.md) · [Mẫu kiểm thử](cases.md) · [Dữ liệu](../../tests/fixtures/m0/scenario.json)

Các bảng dưới đây là kết quả mong đợi theo [Final v1.1](../HireMind_Final_v1.1/HireMind_Final_v1.1.pdf) §04–05, §09, §17, §29, §35, §50 và [System Design 01a](../HireMind_DB_02/System_Design_01a/HireMind_System_Design.pdf) §09–10, §16. M0 minh họa một số đường đi trong giao diện. Khi triển khai cần kiểm tra lại bằng tài khoản, API, kho tệp và tác vụ nền thật.

## Người nào được xem gì?

Mỗi yêu cầu phải có đúng tài khoản, tư cách đang dùng, công ty, phân công và phạm vi tài nguyên. Nếu cùng tài khoản có nhiều tư cách, chỉ xét tư cách đang hoạt động. Chặn tự duyệt, tự xử lý đơn và truy cập bằng mã đoán được. Việc biết URL hay từng mở được tệp không cấp quyền cho lần mở sau.

| Tài nguyên | An, chính chủ | Lan, phụ trách A | Công ty B | Minh, nhiệm vụ duyệt | Khách |
|---|---|---|---|---|---|
| Tin công khai | Xem | Xem, quản lý tin được giao | Xem | Xem, kiểm duyệt | Xem |
| JD chờ duyệt / bị trả | Không | Bản của A | Không | Theo nhiệm vụ | Không |
| Hồ sơ xác minh công ty A | Không | Đúng đại diện A | Không | Được giao duyệt | Không |
| CV thư viện và kỹ năng tự khai | Xem, chỉnh bản của mình | Không | Không | Không | Không |
| Lần nộp còn quyền, liên hệ, bổ sung | Đơn của mình | Chỉ dữ liệu đã nhận của đúng đơn | Không | Không | Không |
| Phân tích cá nhân, lựa chọn tìm việc | Có quyền theo mục đích | Không | Không | Không | Không |
| Phân tích theo đơn | Quản lý lựa chọn cấp quyền | Đúng bản nộp, quyền còn hiệu lực | Không | Không xem nội dung | Không |
| Ghi chú tuyển dụng | Không | Đúng phân công | Không | Không | Không |
| Lịch, đề nghị, mốc công khai | Đúng lời mời | Đúng đơn | Không | Không mặc định | Không |
| Đơn đã kết thúc | Lịch sử của mình theo thời hạn lưu | Chỉ mốc tối thiểu, không mở lại hồ sơ | Không | Nhật ký tối thiểu theo nhiệm vụ | Không |
| Yêu cầu hủy sau nhận lời | Phần của mình, kết quả được thông báo | Phần liên quan đến A | Không | Cần nhiệm vụ hỗ trợ riêng và nhật ký | Không |

**Giới hạn giao diện.** Vai công ty B thử mở tài nguyên của A nên nhận thông báo chặn. Dùng vai Khách để thử phần công khai. Minh chỉ thao tác duyệt và hạn chế tin. Chức năng xem tệp riêng, hồ sơ xác minh và xử lý vụ việc chưa nối vào máy chủ. Khi rút, kết thúc, hạn chế hoặc đổi phân công, kiểm tra cả đường dẫn nguồn cũ, bản tải, ghi chú và kết quả AI. Lưu lịch sử nghiệp vụ không tự cấp lại quyền xem.

## Sáu quyền AI độc lập theo P38

| Mục đích | Phạm vi và hành vi mong đợi | Khởi tạo và mô phỏng |
|---|---|---|
| `CV_PARSING` | Đọc tệp đã chọn để An xác nhận trường. Không cho phép chấm phù hợp. | Đã cấp cho CV-017 v2 trong dữ liệu chuẩn. Văn bản được soạn trước. |
| `CV_IMPROVEMENT` | Nhận xét nội dung An chọn. Không sửa ngầm bản nộp. | Tắt. |
| `JOB_RECOMMENDATION` | Gợi ý theo hồ sơ và nhóm JD mục tiêu. Không mở báo cáo của một tin cụ thể. | Tắt. Mẫu so sánh tin dùng bộ lọc cố định. |
| `CV_JD_MATCHING` | Đối chiếu riêng cặp CV v2 và JD v3 cho An. | Tắt. An cấp riêng hoặc bỏ qua. Có thể thu lại. |
| `RECRUITER_ANALYSIS` | Phải khớp công ty, lần nộp, CV và điều kiện đã đồng ý. Không chuyển báo cáo cá nhân cho Lan. | Tắt. Ô lựa chọn riêng lúc nộp. Lan chỉ thấy trạng thái quyền, chưa chạy mô hình. |
| `MODEL_EVALUATION` | Chỉ mẫu được phép cho mục tiêu đánh giá. Tách bộ kiểm tra khỏi dữ liệu chỉnh mô hình. | Tắt. Không tái sử dụng các tệp này để huấn luyện. |

Khi triển khai, kiểm tra mục đích, phiên bản quyền và phạm vi lúc tiếp nhận, trước khi gửi dữ liệu, trước khi ghi kết quả và khi mở lại. Nếu đã thu quyền thì dừng xử lý, chặn kết quả cũ và mọi nguồn phụ thuộc. Lần cấp mới không phục hồi quyền của lượt cũ. Không có quyền AI vẫn được nộp theo quy trình thông thường. Công tắc AI trong mẫu chỉ mô phỏng tính sẵn sàng. Tắt sẽ ẩn kết quả đối chiếu, không thay cho việc thu quyền phân tích của công ty.

## Phiên bản và bằng chứng

- **JD.** V1 mâu thuẫn bị trả, v2 công khai trong lúc v3 chờ duyệt. V3 thêm ưu tiên Docker Compose và Kafka. V4 chỉ xuất hiện khi Minh duyệt nhánh §29. Không dùng kết quả của v3 cho v4.
- **Đơn.** HM-017 giữ C01, JOB-042, CV v2, JD v3 và liên hệ lúc nộp. Nếu rút rồi gửi lại theo ví dụ §29, HM-025 nhận CV v3, JD v4 và lựa chọn quyền mới. Không chuyển ghi chú, nguồn hoặc quyền của HM-017 sang HM-025.
- **Ba bản JD của cùng một đơn.** `submittedJobVersion` giữ nguyên lúc nộp. `effectiveJobVersion` theo lần đồng ý hợp lệ gần nhất của chính đơn đó, mặc định bằng bản lúc nộp. `currentJobVersion` là phiên bản công bố của tin. Ví dụ độc lập ở System Design §10 lần lượt là v3, v4 và v5. Chỉ duyệt bản mới không tự đổi hai giá trị đầu.
- **Nguồn.** Đối chiếu theo đơn phải giữ mã đơn, điều kiện, tệp, phiên bản và vị trí trích dẫn. CV v2 đã nộp không tự cập nhật theo thư viện. Đoạn DOCX dùng mã đoạn để tránh lệ thuộc cách dàn trang.

| Mã | Đầu vào với CV v2 và JD v3 | Kết quả hiển thị | Giới hạn |
|---|---|---|---|
| J1 | An chọn Hà Nội, từ 10 triệu gross/tháng. Tin A 12–16 triệu cùng cơ sở. | Đạt bộ lọc | So cận dưới. Khác đơn vị hay gross/net thì chưa đủ cơ sở. |
| J2 | JD nêu không yêu cầu kinh nghiệm | Đạt điều kiện | Riêng từ Fresher chưa đủ. |
| J3 | Trang 1, `cv2-s02`, Java | Có đề cập | Không suy ra thành thạo. |
| J4 | Trang 2, SLAS, `cv2-s04`, Spring Boot và PostgreSQL | Có mô tả sử dụng | Phải có cả hai theo `ALL_OF`. Không suy ra số năm hoặc quy mô. |
| J5 | Trang 1, `cv2-s02`, chỉ có Docker | Cần làm rõ | Docker Compose thuộc v3 của CV. |
| J6 | Đã kiểm tra đủ v2. Kafka chỉ do An tự khai. | Chưa có bằng chứng | Không kết luận thiếu kỹ năng. Không gán nguồn trống cho một đoạn khác. |

Thiếu trang 2 làm J4 và J6 thành **Chưa thể kiểm tra**. Kể cả khi tên kỹ năng giống nhau, nguồn tự khai không thay cho trích dẫn CV.

## Vòng đời đơn

Mỗi hàng mô tả trạng thái hiện tại. Khi hai thao tác cạnh tranh, chỉ lần ghi hợp lệ đầu tiên được chuyển trạng thái và phát sinh tác dụng phụ. Yêu cầu lặp không được tạo thêm đơn hay làm tăng chỉ tiêu.

| Trạng thái | Sự kiện hợp lệ và đích | Trong mẫu |
|---|---|---|
| `APPLIED` | Nộp lần đầu hoặc nộp mới khi lần trước đã rút. Lan bắt đầu → REVIEWING. An rút → WITHDRAWN. | Có |
| `REVIEWING` | Lan chọn → SHORTLISTED, từ chối → REJECTED. An được rút. | Chọn hoặc rút |
| `SHORTLISTED` | Mời → INTERVIEW_SCHEDULED, có thể gửi thẳng OFFERED khi phù hợp D79, từ chối hoặc rút. | Mời hoặc rút |
| `INTERVIEW_SCHEDULED` | Hoàn tất → INTERVIEWED. Hủy, từ chối lịch hoặc vắng → bước lưu trước lịch. Có thể kết thúc đơn theo quy tắc trước Offer. | Xác nhận, đổi giờ, hoàn tất hoặc rút |
| `INTERVIEWED` | Vòng tiếp → INTERVIEW_SCHEDULED, gửi → OFFERED, từ chối hoặc rút. | Gửi hoặc rút |
| `OFFERED` | An nhận → OFFER_ACCEPTED hoặc từ chối → OFFER_DECLINED. Hết hạn hoặc thu hồi → OFFER_REVIEW. | Nhận hoặc từ chối |
| `OFFER_REVIEW` | Gửi mới → OFFERED, dừng có lý do → REJECTED, không còn đề nghị hiệu lực thì cho rút → WITHDRAWN. | Đặc tả |
| `OFFER_ACCEPTED` | Lan xác nhận → HIRED khi không có yêu cầu hủy đang mở. Hoàn tất hủy theo P53 → CANCELLED_AFTER_ACCEPTANCE. | Xác nhận tuyển |
| `HIRED` | Kết thúc. Ghi một lần vào chỉ tiêu. Tách dữ liệu tiếp nhận. | Có |
| `REJECTED` | Kết thúc. Lý do, ghi chú và phản hồi công khai độc lập. | Đặc tả |
| `WITHDRAWN` | Kết thúc, hủy lịch và khóa quyền. Kiểm tra điều kiện mới trước khi nộp lại. | Có |
| `OFFER_DECLINED` | Kết thúc sau khi An từ chối đề nghị. | Có |
| `CANCELLED_AFTER_ACCEPTANCE` | Kết thúc, giữ mốc nhận lời và hồ sơ xử lý hủy. | Đặc tả |

**Lịch và hủy sau nhận lời.** Lịch có trạng thái riêng. Yêu cầu đổi giờ không làm mất giờ đã xác nhận. Chỉ thay sau khi chấp thuận và vô hiệu nhắc ở giờ cũ. Khi có yêu cầu hủy sau nhận lời, khóa thao tác tuyển. Nếu phản đối hoặc quá 72 giờ chưa trả lời, chuyển người được phép xử lý và lưu căn cứ. Im lặng không phải đồng ý. Rút yêu cầu hủy giữ nguyên trạng thái nhận lời. Xem System Design 01a, phần yêu cầu hủy và Final P51–P54.
