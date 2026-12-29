# M0 · Mẫu kiểm thử P33–P58

[Ma trận quyền, J1–J6 và trạng thái](permissions.md) · [Cách diễn tập](README.md) · [Final v1.1](../HireMind_Final_v1.1/HireMind_Final_v1.1.pdf)

Final §50 yêu cầu xác định trước dữ liệu, quyền, trạng thái và kết quả mong đợi. **Có thể thử** nghĩa là có ví dụ toàn phần hoặc một phần ở M0. **Chờ triển khai** nghĩa là đã chốt tình huống cho bước sau. Cả hai đều chưa phải kết quả nghiệm thu nghiệp vụ trên máy chủ.

Dùng An C01, Lan của công ty A, người đại diện B và Minh. Mỗi hàng bắt đầu từ một lượt mới. Hồ sơ chuẩn gồm hai bản CV, JD v1–v3 và các ví dụ HM-017, HM-025. Dữ liệu bổ sung ở từng hàng là giả định riêng của ca đó.

| Mã | Dữ kiện và thao tác cần thử | Kết quả mong đợi | Bằng chứng ở M0 |
|---|---|---|---|
| P33 | Một đơn từng được chọn, hiện chờ xác nhận lịch | Một việc cần làm, một đơn ở mốc hiện tại, một đơn từng qua mốc chọn. Không cộng các nhóm để đếm người. | Chờ triển khai bảng tổng quan |
| P34 | An chọn Java Backend làm mục tiêu, thử ba chế độ gợi ý | Tách hồ sơ hiện tại, mục tiêu và kết hợp. Giải thích lý do theo chế độ được chọn. | Có thể thử dữ liệu mục tiêu, chưa có xếp hạng |
| P35 | An tự khai Kafka, mở J6 của CV v2 rồi đổi sang v3 | Phân biệt nguồn riêng, nguồn CV và bản đã gửi. Không thêm trích dẫn giả. | Có thể thử J6 và đổi bản |
| P36 | An sẵn sàng ngày 18/01/2027, không di chuyển | Không suy ra thời hạn báo trước hoặc mức độ tìm việc từ ngày sẵn sàng. Hiển thị giờ đúng múi. | Có thể thử dữ liệu ngày và múi giờ |
| P37 | Một lượt bằng v2, một lượt bằng v3, cùng kỳ | Hiện từng bản, mẫu số và kỳ. Không khẳng định thay CV làm tăng khả năng được tuyển. | Chờ triển khai thống kê |
| P38 | An từ chối đối chiếu, nộp thủ công, cấp rồi thu quyền theo đơn | Sáu mục đích độc lập. Lan không thừa hưởng kết quả riêng. Yêu cầu đang chạy và nguồn cũ phải kiểm tra lại. | Có thể thử giao diện đối chiếu và quyền theo đơn |
| P39 | So nhóm tin Java với riêng JOB-042 | Phân tích nhóm theo quyền gợi ý, báo cáo cặp theo quyền đối chiếu. Tách tập đầu vào. | Chờ triển khai nhóm JD |
| P40 | J4 cần cả hai công nghệ. Thử thêm ANY_OF và AT_LEAST_N | ALL_OF đòi đủ hai. ANY_OF chỉ cần một. AT_LEAST_N đếm các mục thỏa khác nhau. Mức bắt buộc độc lập với toán tử. | Có thể thử J4, chưa có bộ tính tổng quát |
| P41 | Hai kỳ làm việc sáu tháng trùng nhau hai tháng | Thời gian hợp là mười tháng. Kinh nghiệm liên quan và khối lượng quy đổi ghi riêng. | Chờ triển khai dòng thời gian |
| P42 | Mở tin A và so sánh J1, J4, J5 | Thấy lý do theo tiêu chí, nguồn dự án và điểm cần làm rõ. Cho xem thêm hoặc nộp. | Có thể thử nguồn và lý do qua đối chiếu |
| P43 | Chỉ có Docker, JD yêu cầu Docker Compose | Không đồng nhất hai tên. Quan hệ mới phải được duyệt, ghi lịch sử và cho hoàn tác. | Có thể thử J5, chưa có công cụ duyệt |
| P44 | An ẩn JOB-042, sau đó ẩn công ty A và hoàn tác từng mục | Phạm vi khác nhau, lý do riêng, không ảnh hưởng tài khoản khác. | Chờ triển khai phản hồi |
| P45 | Nộp HM-017 rồi Minh duyệt v4 | Lượt nộp giữ v3. Chưa có xác nhận thay đổi thì bản hiệu lực vẫn v3. Bản công khai là v4. | Có thể thử duyệt v4 sau nộp |
| P46 | Lan ghi chú, chọn mã lý do và nhập lời gửi An | Chỉ lời công khai được chia sẻ. Tách ba trường. | Có thể thử ghi chú riêng |
| P47 | Lan yêu cầu tài liệu bổ sung có hạn cho HM-017 rồi An rút | Thu quyền đọc tài liệu và phản hồi của lượt này. Không chuyển sang HM-025. | Chờ triển khai bổ sung |
| P48 | Thử thay nhanh CV ở APPLIED rồi REVIEWING | Chỉ APPLIED được rút và nộp mới nguyên tử. Lỗi tạo mới phải giữ lượt cũ. | Có thể thử rút rồi nộp riêng. Chưa có giao dịch thay nhanh |
| P49 | Lan gửi lịch và An chưa trả lời | Ghi bên chờ, mốc và thời gian đợi. Nhắc việc không tự loại. | Có thể thử trạng thái chờ An |
| P50 | Hai vòng với tiêu chí và câu hỏi khác nhau | Lưu riêng theo vòng, đúng người đánh giá. Không lộ phản hồi nội bộ. | Chờ triển khai nhiều vòng |
| P51 | Mời ngày 05/01, An đề xuất ngày 06/01 | Giữ giờ cũ khi còn chờ. Cập nhật sau khi Lan đồng ý. Phân biệt từ chối với hủy và dừng nhắc giờ cũ. | Có thể thử đổi giờ, chưa gửi nhắc |
| P52 | Offer cũ hết hiệu lực rồi An rút trong OFFER_REVIEW | Cho rút khi không còn đề nghị hiệu lực. Nộp mới cần kiểm tra lại tin, hồ sơ và quyền. | Chờ triển khai OFFER_REVIEW |
| P53 | An nhận lời rồi một bên đề nghị hủy | Khóa xác nhận tuyển khi chờ, lưu lịch sử. Chỉ chuyển CANCELLED_AFTER_ACCEPTANCE khi có kết quả hợp lệ. | Có thể thử tách nhận lời và tuyển, chưa có yêu cầu hủy |
| P54 | An rút hoặc Lan xác nhận tuyển, thử mở lại hồ sơ | Mốc tối thiểu còn lại. CV, nguồn, tài liệu và ghi chú bị khóa đối với nhà tuyển dụng. | Có thể thử ở vai Lan |
| P55 | Lan mất phân công và A không còn người phụ trách | Ngừng nhận, không tự bàn giao. Phải xác minh người mới và kiểm tra xung đột. | Chờ triển khai bàn giao |
| P56 | Công việc từ xa có ngày lên văn phòng và giới hạn cư trú | Kiểm tra nơi cư trú, địa điểm, tần suất và múi giờ riêng. Không dùng một trường thành phố thay tất cả. | Chờ triển khai cấu hình nơi làm |
| P57 | Đặt tối thiểu 10 triệu gross/tháng, so A, B và C | A đạt. B có cận dưới 8 triệu nên bị loại. C thiếu thông tin hiển thị riêng. Không quy đổi gross/net, tháng/giờ/dự án. | Có thể thử So sánh tin |
| P58 | Hạn chế JOB-042 rồi thử vào lại bằng Lan và Khách | Chặn đúng phạm vi cả với nguồn đã lưu. Xét lại quyền khi khôi phục, kể cả tin đóng. | Có thể thử khóa một tin, chưa có phục hồi thực |

Khi triển khai các ca trên, lưu vai, phạm vi, phiên bản, kết quả mong đợi và quan sát thực tế. Liên kết với mã nghiệm thu tương ứng trong [sổ công việc](../progress/tasks.csv). Không lưu thông tin liên hệ thật, URL ký sẵn hoặc khóa truy cập vào bằng chứng.
