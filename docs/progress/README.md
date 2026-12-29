# Cập nhật tiến độ qua các phiên

Mở [bàn giao hiện tại](../../PROGRESS.md) trước khi bắt đầu. [Bảng lọc](index.html) hoạt động ngoại tuyến khi mở bằng trình duyệt từ máy. Trong giao diện GitHub, đọc [sổ công việc](tasks.csv) và [nhật ký](LOG.md). Để xem HTML từ GitHub, tải dự án và mở tệp `docs/progress/index.html`.

## Trước khi tiếp tục

1. Xem việc đang làm, việc bị chặn và kết quả kiểm tra gần nhất trong [PROGRESS.md](../../PROGRESS.md). Xem đầu [nhật ký](LOG.md) để biết lý do.
2. Xem `git status -sb` và `git log -3 --oneline`. Giữ các thay đổi chưa commit của người khác. Đối chiếu mã nguồn và tài liệu trước khi dựa vào trạng thái cũ.
3. Tìm đúng mã trong bảng. Ví dụ `CAN-071` đi cùng màn hình S11, ca T08 và các ca khác. Tìm không dấu được hỗ trợ trên HTML. Chọn tên mục để xem căn cứ và điều kiện hoàn tất.

## Ghi một thay đổi

Chạy từ thư mục gốc bằng Python 3.11 trở lên. Đây là ví dụ cú pháp, chỉ chạy khi thực sự bắt đầu việc.

```powershell
python -X utf8 scripts/progress.py set M0-01 "Đang làm" "Đang chuẩn bị dữ liệu giả lập. Còn kiểm tra quyền của công ty B."
```

Lệnh `set` ghi ngày trên máy, thay ghi chú của đúng mã và dựng lại cả hai bảng. Khi thay đổi nhiều dòng, sửa [tasks.csv](tasks.csv) bằng trình soạn thảo UTF-8, giữ nguyên tiêu đề, định dạng ngày YYYY-MM-DD và dấu phẩy phân cột. Sau đó chạy hai lệnh sau.

```powershell
python -X utf8 scripts/progress.py build
python -X utf8 scripts/progress.py check
```

| Loại | Trạng thái |
|---|---|
| Công việc, thao tác và API | Chưa làm · Đang làm · Chờ kiểm tra · Bị chặn · Đã xong |
| Ca T và KT | Chưa chạy · Đang chạy · Không đạt · Bị chặn · Đạt |

- **Đang làm** ghi phần đã triển khai, đường dẫn và bước còn dở. **Chờ kiểm tra** dùng khi đã có đầu ra nhưng chưa xác minh đủ.
- **Bị chặn** ghi nguyên nhân và điều kiện gỡ. **Không đạt** ghi ca lỗi, kết quả thực tế và cách tái hiện.
- **Đã xong** hoặc **Đạt** cần có căn cứ như tệp thay đổi, lệnh kiểm tra kèm kết quả, liên kết CI hoặc commit. Công cụ kiểm tra sự hiện diện của ghi chú. Người cập nhật chịu trách nhiệm kiểm chứng nội dung.
- Không cộng các nhóm để suy ra phần trăm hoàn thành sản phẩm. Việc hoàn thành một module, một API hoặc một bài kiểm thử không tự đổi trạng thái các mục khác.

## Kết thúc phiên làm việc

1. Cập nhật các mã đã thay đổi. Với việc mới thuộc nền tảng hoặc lộ trình, thêm dòng vào CSV, dùng mã duy nhất và nhóm `Nền tảng` hoặc `Lộ trình`. Giữ mã cũ để truy vết.
2. Sửa phần **Bàn giao hiện tại** đầu [PROGRESS.md](../../PROGRESS.md) bên ngoài hai mốc tự sinh. Ghi ngày, phần còn dở, rủi ro và một bước tiếp theo cụ thể. Thêm mục mới nhất lên đầu [LOG.md](LOG.md). Ghi sự kiện và bằng chứng, không lưu hội thoại, mật khẩu, token hay dữ liệu CV thật.
3. Chạy `python -X utf8 scripts/progress.py check`. Lệnh này đối chiếu danh mục với `graphify-out/graph.json`, phát hiện trùng hoặc thiếu mã, trạng thái sai, thiếu ghi chú và báo cáo cũ. Kiểm thử công cụ bằng `python -X utf8 -m unittest discover -s tests/progress`.
4. Khi đồng bộ qua Git, giữ CSV, nhật ký, PROGRESS.md và HTML trong cùng thay đổi. Phiên trên máy khác chỉ có dữ liệu đã được đồng bộ. Sổ không tự đọc hội thoại hoặc suy ra tiến độ từ số commit.

## Nguồn dữ liệu

- Các đầu việc `BASE-xx` và `M0-xx` đến `M8-xx` là cách chia việc để quản lý dự án. Chi tiết mốc theo Final v1.1 §25, §27, §35, §50. Có thể tách thêm việc khi triển khai.
- [AI Foundation](../ai/README.md) gồm AI-01 đến AI-07, thực hiện song song với các mốc sản phẩm. Ba mã đầu ghi quyết định mô hình và thiết kế. Kiểm tra AI trên mẫu thử không tự đóng M4, M5 hoặc ca nghiệm thu.
- Mã thao tác, API và ca kiểm tra kế thừa từ đồ thị thiết kế. T75 thuộc giai đoạn 2, T76 thuộc giai đoạn 3. Mốc M8 cần T01–74 và T77–80 cho MVP.
- Nếu đặc tả thay đổi, [dựng lại Graphify](../../tools/graphify/README.md), đối chiếu 5 cột đầu của các dòng thiết kế với `catalog()` trong [công cụ](../../scripts/progress.py). Bảo toàn trạng thái, ngày và bằng chứng theo mã. Ghi lại mã bị thay thế trong nhật ký. Chỉ sửa tiến độ thì không cần dựng lại Graphify.
- HTML và phần tổng hợp của PROGRESS.md được tạo từ CSV. Hãy sửa mẫu [progress.html](../../scripts/progress.html) nếu cần đổi bố cục.
