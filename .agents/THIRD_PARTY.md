# Nguồn của 15 skill bổ sung cho HireMind

Bảng này ghi lại những bản đã cài từ GitHub. Mỗi liên kết nguồn trỏ tới commit đã kiểm tra. Tệp [skills-lock.json](../skills-lock.json) ghi đường dẫn gốc và mã băm của từng thư mục sau khi cài. Tám skill có sẵn từ kho cục bộ được giữ nguyên.

| Kho và phiên bản | Skill trong dự án | Giấy phép |
|---|---|---|
| [sivaprasadreddy/sivalabs-agent-skills @ e590576810](https://github.com/sivaprasadreddy/sivalabs-agent-skills/tree/e590576810bec72b20ed3d252eac43bfcd602551) | [`spring-boot-skill`](skills/spring-boot-skill/SKILL.md), [`authentication-authorization`](skills/authentication-authorization/SKILL.md), [`data-access-and-migrations`](skills/data-access-and-migrations/SKILL.md), [`external-integrations-and-messaging`](skills/external-integrations-and-messaging/SKILL.md) | [MIT](licenses/sivaprasadreddy--sivalabs-agent-skills/LICENSE) |
| [spring-ai-community/spring-testing-skills @ 7e7b33174e](https://github.com/spring-ai-community/spring-testing-skills/tree/7e7b33174e8b4cf7d756b73d76ec4ebd3f82568c) | [`spring-security-testing`](skills/spring-security-testing/SKILL.md) | [Apache-2.0](licenses/spring-ai-community--spring-testing-skills/LICENSE) |
| [supabase/agent-skills @ c9be0e931b](https://github.com/supabase/agent-skills/tree/c9be0e931b7930f7d02126d04774d904c381e7d7) | [`supabase-postgres-best-practices`](skills/supabase-postgres-best-practices/SKILL.md) | [MIT](licenses/supabase--agent-skills/LICENSE) |
| [Jeffallan/claude-skills @ 2a77592181](https://github.com/Jeffallan/claude-skills/tree/2a775921812cc1621a104c29adc2a72d0d243b9d) | [`rag-architect`](skills/rag-architect/SKILL.md) | [MIT](licenses/Jeffallan--claude-skills/LICENSE) |
| [fastapi/fastapi @ a2041abbd9](https://github.com/fastapi/fastapi/tree/a2041abbd9a840b67d3e0567852ac548303bbdde) | [`fastapi`](skills/fastapi/SKILL.md) | [MIT](licenses/fastapi--fastapi/LICENSE) |
| [timescale/pg-aiguide @ 973ba41773](https://github.com/timescale/pg-aiguide/tree/973ba41773a676669857252c3d84e650e66fcf4b) | [`pgvector-semantic-search`](skills/pgvector-semantic-search/SKILL.md) | [Apache-2.0](licenses/timescale--pg-aiguide/LICENSE) [NOTICE](licenses/timescale--pg-aiguide/NOTICE) |
| [docker/skills @ 80c327c9d2](https://github.com/docker/skills/tree/80c327c9d2303393b0604aa04a61bfe84bb0e739) | [`docker-compose-patterns`](skills/docker-compose-patterns/SKILL.md) | [Apache-2.0](licenses/docker--skills/LICENSE) |
| [currents-dev/playwright-best-practices-skill @ 0b75b5835a](https://github.com/currents-dev/playwright-best-practices-skill/tree/0b75b5835a87de1fdd202ba965f3bc5a27738fdf) | [`playwright-best-practices`](skills/playwright-best-practices/SKILL.md) | [MIT](licenses/currents-dev--playwright-best-practices-skill/LICENSE.md) |
| [alefiengo/spring-boot-tools @ 742b9c2c97](https://github.com/alefiengo/spring-boot-tools/tree/742b9c2c97c857e878e04e125c8afd5a7e11494d) | [`spring-boot-api-contracts`](skills/spring-boot-api-contracts/SKILL.md), [`spring-boot-modulith`](skills/spring-boot-modulith/SKILL.md), [`spring-boot-testing`](skills/spring-boot-testing/SKILL.md) | [MIT](licenses/alefiengo--spring-boot-tools/LICENSE) |
| [Graphify-Labs/graphify @ 0a8cd4e1e3](https://github.com/Graphify-Labs/graphify/tree/0a8cd4e1e342235fe53e881fb5d591bf0460071f) | [`graphify`](skills/graphify/SKILL.md) 0.9.97, cài từ bản cục bộ với `--platform agents --project` | [Apache-2.0](licenses/Graphify-Labs--graphify/LICENSE) · [NOTICE](licenses/Graphify-Labs--graphify/NOTICE) · [MIT](licenses/Graphify-Labs--graphify/LICENSE-MIT) |

## Điều chỉnh để dùng với Codex

Ba tệp `SKILL.md` giữ nguyên phần hướng dẫn. Trong phần đầu YAML, `spring-security-testing` chuyển `version` vào `metadata`. Hai skill `docker-compose-patterns` và `pgvector-semantic-search` chuyển `compatibility` vào `metadata`. Khi cập nhật từ nguồn, cần kiểm tra lại ba trường này. Thư mục `spring-boot-skill` mang tên được khai báo trong skill gốc ở `skills/spring-boot`.

## Cách áp dụng với HireMind

Đối chiếu các ví dụ trong skill với [tài liệu hiện hành](../README.md).

- **Spring Boot và API.** Giữ ranh giới `api`, `events`, `internal` của 19 module. Các ví dụ Spring Boot 4, Spring Modulith hoặc JPA chỉ áp dụng khi phù hợp với bản dựng của dự án. API 01 dùng OpenAPI 3.0.3, phiên `HM_SESSION`, CSRF và khóa chống gửi lặp.
- **PostgreSQL và tìm kiếm.** DB 02 đề xuất `vector(384)`, tìm từ khóa đồng bộ và gộp thứ hạng bằng RRF. Việc chọn chỉ mục vector cần dựa trên số đo. Các ví dụ của Supabase được dùng cho PostgreSQL tự quản lý.
- **AI.** Spring kiểm soát quyền và truy cập PostgreSQL, MinIO. FastAPI nhận dữ liệu giới hạn cho tác vụ. Đối chiếu mục 09 của System Design 01a về sáu mục đích AI và P24 về dữ liệu giả lập. Có thể tắt bước xếp hạng lại.
- **Kiểm thử.** Có thể dùng JUnit và Testcontainers cho giao dịch, Spring Security Test cho quyền theo tài khoản, Playwright cho luồng nhiều vai trò. Bộ ca nghiệm thu vẫn theo Final v1.1 và System Design 01a.
