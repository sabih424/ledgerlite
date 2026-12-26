# LedgerLite

[![CI](https://github.com/sabih424/ledgerlite/actions/workflows/ci.yml/badge.svg)](https://github.com/sabih424/ledgerlite/actions/workflows/ci.yml)

A full-stack budgeting app for bank transaction exports. Upload the CSV your bank gives you and LedgerLite:

- parses it (quoted fields, `$1,234.56`, `(12.34)` negatives, ISO or `MM/DD/YYYY` dates) and reports every bad line by number instead of rejecting the file,
- skips rows it has already stored, so re-uploading an overlapping export never double-counts,
- sorts each transaction into a category with merchant rules (`uber eats` → Dining beats `uber` → Transit),
- shows monthly spending against budgets you set, with over-budget categories flagged.

**Stack:** Java 21, Spring Boot 4 (REST, JDBC, Bean Validation), PostgreSQL 17 with Flyway migrations, React 19 + TypeScript (Vite), Docker Compose, GitHub Actions.

## Run it

```bash
docker compose up -d --build
```

- Web UI: http://localhost:5174
- API: http://localhost:8081/api (health at `/actuator/health`)

Try it with `samples/nov-2026.csv`.

There is no login, so both ports are open to this machine only, and the API answers only requests for the names in `ALLOWED_HOSTS` (default `localhost`). Put authentication in front before you serve it to anyone else.

## Architecture

```
Browser (React + TS) ──/api──► nginx ──► Spring Boot API ──JDBC──► PostgreSQL 17
                                           │
                                           ├─ CsvParser      quoted CSV, money → integer cents, per-line errors
                                           ├─ ImportHasher   SHA-256 key per row → UNIQUE + ON CONFLICT DO NOTHING
                                           ├─ Categorizer    merchant rules: priority, then most specific pattern
                                           └─ BudgetService  monthly spend vs. budget in one SQL aggregate
```

### Design decisions

- **Money is integer cents everywhere.** Amounts are parsed with `BigDecimal` and stored as `BIGINT`; values with more than two decimals are rejected, not rounded. The React side keeps cents too and only converts when a person types or reads an amount.
- **Idempotent imports.** Each row gets a SHA-256 key of date, normalized description, amount and its *occurrence number* among identical rows in the same file. Two real $2.10 coffees on the same day stay two transactions, but importing that file again adds nothing. PostgreSQL enforces this with a `UNIQUE` column and `INSERT … ON CONFLICT DO NOTHING`, in batches of 1,000 inside one transaction.
- **Rules never overwrite a person's choice.** "Re-run rules" only touches uncategorized transactions.
- **One error shape.** Validation, bad files and missing records all return RFC 9457 `application/problem+json`, which the client shows as-is.

## API

| Method | Path | What it does |
|---|---|---|
| POST | `/api/imports` | multipart `file`; returns inserted / duplicates / rejected / categorized counts and line errors |
| GET | `/api/transactions?month=2026-11&categoryId=&uncategorized=&page=&size=` | paged, newest first (size ≤ 500) |
| PATCH | `/api/transactions/{id}` | `{"categoryId": 3}` or `null` |
| GET | `/api/summary?month=2026-11` | income, spending, uncategorized, and per-category spent / budget / remaining |
| PUT / DELETE | `/api/budgets/{month}/{categoryId}` | `{"limitCents": 30000}` (upsert) / clear |
| GET / POST / DELETE | `/api/categories`, `/api/rules`, `/api/rules/{id}` | manage categories and merchant rules |
| POST | `/api/rules/apply` | categorize uncategorized transactions with the current rules |

## Tests

```bash
cd api && ./mvnw verify   # JUnit 5: unit tests + integration tests on a real PostgreSQL (Testcontainers; needs Docker)
cd web && npm test        # Vitest + React Testing Library
```

CI runs both on every push (`.github/workflows/ci.yml`).

## Results

Measured numbers, and how they were measured, are in [RESULTS.md](RESULTS.md).

## License

MIT. See [LICENSE](LICENSE).
