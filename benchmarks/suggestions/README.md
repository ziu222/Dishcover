# Benchmark: gợi ý món (`GET /matching/suggestions`)

Trước đây Matching gọi `GET /recipes/{id}` cho từng công thức. Với 161 công thức, mỗi lần gợi ý cần
163 lời gọi HTTP sang Recipe Service. Bản mới dùng `GET /recipes/with-ingredients` có phân trang,
còn 2 lời gọi.

## Kết quả ngày 29/12/2026

Trung vị của 3 lượt đo, mỗi lượt 20 giây, không có request lỗi.

| Người dùng đồng thời | Chỉ số | Trước | Sau |
|---|---|---:|---:|
| 1 | p50 | 654,9 ms | 71,6 ms |
| 1 | p95 | 817,2 ms | 103,5 ms |
| 10 | p50 | 1.120 ms | 93,1 ms |
| 10 | p95 | 1.818,5 ms | 138,7 ms |
| 10 | Request/giây | 8,7 | 102,2 |

Danh sách 20 món gợi ý trước và sau giống hệt nhau (`before-answer.json`, `after-answer.json`).

**Điều kiện đo:** service, database và công cụ đo chạy chung một máy (i7-12850HX, RAM 32 GB, còn trống
khoảng 1 GB), mỗi JVM tối đa 256 MB, gọi thẳng Matching, không qua Gateway. Đây không phải số production.
Lúc đo, Recipe Service còn dùng MongoDB; hiện đã chuyển sang PostgreSQL.

## Chạy lại

```powershell
docker compose -f docker-setup/docker-compose.yml up -d postgres
.\mvnw.cmd -DskipTests package -pl user,inventory,recipe,matching -am
.\benchmarks\suggestions\services.ps1 start
node --env-file=docker-setup/.env benchmarks/suggestions/load.mjs <nhãn> --concurrency=10
.\benchmarks\suggestions\services.ps1 stop
```

`docker-setup/.env` cần có thêm `JWT_SECRET` (ít nhất 32 ký tự). Kết quả nằm trong `results/`.
