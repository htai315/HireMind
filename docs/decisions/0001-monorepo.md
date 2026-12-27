# ADR-0001 · Tổ chức HireMind trong một monorepo

Chủ dự án đã duyệt phương án ngày 27/12/2026. Phạm vi gồm cách chia mã nguồn và ranh giới giữa các ứng dụng.

## Bối cảnh

Giao diện phục vụ khách, ứng viên, nhà tuyển dụng và quản trị viên. Một thao tác như nộp đơn ảnh hưởng tới nhiều module và phải giữ nhất quán dữ liệu ngay cả khi AI gặp lỗi. [System Design 01a](../HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx) §02, §03 và §19 quy định đường đi của dữ liệu và các tiến trình.

## Phương án

Một repository cho phép cập nhật hợp đồng, ứng dụng và kiểm thử cùng một thay đổi. Tách thành nhiều repository giúp từng nhóm phát hành độc lập nhưng phải đồng bộ phiên bản hợp đồng và môi trường tích hợp. Tách giao diện theo vai trò thành nhiều ứng dụng cũng tăng chi phí duy trì đăng nhập, định tuyến và thành phần chung.

## Quyết định

- Dùng một repository. Mỗi ứng dụng có thư mục, cách build và kiểm thử riêng.
- Một ứng dụng React chia trang theo vai trò, chia tính năng theo nghiệp vụ. Mã dùng chung trong `shared` không phụ thuộc vào các tính năng. Trình duyệt truy cập API cùng nguồn qua Nginx.
- Spring API và Worker dùng chung mã. 19 module chỉ xuất `api` và `events`. Điều phối liên module thuộc `workflow`. Chi tiết theo [Backend Spring Boot 01](../HireMind_DB_02/Backend_Spring_Boot_01.md).
- Worker kết nối FastAPI qua mạng nội bộ. Chỉ Spring truy cập dữ liệu nghiệp vụ. Tác vụ AI sẽ kiểm tra quyền theo System Design §09 trước khi cấp dữ liệu và trước khi công bố kết quả.

## Hệ quả

Có thể kiểm tra toàn bộ hệ thống bằng Compose và cập nhật từng ứng dụng qua CI riêng. Cần duy trì kiểm thử kiến trúc, hợp đồng API và dữ liệu giả lập. Đánh giá lại khi các nhóm có nhu cầu triển khai độc lập hoặc cần phân tách quyền truy cập mã nguồn.

## Kiểm tra tuân thủ

Chạy `ModuleBoundariesTest` bằng Maven để kiểm tra phụ thuộc khi bổ sung các lớp nghiệp vụ. Chạy `tests/contracts/ai_openapi.py` và `tests/integration/smoke.py` để kiểm tra hợp đồng nội bộ và đường dẫn được phép qua Nginx.
