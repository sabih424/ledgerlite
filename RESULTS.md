# Results

Every number here comes from a script or test run in this repo. Raw output: [results/bench.json](results/bench.json).

**Setup (2026-12-15):** one laptop (Intel i7-14650HX, 24 threads, 32 GB, Windows 11). The API and PostgreSQL 17 ran in Docker Desktop (WSL2) via `docker compose up`, and `node scripts/bench.mjs` ran on the same machine against an empty database. The numbers show how the code behaves on one machine. They are not a production capacity claim.

## Import

The script generates a deterministic 100,000-row bank CSV (3.3 MB, 18 merchant types, dates across 2026). One row in every 200 has an impossible date (`2026-02-30`), to exercise the error path. The script uploads the file to `POST /api/imports` and times the full HTTP request.

| Metric | Value |
|---|---|
| Rows in file | 100,000 |
| Stored | 99,500 |
| Rejected and reported by line number | 500 (all of the planted bad rows) |
| Import time, end to end | **6.21 s (≈16,100 rows/s)** |
| Re-importing the same file: rows added | **0 of 99,500 (100% caught as duplicates)** |
| Re-import time | 2.44 s |

The categorized share (84%) depends on which merchants the generator draws, so it says nothing about real data and isn't used as a result.

## API latency

The benchmark sends 2,000 requests per endpoint from 8 concurrent clients, after 100 warm-up requests, against the 99,500 stored transactions. Requests rotate across all 12 months.

| Endpoint | p50 | p95 | p99 | Throughput | Errors |
|---|---|---|---|---|---|
| `GET /api/summary` (per-category spend vs. budget) | 6.80 ms | **9.07 ms** | 12.24 ms | 1,115 req/s | 0 |
| `GET /api/transactions` (page of 50) | 4.20 ms | 6.46 ms | 8.16 ms | 1,802 req/s | 0 |

## Tests

| Suite | Count | What it covers |
|---|---|---|
| JUnit 5 unit (`api`) | 36 | money parsing (no floating point), CSV quoting and per-line errors, duplicate keys, rule priority |
| JUnit 5 + Testcontainers (`api`) | 10 | the REST API end to end on a real PostgreSQL 17: import, re-import, overlap, budgets, paging, recategorize, problem+json errors |
| Vitest + React Testing Library (`web`) | 26 | money formatting, budget editing and validation, the App against a mocked API |
| **Total** | **72** | all passing (`./mvnw verify`, `npm test`) |
