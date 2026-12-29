# AI Foundation · Kết quả thử ngày 28/12/2026

[Kiến trúc RAG và pgvector](architecture.md) · [Số đo truy xuất](retrieval.json) · [Đầu ra mô hình theo từng ca](generation.json) · [Sổ công việc](../progress/tasks.csv)

## Quyết định cho vòng phát triển tiếp theo

| Thành phần | Chọn để phát triển | Căn cứ |
|---|---|---|
| AI-01 · Embedding | [paraphrase-multilingual-MiniLM-L12-v2](https://huggingface.co/sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2) | 384 chiều, mean pooling, chuẩn hóa L2. Recall@10 tốt hơn khi chỉ dùng vector và khi RRF chạy độc lập. Giới hạn 128 token đòi hỏi chia đoạn theo mục. |
| AI-01 · Đối chứng | [multilingual-e5-small](https://huggingface.co/intfloat/multilingual-e5-small) | 384 chiều, tối đa 512 token. Dùng tiền tố `query: ` và `passage: `, mean pooling có mặt nạ và chuẩn hóa L2. Giữ làm ứng viên nếu văn bản dài hoặc dùng rerank thường xuyên. |
| AI-02 · Xếp hạng lại | [mMARCO mMiniLMv2](https://huggingface.co/cross-encoder/mmarco-mMiniLMv2-L12-H384-v1) | Chấm cặp truy vấn và JD trên 15 kết quả đầu. Cho bật theo cấu hình thử, mặc định tắt đến khi kiểm tra thêm tiếng Việt không dấu. |
| AI-02 · Diễn giải | [Qwen2.5-1.5B-Instruct](https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct), prompt v3 | Dùng cho thử nghiệm nền trên CPU. Ba câu trả lời đúng phạm vi khi đối chiếu thủ công. Ưu tiên hiển thị trường và nguồn đã xác thực khi chưa có kết quả. |
| AI-03 · Kho vector | [PostgreSQL và pgvector](https://github.com/pgvector/pgvector#querying) | Dùng `vector(384)`, cosine chính xác, tách JD công khai khỏi các đoạn CV theo quyền. Xem [thiết kế và quy tắc thu hồi](architecture.md). |

Đây là lựa chọn thử nghiệm. [AI-04](../m2/README.md) đã thêm tuyến đọc CV nội bộ vào FastAPI và lưu đoạn có nguồn qua Worker. MiniLM chạy trong [đối chiếu M4](../m4/README.md) và [tìm việc M5](../m5/README.md) khi có bản xuất cục bộ. M5 hỗ trợ mMARCO, mặc định tắt. Qwen vẫn ở phòng thử. Chỉ dùng dữ liệu giả lập. Không dùng LLM để quyết định tuyển dụng.

## AI-01 · So sánh truy xuất

Chạy trên i7-11800H với 4 luồng PyTorch CPU, RAM hệ thống khoảng 16 GB. GPU 4 GB không dùng trong phép đo. Máy chạy PostgreSQL 17 và pgvector 0.8.6 qua Compose. Dữ liệu [24 JD giả lập](../../tools/ai_lab/sample.json) gồm 10 ý định, mỗi ý định có 2 tin được gắn nhãn liên quan, 3 biến thể truy vấn gồm Việt có dấu, Việt bỏ dấu và Anh. Có 4 tin gây nhiễu. Đây là 30 truy vấn có liên hệ với nhau, không phải 30 ý định độc lập. Nhãn do người xây dựng phép thử quy định. Chưa có tập đánh giá độc lập.

| Phương án | Recall@10 | nDCG@10 | MRR@10 |
|---|---:|---:|---:|
| Từ khóa | 0,7500 | 0,6735 | 0,8611 |
| E5 | 0,7333 | 0,6940 | 0,9006 |
| MiniLM | **0,9000** | **0,8035** | 0,7956 |
| E5 + từ khóa, RRF | 0,8167 | 0,7186 | 0,8817 |
| MiniLM + từ khóa, RRF | 0,8500 | 0,7447 | 0,8678 |
| E5 + RRF + rerank | **0,9333** | **0,8493** | 0,8512 |
| MiniLM + RRF + rerank | 0,9167 | 0,8389 | 0,8468 |

MiniLM truy xuất riêng tốt hơn E5 về Recall@10 và nDCG@10. Khi có rerank, E5 tìm được thêm 1 trong 60 lượt tin liên quan. Với tập nhỏ này, ưu tiên MiniLM vì hệ thống phải hoạt động được khi tắt rerank. Việc gộp RRF hiện làm giảm Recall@10 của MiniLM từ 90% xuống 85%. Cần thử thêm trọng số và số lượng ứng viên trên tập phát triển riêng trước M5.

| MiniLM | Việt có dấu | Việt không dấu | Anh |
|---|---:|---:|---:|
| nDCG@10 chỉ vector | 0,9448 | 0,4738 | 0,9920 |
| nDCG@10 sau RRF | 0,7872 | 0,6079 | 0,8391 |
| nDCG@10 sau xếp hạng lại | 1,0000 | 0,5450 | 0,9717 |

Hạ dấu văn bản JD trước khi chấm lại với truy vấn ASCII cũng không cải thiện nhóm không dấu. nDCG@10 còn 0,5394. Không áp dụng cách này. Nhánh từ khóa dùng `simple`, OR giữa các token sau khi chuẩn hóa và bỏ dấu, xếp theo `ts_rank_cd`. RRF dùng hằng số 60. Tính trên cùng 24 tin sau khi loại các bản ghi kiểm tra bộ lọc. Có 2 tin liên quan mỗi truy vấn nên Precision@10 tối đa là 0,2. [Báo cáo JSON](retrieval.json) ghi cả bốn chỉ số theo từng nhóm.

Thời gian mã hóa một truy vấn ở p50/p95 là 9,11/11,27 ms với MiniLM và 11,06/14,45 ms với E5. Xếp hạng lại 15 cặp sau MiniLM cần thêm 113,61/138,24 ms. Số đo gồm tokenizer và suy luận tại máy, không tính khởi động, SQL, mạng hay thời gian xếp hàng. Không gọi API suy luận tính phí. Chưa đo điện năng.

## AI-02 · Kiểm tra dẫn chứng

Cả hai mô hình embedding đều chọn đúng `cv2-s04` cho J4 khi xét bốn đoạn của CV-017 v2. Phép thử LLM tách biệt, dùng quyết định và mã nguồn chuẩn từ [M0](../../tests/fixtures/m0/scenario.json) để phân biệt lỗi sinh câu với lỗi truy xuất. Chưa thử toàn tuyến RAG. Đánh giá cấu trúc kiểm tra đúng ba trường, mã yêu cầu, nguồn dự kiến và độ dài. Kiểm tra nội dung được thực hiện thủ công trên cùng bộ ca dùng để chỉnh prompt.

| Cấu hình | Đúng cấu trúc và nguồn | Nhận xét |
|---|---:|---|
| [Qwen2.5-0.5B](https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct), v1 | 0/3 | Trả lại dữ liệu đầu vào. |
| 0.5B, v2 | 3/3 | Gán nhầm Docker Compose và Kafka cho CV. |
| 1.5B, v2 | 3/3 | Diễn giải sai chữ viết tắt RAG ở J4. |
| 0.5B, v3 | 3/3 | J5 chưa chỉ ra giới hạn về Compose. J6 khẳng định về mục kỹ năng dù không nhận đoạn nguồn. |
| 1.5B, v3 | 3/3 | J4 nêu đúng công nghệ và dự án, J5 phân biệt Docker với Compose, J6 giữ mức chưa có bằng chứng. |

Phiên bản v3 dùng ví dụ bổ sung về bằng chứng một phần và yêu cầu không tự diễn giải chữ viết tắt. Thời gian cho từng ca J4/J5/J6 lần lượt là 18,71/13,80/12,57 giây với 1.5B ở BF16, 3,58/3,13/2,58 giây với 0.5B ở FP32. Khác kiểu số và độ dài đầu ra nên chỉ dùng để chọn cấu hình thử. Đây là lý do tránh chờ LLM tại màn hình nộp đơn. [Kết quả chi tiết](generation.json) giữ cả những câu sai để hồi quy.

## Cách chạy lại

Dùng Python 3.11 tại thư mục gốc. Chuẩn bị PostgreSQL bằng môi trường Compose phát triển đã chạy. Trong môi trường mới dùng `python scripts/development/up.py`. Các gói bên dưới dành riêng cho thử nghiệm. Lệnh tải chỉ lấy cấu hình, tokenizer và safetensors từ commit chỉ định trong [models.py](../../tools/ai_lab/models.py), kiểm tra SHA-256 của trọng số. Tổng khoảng 5,55 GB trong `.ai-cache/`, ngoài Git và Docker image. Sau khi tải có thể chạy suy luận ngoại tuyến.

```powershell
python -m venv tools/ai_lab/.venv
$py = 'tools/ai_lab/.venv/Scripts/python.exe'
& $py -m pip install -r tools/ai_lab/requirements.txt
& $py -B -X utf8 tools/ai_lab/models.py e5 mini rank q05 q15
& $py -B -X utf8 -m unittest discover -s tools/ai_lab
& $py -B -X utf8 tools/ai_lab/benchmark.py
& $py -B -X utf8 tools/ai_lab/explain.py q05 --prompt 1
foreach ($v in 2,3) {
  & $py -B -X utf8 tools/ai_lab/explain.py q05 --prompt $v
  & $py -B -X utf8 tools/ai_lab/explain.py q15 --prompt $v
}
Get-Content -Raw -Encoding UTF8 tools/ai_lab/permissions.sql | docker compose exec -T postgres sh -c 'exec psql -X -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"'
```

Kết quả mới nằm trong `.ai-cache/retrieval.json` và `.ai-cache/q*-v*.json`. Các bản trong tài liệu là ảnh chụp của lần chạy đã ghi nhận. Không thay mẫu thử bằng hồ sơ cá nhân. Số đo trên máy khác có thể dao động.

## Các bước và tiêu chí thử tiếp

- **AI-04 cùng M2-01.** Đã thử [hai phiên bản CV-017](../m2/README.md) và các trường hợp trang lỗi, tệp khóa, văn bản dài và nội dung rỗng.
- **AI-05 cùng M4.** [MiniLM nội bộ và đối chiếu theo từng cặp CV/JD](../m4/README.md) đã dùng ONNX Runtime trên CPU. Bản xuất nằm ngoài Git. Tìm kiếm nhiều tin thuộc AI-06.
- **AI-06 cùng M5.** [Tìm kiếm kết hợp](../m5/README.md) đã tích hợp bộ lọc nghiệp vụ chung, RRF và công tắc rerank. Khi tin vừa công bố hoặc AI lỗi vẫn tìm được bằng từ khóa.
- **AI-07 từ M4 đến M8.** Tách tập phát triển khỏi tập đánh giá theo ý định và phiên bản. Đề xuất tối thiểu 100 ý định, mỗi ý định có cả ba biến thể, có truy vấn không có kết quả và nhiều tin gần giống nhau. Ghi p50/p95, tỷ lệ lỗi, chi phí, Precision/Recall/MRR/nDCG@10 và tỷ lệ dẫn chứng hỗ trợ nhận xét.

Ngưỡng thử đề xuất cho AI-07 là không có bản ghi sai quyền, sai phiên bản, sai điều kiện cứng hoặc nguồn bịa đặt. Mục tiêu Recall@10 ít nhất 0,90 cho từng nhóm. Chỉ bật rerank mặc định nếu nDCG@10 chung tăng ít nhất 0,02 so với RRF, không nhóm nào giảm và p95 tăng tối đa 200 ms trên máy tham chiếu. Các ngưỡng này chưa phải tiêu chí nghiệm thu chính thức. Tập hiện tại chưa đạt yêu cầu cho tiếng Việt không dấu.
