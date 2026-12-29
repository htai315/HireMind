# M0 · Từ tin tuyển dụng đến khi xác nhận tuyển

[Mở bản mẫu](http://127.0.0.1:8080/demo/) · [Dữ liệu và cách khôi phục](../../tests/fixtures/m0/README.md) · [Ma trận quyền và trạng thái](permissions.md) · [Mẫu kiểm thử P33–P58](cases.md)

**Phạm vi.** Dữ liệu và kết quả đối chiếu được viết sẵn cho M0. Đổi vai mô phỏng các góc nhìn trong một tab. Giao diện không gửi CV, gọi mô hình, tạo tài khoản, ghi cơ sở dữ liệu hoặc gửi thư. Người có mã nguồn hay công cụ trình duyệt đọc được toàn bộ dữ liệu mẫu. Chỉ dùng thông tin giả lập, kể cả trong ô ghi chú.

## Mở và làm lại

Từ gốc dự án chạy `python scripts/development/up.py` khi Docker Desktop sẵn sàng. Nếu chỉ sửa giao diện và các dịch vụ đã chạy, dùng `docker compose up -d --build --no-deps --wait web`. Để xem bằng Vite, chạy `npm ci` và `npm run dev` trong `frontend` rồi thêm `/demo/` vào địa chỉ Vite in ra.

- **Làm lại** hoặc tải lại trang đưa về An, CV v2, công ty A đã xác minh, JD v3 đang mở, chưa có đơn. Công tắc AI điều khiển khả năng dùng tính năng mô phỏng. Mỗi quyền vẫn cần cấp riêng.
- **Minh → Làm lại từ bước xác minh** đưa về trước khi duyệt công ty và xóa thao tác của lượt đang thử. Chỉ dùng khi bắt đầu lại.
- Bản dựng qua `infra/compose/compose.prod.yaml` đặt `VITE_M0_DEMO=off`. Khi build riêng phải đặt cùng biến nếu muốn loại trang mẫu và liên kết ở trang chủ.

## Lượt trình diễn khoảng 10 phút

Các mốc bám theo [Final v1.1](../HireMind_Final_v1.1/HireMind_Final_v1.1.pdf) §04, §24, §27, §29 và §35. Bắt đầu ở vai Minh nếu muốn xem cả bước duyệt. Có thể vào thẳng phút 1 ở vai An.

| Phút | Thao tác trên giao diện | Quan sát |
|---|---|---|
| 0–1 | Minh làm lại từ bước xác minh, xác minh A, trả v1. Đổi sang Khách, quay lại Minh duyệt v2 rồi v3. | Không thấy v1. V2 vẫn công khai khi v3 chờ. Sau duyệt mới hiện v3. |
| 1–2 | An chọn CV v2, xem trang 1 và 2. Chọn v3 để xem các đoạn, sau đó quay về v2. | PDF v2 có Docker, dự án SLAS ở trang 2. DOCX v3 có Docker Compose. Kafka chỉ có trong hồ sơ tự khai. |
| 2–3 | Chọn **So sánh tin** với tiêu chí Hà Nội và lương từ 10 triệu gross/tháng. | A qua lọc. B có cận dưới 8 triệu nên bị loại. C thiếu cơ sở so sánh. D tạm dừng. RAG chỉ là ưu tiên. Hộp này giải thích bốn ca kiểm tra, kể cả tin bị loại. |
| 3–4 | Chọn **Đối chiếu CV → Cho phép đối chiếu** và mở J4, J5, J6. Bật rồi bỏ mô phỏng thiếu trang 2. Thử thu quyền. | Nguồn J4 tô sáng đúng đoạn. J5 cần làm rõ. J6 không có bằng chứng khi đã đọc đủ. Thiếu trang làm J4 và J6 chuyển sang chưa thể kiểm tra. Thu quyền ẩn kết quả. |
| 4–5 | Chọn **Nộp hồ sơ**. Kiểm tra bản gửi, để quyền phân tích cho A trống, xác nhận. Đổi thư viện sang v3. Xem Lan và công ty B. | Có đúng một HM-017. Lan chỉ thấy CV v2 và JD v3 đã nhận. Công ty B không thấy mã đơn. Hai lần gửi cùng thao tác được thử ở cấp hàm xử lý trạng thái. |
| 5–6 | Lan ghi chú giả lập, bắt đầu xem xét và đưa vào danh sách chọn. Quay về An. | An thấy lịch sử công khai, không thấy ghi chú. |
| 6–7 | Lan mời phỏng vấn. An đề xuất 06/01. Lan đồng ý giờ mới, sau đó chọn hoàn tất phỏng vấn. | Lịch được xác nhận ở giờ mới. Nếu An xác nhận trực tiếp, lịch giữ giờ 05/01. Chưa có tác vụ gửi nhắc lịch. |
| 7–8 | Lan gửi đề nghị. An nhận lời. Lan xác nhận đã tuyển. | Nhận lời và tuyển là hai mốc riêng. Sau khi kết thúc, Lan không mở được CV hoặc ghi chú. Có thể làm lại và thử nhánh từ chối đề nghị. |
| 8–9 | **Làm lại**, tắt AI. An nộp v2 rồi rút đơn. Minh duyệt JD v4. An chọn CV v3, chọn **Nộp lại** rồi xác nhận. | HM-025 giữ CV v3 và JD v4. Biên nhận cũ HM-017 thuộc An giữ v2 và v3. Lan chỉ thấy đơn mới. |
| 9–10 | Minh hạn chế tin. Thử lại ở vai Lan và Khách. | Lan bị chặn, khách không thấy tin. Dùng **Làm lại** để trở về ban đầu. |

M0 dùng một tin JOB-042, tối đa hai lượt nộp cho một lần diễn tập. Bước 8–9 dùng lượt mới trên cùng tin để kiểm tra §29. V4 là nhánh mở rộng. Mẫu giữ các tệp soạn trước và hiển thị văn bản từ JSON. Các bước tải tệp, xác nhận trường, kiểm tra quyền từ máy chủ, xử lý đồng thời, thống kê, nhắc việc và luồng khác trong §24 sẽ kiểm tra khi có hệ thống thật.

## Kiểm tra từ gốc dự án

```powershell
python -B -X utf8 scripts/seed/m0.py check
python -B -X utf8 -m unittest discover -s tests/m0 -v
npm.cmd --prefix frontend test
npm.cmd --prefix frontend run build
python -B tests/integration/smoke.py
$env:HM_BROWSER_CHANNEL='msedge'
npm.cmd --prefix tests/e2e test
```

Hai lệnh kiểm tra qua web cần Docker đang chạy. Cài phụ thuộc trước bằng `npm.cmd --prefix frontend ci` và `npm.cmd --prefix tests/e2e ci`. Có thể dùng Chromium đã cài bằng Playwright thay Edge bằng cách bỏ biến `HM_BROWSER_CHANNEL`. Xem [kiểm thử phía web](../../frontend/tests/demo.test.ts) và [kịch bản trình duyệt](../../tests/e2e/m0.spec.ts).

Đánh dấu M0 theo §25, §35 và §50 chỉ xác nhận có **dữ liệu, ma trận, mẫu kết quả và luồng UX**. Các mã thao tác, API và ca nghiệm thu trong [sổ công việc](../progress/tasks.csv) cần bằng chứng triển khai riêng.
