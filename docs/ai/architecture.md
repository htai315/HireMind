# AI-03 · Truy xuất có phân quyền và lưu vector

[Quyết định mô hình](README.md) · [Final §21–23, §38](../HireMind_Final_v1.1/HireMind_Final_v1.1.docx) · [System 01a §09, §14–15](../HireMind_DB_02/System_Design_01a/HireMind_System_Design.docx) · [DB 02 nhóm 10, 11](../HireMind_DB_02/HireMind_Data_Dictionary.xlsx)

Đây là thiết kế cho M2–M5. Xem các phép thử ở [phòng thử cục bộ](../../tools/ai_lab/) và phạm vi đã triển khai ở [đọc CV](../m2/README.md), [đối chiếu](../m4/README.md) và [tìm việc](../m5/README.md).

## Hai phạm vi truy xuất

```mermaid
flowchart TD
  A[Admin duyệt JD] --> B[Spring ghi phiên bản công bố, từ khóa và outbox]
  B --> C[PostgreSQL với GIN]
  B -->|Sau commit| D[Worker lấy đúng phiên bản]
  D --> E[FastAPI chia đoạn và tạo embedding]
  E --> F{Spring kiểm tra phiên bản và model_key}
  F -->|Còn hiệu lực| G[job_embeddings]
  F -->|Cũ| X[Bỏ kết quả]
  U[Người tìm việc] --> H[Spring lọc tin được xem]
  C --> H
  G --> H
  H --> I[FTS và cosine độc lập, gộp theo tin, RRF]
  I --> J[Reranker tùy chọn]
  J --> K[Kiểm tra lại quyền trước khi trả]
  R[Đối chiếu một CV và một JD] --> P[Spring kiểm tra tài khoản, quyền, phiên bản]
  P --> T[Worker đọc tệp riêng đã được cấp quyền]
  T --> V[FastAPI đọc và chia đoạn đã lược liên hệ]
  V --> S[Spring kiểm tra lại và lưu source_chunks theo tác vụ]
  S --> W[Truy xuất trong cặp CV và JD được chọn]
  W --> Y[Spring đánh giá yêu cầu]
  Y --> L[LLM soạn diễn giải tùy chọn]
  L --> Z[Spring kiểm tra mã nguồn và nội dung]
  Y -->|Chế độ dự phòng| K
  Z --> K
```

Spring sở hữu xác thực, giao dịch, truy vấn, ghi kết quả và Audit. FastAPI chỉ nhận phần dữ liệu cần thiết để tính toán. Không cấp kết nối PostgreSQL hay quyền duyệt MinIO cho mô hình. Tải tệp và gọi AI ngoài giao dịch đang giữ khóa. API công khai đi qua Spring. Graphify dùng để tra cứu thiết kế của dự án, không đưa nội dung đồ thị vào kho CV.

## Ràng buộc cho M2

- M2-01 giữ phiên bản CV bất biến, hàm băm nội dung và trạng thái đọc tệp. PDF giữ số trang và vị trí đoạn. DOCX giữ tiêu đề và số đoạn. Lỗi một trang phải ghi rõ trang chưa đọc. Chỉ gửi văn bản đã lược liên hệ sang mô hình. Giữ ánh xạ về đoạn gốc để kiểm chứng khi người xem còn quyền.
- M2-02 lưu cây yêu cầu JD đã xác nhận với mã ổn định từng yêu cầu. Khi công bố, ghi `job_search_documents`, `job_events` và outbox trong một giao dịch. GIN trên `search_vector` với cấu hình `simple`. Spring chuẩn hóa từ đồng nghĩa, giữ nguyên token kỹ thuật và tạo biến thể bỏ dấu. Đo riêng C#, C++, .NET và JavaScript trong AI-07. Có thể trả tin mới ngay cả khi chưa có embedding.
- Tách CV theo mục, dự án, vai trò. Tách JD theo trách nhiệm, yêu cầu, quyền lợi. Ban đầu thử đoạn 64 và 96 token, giữ cả tiêu đề và token đặc biệt trong giới hạn 128 của MiniLM. Không cắt âm thầm. Nếu quá dài, chia ở biên câu và so sánh không chồng lấn với chồng một câu, không nối hai dự án hoặc hai phiên bản. Không sao chép chứng cứ giữa các đoạn. Mốc 64/96 là giả thuyết cần đo ở AI-04.
- Ví dụ `JOB-042/v3/requirements/J4/0` trỏ tới điều kiện Spring Boot **và** PostgreSQL. Đoạn `CV-017/v2/cv2-s04` nằm ở trang 2, mục SLAS. `page_no` chỉ dùng khi nguồn có trang ổn định. Tạo ID đoạn theo tác vụ và vị trí. Không dùng chung nội dung riêng chỉ vì trùng hàm băm.

## Dữ liệu và thay đổi mô hình

| Dữ liệu dự kiến | Cách bảo toàn phạm vi |
|---|---|
| `job_embeddings` | Duy nhất theo `job_version_id, section_key, model_key`. Ghi thứ tự đoạn vào `section_key`. So sánh `content_hash` trước khi ghi lại. Chỉ lấy đúng phiên bản công bố trong tập tin đang cho phép tìm. |
| `source_chunks` | Duy nhất theo `task_id, chunk_no`, gắn đúng một `resume_version_id` hoặc `job_version_id`. Có vị trí, hàm băm, nội dung, model_key và vector nếu cần. Không nối vào tìm việc công khai. |
| `consent_grants, ai_tasks, task_permissions` | Tác vụ mang grant_id, mục đích và phiên bản tài liệu. Khi tạo, chụp rev của từng quyền chính và phụ trong cấu hình tác vụ hoặc cấu trúc có kiểu tương đương. So sánh với quyền đang có tại mỗi lần dùng. Khử trùng theo actor và request_key. |
| `analyses, findings, citations` | Mỗi nhận xét truy ngược được về tác vụ, mã yêu cầu, nguồn và cấu hình tạo ra nó. Khi mở lại luôn xác thực quyền hiện tại. |
| `ranking_settings, evaluation_runs` | Phiên bản bộ lọc, RRF, rerank, tập nhãn, prompt, model_key, độ trễ và chỉ số. Không ghi văn bản CV, token hoặc dữ liệu liên hệ vào log. |

Dùng PostgreSQL hiện có với [pgvector](https://github.com/pgvector/pgvector#querying), `vector(384)`, vector chuẩn hóa L2 và khoảng cách cosine `<=>`. Truy vấn chính xác trên tập đủ quyền trước khi cân nhắc chỉ mục gần đúng. Cách này giữ được khóa ngoại và bộ lọc SQL chung. Kho vector riêng sẽ cần cơ chế đồng bộ quyền và xóa dữ liệu riêng. Chỉ thử HNSW với `vector_cosine_ops` khi có số đo tốc độ và độ thu hồi so với truy vấn chính xác. Giữ kiểu theo DB 02 để tránh thay đổi độ chính xác trước khi có số liệu.

`model_key` xác định repo, commit đầy đủ, tokenizer, pooling, tiền tố, kích thước, chuẩn hóa, phiên bản tách đoạn và xử lý văn bản. Cùng 384 chiều vẫn không được so sánh vector từ hai cấu hình khác nhau. Tạo bộ mới song song khi thay model, đo trước khi đổi cấu hình đọc, giữ khả năng quay lại. Đổi số chiều cần migration và tính lại dữ liệu. Worker tạo lại theo từng phiên bản và quyền còn hiệu lực, không tái dùng kết quả sau thu hồi.

## Tìm việc và đối chiếu

1. Spring tính tập `searchable_jobs` từ phiên bản đã duyệt, công ty đang hoạt động và đủ người phụ trách, hiệu lực tin, hạn, quyền, tin bị ẩn, địa điểm, yêu cầu hiện diện, cơ sở lương và chu kỳ. Áp dụng cùng tập này trước cả hai nhánh. Hồ sơ riêng chỉ được dùng để tạo truy vấn gợi ý nếu có quyền.
2. Chạy tìm từ khóa và vector độc lập. Chọn điểm tốt nhất mỗi phiên bản tin trong từng nhánh rồi gộp theo tổng `1/(60 + thứ_hạng)` với thứ hạng bắt đầu từ 1. Nhánh không có tin đóng góp 0. Phá hòa theo ID ổn định. Thử xếp hạng lại 15 kết quả đầu, giữ phần đuôi. Tắt hoặc hết thời gian thì trả thứ tự RRF. Lỗi embedding thì trả từ khóa. Kiểm tra lại điều kiện khi trả và mở chi tiết.
3. Đối chiếu chỉ truy xuất trong cặp CV và JD đang xét. Hợp nhất bằng chứng theo kỹ năng, tránh đếm bí danh hai lần. Spring tính ALL_OF, ANY_OF và AT_LEAST_N, tách REQUIRED và PREFERRED. Không biến mức tương tự thành quyết định tuyển hoặc suy ra số năm kinh nghiệm.
4. LLM chỉ soạn diễn giải cho quyết định có sẵn. Chặn ID ngoài tập, sai phiên bản hoặc nội dung suy diễn. Câu trích lấy từ dữ liệu gốc sau kiểm tra quyền. Trường hợp chưa kiểm chứng được thì trả trường dữ liệu, nguồn hợp lệ và giới hạn đọc. Không có bằng chứng khác với xác nhận ứng viên thiếu năng lực. Không có LLM vẫn xem tin và nộp đơn được.

## P38 và thu hồi

Áp dụng sáu mục đích ở System 01a §09. CV_PARSING gắn CV đang đọc, CV_IMPROVEMENT gắn bản cần góp ý, JOB_RECOMMENDATION gắn nguồn dùng gợi ý, CV_JD_MATCHING gắn cặp phiên bản, RECRUITER_ANALYSIS gắn đơn và cặp phiên bản, MODEL_EVALUATION chỉ dùng mẫu được phép riêng. Công việc JD_EMBED cho JD đã duyệt không được mang dữ liệu ứng viên. P24 và P31 giới hạn đánh giá ở dữ liệu giả lập đã lược liên hệ.

Kiểm tra trước khi lấy đoạn, trước khi gửi mô hình, lúc lưu, khi trả và mỗi lần đọc lại. Xét tài khoản, vai trò, chủ thể, đơn và công ty, người đang phụ trách, phiên bản, mục đích và tất cả quyền cần thiết. Khi thu hồi, chặn đọc và cache ngay, đánh dấu tác vụ cũ, hủy việc chờ, dọn dữ liệu dẫn xuất theo quyền. Cấp lại tạo grant mới. Kết quả cũ trả muộn phải bị loại. Giữ tệp gốc nếu còn tham chiếu hợp lệ. Chỉ thử lại lỗi tạm thời tối đa ba lần và kiểm tra quyền trước từng lần.

## Kiểm chứng

[Truy vấn tạm](../../tools/ai_lab/retrieve.sql) thử cosine, từ khóa, bản cũ, sai mô hình, quyền bị chặn, trùng đoạn và thiếu vector. [Kiểm tra quyền](../../tools/ai_lab/permissions.sql) mô phỏng CV_JD_MATCHING, phân tách chủ thể, sai phiên bản và cấp lại quyền. Cả hai dùng bảng tạm và rollback. Phải chạy lại T25–26, T39–40, T54, T77, KT01–02 khi có bảng và dịch vụ thật. Thử nghiệm hiện tại chưa bao phủ phân quyền xuyên hệ thống hay worker chạy cạnh tranh.
